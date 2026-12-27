# PolicyGapManagement backend

Spring Boot 4.2.1 on Java 21. The database schema, JPA entities and repositories are in place. There is no business logic or sign-in yet.

Run every command in Windows PowerShell from the `backend` folder. You need JDK 21 and Docker Desktop. Maven is downloaded by the wrapper.

## First-time setup

Start the database, then create the local credentials and database accounts:

```powershell
docker compose -f ../docker/compose.yaml up -d --wait
powershell -ExecutionPolicy Bypass -File scripts/Initialize-LocalDatabase.ps1
```

The script is safe to run again. It keeps existing files and does not touch tables or data. It:

1. creates `backend/.env` with random passwords
2. copies `application-local.example.yml` to `src/main/resources/application-local.yml`
3. creates the two database accounts below and sets their passwords to match `backend/.env`

Git ignores both created files. Never commit them.

## Start

```powershell
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=local"
```

The API listens on http://127.0.0.1:8081. Press Ctrl+C to stop it.

## Verify

```powershell
# Expected: "status":"UP" (the check includes the database connection)
curl.exe -s http://127.0.0.1:8081/actuator/health

# Expected: 401, because every other endpoint is protected
curl.exe -s -o NUL -w "%{http_code}\n" http://127.0.0.1:8081/api/v1/session

# Compile and run the tests that need no database
.\mvnw.cmd test

# Run all tests, including those that use the local PostgreSQL container
.\mvnw.cmd verify
```

## Credentials

`application.yml` reads these environment variables and has no defaults, so startup fails if one is missing:

| Variable | Purpose |
| --- | --- |
| `DB_URL` | JDBC address |
| `DB_APP_USERNAME`, `DB_APP_PASSWORD` | Runtime account |
| `DB_MIGRATION_USERNAME`, `DB_MIGRATION_PASSWORD` | Flyway account |

With the `local` profile, `application-local.yml` loads them from `backend/.env`. Real environment variables take precedence over that file. Other environments must set the variables themselves.

To change a local password, edit `backend/.env` (letters and digits, at least 20) and run the setup script again.

## Database accounts

| Account | Used by | Rights |
| --- | --- | --- |
| `policygap_migrator` | Flyway | Connect, and create objects in the `public` schema. Owns what it creates. |
| `policygap_app` | The running application | Connect and use the `public` schema. Cannot create or alter tables. |
| `policygap_user` | Docker setup only | Superuser. The application never uses it. |

`policygap_app` has no access to a new table until a migration grants it. `V5__grant_runtime_access.sql` lists its current rights:

- It can read all 15 business tables.
- It can add rows to every table except `officer`, `assignment`, `policy`, `rule` and `review`, which are preloaded.
- It can update only the columns that a review step changes, such as `review.status` and `response.decision`.
- It can delete nothing. `audit_event`, `finding`, `evidence`, `assessment`, `correction_item` and `approval` are append-only.

The JPA entities mark every other column `updatable = false`. `EntityMappingIT` fails if the entities and these rights differ.

## Database migrations

Flyway applies the files in `src/main/resources/db/migration` when the application starts, and records them in `flyway_schema_history`. Files that have already been applied are skipped.

| File | Contents |
| --- | --- |
| `V1__create_tables.sql` | 15 tables with their keys and CHECK constraints |
| `V2__add_indexes.sql` | Indexes for the designed queries and foreign keys |
| `V3__add_integrity_triggers.sql` | Rejects links between different reviews and changes to history |
| `V4__add_comments.sql` | Table and column descriptions |
| `V5__grant_runtime_access.sql` | Rights of the runtime account |
| `V6__enforce_confirmation_and_approval.sql` | Makes confirmations final, and checks assessments and approvals |

Never edit a file once it has been applied: Flyway compares checksums and refuses to start. Add a new file instead, such as `V7__describe_the_change.sql`, and grant `${runtime_account}` the rights it needs on any new table. Never run Flyway `clean`. It deletes every table.

To inspect the schema:

```powershell
$db = "exec", "postgres", "psql", "-U", "policygap_user", "-d", "policygapmanagement_db"

# Applied migrations
docker compose -f ../docker/compose.yaml $db -c "SELECT version, description, success FROM flyway_schema_history ORDER BY installed_rank;"

# Tables, then one table in detail
docker compose -f ../docker/compose.yaml $db -c "\dt"
docker compose -f ../docker/compose.yaml $db -c "\d+ review"
```

`.\mvnw.cmd verify` applies pending migrations to the local database, then tests them. `SchemaStructureIT` compares all 93 columns with `src/test/resources/design-columns.csv`, taken from the Detailed Design. Some tests roll back their data. The permission, rule, concurrency and persistence tests save fictional rows and then delete only those rows.

## Integrity rules and transactions

The database rejects data that breaks these rules, whichever account writes it. Each rejection is a PostgreSQL `check_violation` (SQLSTATE 23514), which Spring reports as `DataIntegrityViolationException`.

| Area | Rule |
| --- | --- |
| Confirmation | `review.confirmed_at` cannot be changed or cleared once set. The policy and its rules are then frozen for every review that uses them. |
| Assessment | The requirements are confirmed. There is one finding for each of the five controls, every setting has a valid value, source and date, no finding is `UNVERIFIED`, and `passed_count` matches. Gaps are allowed. |
| Approval | The run is the latest in its review and all five controls pass. Every gap found earlier has a closed correction and an accepted response, with reviewed evidence for the assigned device. |
| After approval | The review cannot be assessed again. |

When you write services:

- **Save a run and its five findings in one transaction.** The assessment is checked at commit, so the error appears when the transaction ends, not at the insert. Catch it outside the `@Transactional` method.
- **Save an incomplete device record without a run.** Store only the `setting` rows, and audit it as `DRAFT_SAVED` with `INCOMPLETE`. If a run is rejected, everything in its transaction is undone, including settings saved with it.
- **Save the approval last**, after the response, evidence marks, correction and recheck. It is checked immediately.
- **Keep the default `READ COMMITTED` isolation.** Rule edits and confirmations of the same policy wait for each other, and so do new runs and approvals of the same review. The one that waits is then checked against what the other committed. This does not hold at `REPEATABLE READ`.

V6 also checks existing records. If any break the rules, it lists them and applies nothing.

The database does not check whether `PASS` or `GAP` is the correct result for a value, the order of status changes, the policy's effective date, or future dates. The application must.

## Persistence conventions

| Package | Contents |
| --- | --- |
| `entity` | 15 entities, one per table, covering all 93 columns |
| `repository` | 15 repositories |
| `common` | 10 enums, stored as text with exactly the names the database allows |

**Entities**

- Relationships are lazy and point from child to parent only. Nothing cascades. Read related data inside a transaction, or use a repository method that loads it with `@EntityGraph`.
- Records that never change are marked `@Immutable` and have no setters. Hibernate ignores changes to them, and PostgreSQL refuses them.
- `Officer`, `Assignment`, `Policy`, `Rule` and `Review` are preloaded, so they have no public constructor.
- Methods such as `Review.changeStatus` only set values. Whether a step is allowed is for the service to decide.
- Timestamps are `Instant`. The database keeps milliseconds, so truncate a new value with `truncatedTo(ChronoUnit.MILLIS)` before comparing it with a stored one.

**Repositories**

- They extend `Repository`, not `JpaRepository`, and declare only what the workflow needs. There are no delete methods.
- To update a record, load it inside a transaction and change it. Hibernate writes the change at commit.
- `ControlCode` is declared in the order BR-01 to BR-05. Rules, settings and findings are returned in no particular order, so sort by it before display.
- For the audit history, start with `ScrollPosition.keyset()` and continue from the position of the last event received.

**Revision**

`Review.revision` is the optimistic lock. Every successful command must increase it by exactly one. A failed command leaves it unchanged.

| The command | Load the review with |
| --- | --- |
| Changes the review, for example its status | `findByIdAndOfficerId` |
| Leaves the review unchanged, for example marking a report | `findForRevisionIncrement` |
| May do either, for example saving a draft again | `findByIdAndOfficerId`, then call `entityManager.lock(review, LockModeType.OPTIMISTIC_FORCE_INCREMENT)` only if nothing on the review will change |

- Using `findForRevisionIncrement` and also changing the review increases the revision twice.
- `findForRevisionIncrement` has no effect if the transaction has already loaded the review. Call it first, or use `entityManager.lock`.
- Setting the status the review already has is not a change, so on its own it does not increase the revision.

**`If-Match` check**

Operations A06 to A14 send the last revision the browser saw as a quoted `If-Match` value. The service must do both checks, because each catches a different case:

| Check | Done by | Catches |
| --- | --- | --- |
| `If-Match` equals `Review.revision` | The service | The review changed after the browser loaded it, but before this request |
| Optimistic lock | Hibernate, at commit | Another request changed the review while this one was running |

In each command:

1. Load the review for the signed-in officer inside the transaction.
2. Compare `If-Match` with its revision before checking the status or changing anything. If they differ, stop with 409 `STALE`.
3. Make the changes and save the audit event in the same transaction.
4. Outside the transaction, turn `ObjectOptimisticLockingFailureException` into the same 409 `STALE`.
5. Return the new revision. It is final only after the commit.

**Audit events**

| Action | Outcome |
| --- | --- |
| `DRAFT_SAVED`: device settings saved while incomplete, so there is no run | `INCOMPLETE` |
| `RUN_SAVED`: a completed assessment, with or without gaps | `SUCCESS` |
| Every other action | `SUCCESS` |

`AuditEvent` rejects other combinations. Sign-in and sign-out are not review events. They go to the application security log, which will be added with authentication.

To run only the persistence tests:

```powershell
.\mvnw.cmd verify "-Dit.test=EntityMappingIT,RepositoryIT,PersistenceRulesIT"
```

## Packages

Under `com.policygapmanagement`: `controller`, `service`, `repository`, `entity`, `dto`, `config`, `security`, `exception` and `common`.
