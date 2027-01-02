# PolicyGapManagement backend

Spring Boot 4.2.1 on Java 21. Officers can sign in (A01 to A03), list their reviews (A04), read one in detail (A05), confirm its security requirements (A06), open its agreement, assess the device (A07), request corrections (A08), simulate the IT response (A09), read and mark its reports (A10, A11), return or accept it (A12, A13), approve the device (A14) and export the report (A15). The audit history (A16) is not built yet.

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

# Expected: 401, because the review APIs need a signed-in officer
curl.exe -s -o NUL -w "%{http_code}\n" http://127.0.0.1:8081/api/v1/reviews

# Compile and run the tests that need no database
.\mvnw.cmd test

# Run all tests. They use the local PostgreSQL container and start a temporary one
.\mvnw.cmd verify
```

## Credentials

`application.yml` reads these environment variables. The `DB_` variables have no defaults, so startup fails if one is missing:

| Variable | Purpose |
| --- | --- |
| `DB_URL` | JDBC address |
| `DB_APP_USERNAME`, `DB_APP_PASSWORD` | Runtime account |
| `DB_MIGRATION_USERNAME`, `DB_MIGRATION_PASSWORD` | Flyway account |
| `EVIDENCE_STORAGE_CONNECTION_STRING` | Optional. Azure Blob Storage for the test reports. Without it, A09 and A10 answer 503. The `local` profile uses Azurite |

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
| `V7__add_bilingual_names.sql` | English and Japanese names of officers, employees and projects |

Never edit a file once it has been applied: Flyway compares checksums and refuses to start. Add a new file instead, such as `V8__describe_the_change.sql`, and grant `${runtime_account}` the rights it needs on any new table. Never run Flyway `clean`. It deletes every table.

To inspect the schema:

```powershell
$db = "exec", "postgres", "psql", "-U", "policygap_user", "-d", "policygapmanagement_db"

# Applied migrations
docker compose -f ../docker/compose.yaml $db -c "SELECT version, description, success FROM flyway_schema_history ORDER BY installed_rank;"

# Tables, then one table in detail
docker compose -f ../docker/compose.yaml $db -c "\dt"
docker compose -f ../docker/compose.yaml $db -c "\d+ review"
```

`.\mvnw.cmd verify` applies pending migrations to the local database, then tests them. `SchemaStructureIT` compares all 98 columns with `src/test/resources/design-columns.csv`: 93 from the Detailed Design and the 5 name columns approved for V7. Some tests roll back their data. The permission, rule, concurrency and persistence tests save fictional rows and then delete only those rows.

## Sample data

Fictional demo records for local use. They are not a Flyway migration, and starting the application never adds them. The code is in the test sources, so it is not part of the packaged application. It only accepts a `DB_URL` on this computer.

**Register**

Start the backend once so that all migrations are applied, then run:

```powershell
powershell -ExecutionPolicy Bypass -File scripts/Register-SampleData.ps1
```

The script asks twice for a new password for `officer_demo`: at least 12 characters and at most 72 bytes. The input is hidden, and only a BCrypt hash is saved. For unattended use, set the environment variable `DEMO_OFFICER_PASSWORD` beforehand and remove it afterwards.

Running it again is safe. Press Enter at the prompt, because the password is no longer needed. Existing records, review progress and the password are kept, and only missing records are added. If anything fails, nothing is saved. The script connects as `policygap_migrator`, because `policygap_app` may not add officers, assignments, policies or reviews.

**Change the password**

```powershell
powershell -ExecutionPolicy Bypass -File scripts/Reset-DemoPassword.ps1
```

The script asks twice for a new password, with the same length rules. The input is hidden. It replaces only the password hash of `officer_demo`, only in a database on this computer, and refuses the current password. Restart the backend afterwards: a session that is already open stays signed in until then.

There is no command to reset the sample data yet.

**Contents**

| | Client A | Client B |
| --- | --- | --- |
| Project | `PRJ-001`, ERP Development / ERPシステム開発 | `PRJ-002`, Banking System / 銀行システム開発 |
| Employee | `EMP-002`, Aoi Yamada / 山田 葵 | `EMP-001`, Arjun / アルジュン |
| Device | `PC-002` | `PC-001` |
| Assignment starts | 2026-12-01 | 2027-01-12 |
| Agreement | `CNT-001 v1`, effective 2026-11-01 | `CNT-002 v1`, effective 2026-12-01 |
| USB storage | `ALLOWED` | `BLOCKED` |
| Personal email uploads | `BLOCKED` | `BLOCKED` |
| Screen lock | At most 10 min | At most 5 min |
| Disk encryption, firewall | `ENABLED` | `ENABLED` |
| Review | `APPROVED`, revision 3, 5 of 5 passed | `REVIEW_REQUIREMENTS`, revision 0, not confirmed |

The officer is `officer_demo`, Misaki Sato / 佐藤 美咲.

Rows added: officer 1, assignment 2, policy 2, rule 10, review 2, setting 5, assessment 1, finding 5, approval 1, audit_event 3. That is 32 in total.

Client B's device observations are not in the database, because settings are recorded only after the officer confirms the requirements. They are in `src/test/resources/sample-data/client-b-observations.json`, in the format of the A07 request. Assessing them should give 2 passes and 3 gaps (USB, email and screen lock).

**Verify**

```powershell
[Console]::OutputEncoding = [Text.Encoding]::UTF8  # Shows Japanese correctly
$db = "exec", "postgres", "psql", "-U", "policygap_user", "-d", "policygapmanagement_db"

# Expected: Client A APPROVED with 5 passed, Client B REVIEW_REQUIREMENTS with none
docker compose -f ../docker/compose.yaml $db -c "SELECT client_ref, employee_name, device_ref, status, revision, passed_count FROM review JOIN assignment USING (assignment_id) LEFT JOIN assessment USING (review_id) ORDER BY client_ref;"

# Expected: both names for each client
docker compose -f ../docker/compose.yaml $db -c "SELECT client_ref, employee_name, employee_name_ja, project_name, project_name_ja FROM assignment ORDER BY client_ref;"

# Expected: officer_demo, Misaki Sato, 佐藤 美咲, active, bcrypt
docker compose -f ../docker/compose.yaml $db -c "SELECT login_name, officer_name, officer_name_ja, active, substring(password_hash, 2, 6) AS hash_type FROM officer;"

# Expected: POLICY_CONFIRMED, RUN_SAVED, APPROVED
docker compose -f ../docker/compose.yaml $db -c "SELECT occurred_at, actor_type, action, outcome FROM audit_event ORDER BY event_id;"
```

`SampleDataIT` tests the registration in its own temporary PostgreSQL container, so it never touches the local records. The other tests only delete rows they created.

## Authentication

Officers sign in with an account from the `officer` table. The session is kept on the server, and the browser only holds its cookie.

| Class | Task |
| --- | --- |
| `SessionController` | Endpoints A01 to A03 |
| `SessionService` | Checks credentials, then starts, reads or ends the session |
| `AuthenticationConfig` | Loads active officers and compares BCrypt hashes |
| `SecurityConfig` | Access rules, CSRF protection and session protection |
| `ActiveOfficerInterceptor`, `WebConfig` | Check on every API call that the officer is still active |
| `AuthenticationLog` | Security log |
| `ApiErrors`, `ApiExceptionHandler` | JSON errors |

**Endpoints**

| ID | Request | Success | Access |
| --- | --- | --- | --- |
| A01 | `GET /api/v1/session` | 200, sign-in state and CSRF token | Public |
| A02 | `POST /api/v1/session` | 200, officer and new CSRF token | Public, needs a CSRF token |
| A03 | `DELETE /api/v1/session` | 204 | Signed in, needs a CSRF token |

`GET /actuator/health` is public too. Everything else under `/api/` needs the `SECURITY_OFFICER` role.

```text
GET /api/v1/session
200 {"signedIn":false,"csrfToken":"<token 1>"}

POST /api/v1/session        X-CSRF-TOKEN: <token 1>
{"loginName":"officer_demo","password":"<password>"}
200 {"officer":{"officerId":1,"role":"SECURITY_OFFICER","name":{"en":"Misaki Sato","ja":"佐藤 美咲"}},"csrfToken":"<token 2>"}

GET /api/v1/session
200 {"signedIn":true,"csrfToken":"<token 2>","officer":{...}}

DELETE /api/v1/session      X-CSRF-TOKEN: <token 2>
204
```

**Errors**

```json
{"code":"AUTH","messageKey":"M01","traceId":"f6d09390-dc06-4fee-98d1-d54fba6309c1"}
```

| Status and code | Key | When |
| --- | --- | --- |
| 401 `AUTH` | M01 | Sign-in failed, not signed in, or the session expired |
| 403 `DENIED` | M02 | CSRF token missing or wrong, or the role is not allowed |
| 404 `MISSING` | M03 | No such endpoint, or no such record for this officer. In A10 also a report whose file is missing |
| 409 `EVIDENCE` | M07 | A test report is incomplete, for another device or not reviewed |
| 409 `STATE` | M08 | The status of the review does not allow this action, or a condition of the approval is not met |
| 409 `STALE` | M09 | The review has changed since it was read. `revision` holds the current one, if known |
| 422 `POLICY` | M04 | The requirements are incomplete or invalid. `fields` names each problem |
| 422 `REQUEST` | M06 | The body is not valid JSON, or a value is invalid. A07 to A09, A11 and A12 name rejected values in `fields`. In A15 also an unknown format or language |
| 503 `STORAGE` | M10 | The evidence storage does not answer |
| 500 `SAVE` | M11 | Unexpected failure |

A failed sign-in never says why. A wrong password, an unknown or inactive account and empty fields all give the same 401. The `traceId` also appears on the log lines of that request.

**CSRF in the Vue frontend**

1. Call A01 when the page loads and keep `csrfToken` in memory, not in browser storage.
2. Send it as `X-CSRF-TOKEN` with every `POST`, `PUT` and `DELETE`.
3. After signing in, replace it with the token from the A02 response. The old one no longer works.
4. After signing out, or after any 401, call A01 again for a new token.
5. If signing in gives 403, the page was open too long. Call A01 and try again.

The token text differs in every response. That is intended, and earlier copies stay valid for the same session until sign-in or sign-out. Use relative URLs through the Vite proxy, so cookies work and no CORS rules are needed.

**Session**

- It ends after 30 minutes without a request, at sign-out, or when the backend restarts.
- Signing in changes the session ID, so an ID known beforehand is useless.
- The cookie is `HttpOnly`, `SameSite=Strict` and `Secure`. Only the `local` profile turns `Secure` off, because local development uses HTTP.
- If an account is deactivated, its next API call ends the session with 401. `ActiveOfficerInterceptor` checks this before every call under `/api/`, so services need no check of their own.

**Security log**

`AuthenticationLog` writes to the application log, not to `audit_event`:

```text
event=SIGN_IN outcome=SUCCESS officer=1 address=127.0.0.1
event=SIGN_IN outcome=FAILURE officer=unknown address=127.0.0.1
event=SIGN_OUT outcome=SUCCESS officer=1 address=127.0.0.1
```

It names officers by ID and never logs the name as typed, in case someone types a password there.

**Check it yourself**

With the backend running and the sample data registered:

```powershell
powershell -ExecutionPolicy Bypass -File scripts/Test-Login.ps1
```

The script asks for your `officer_demo` password, signs in, reads the session, signs out and confirms that access is refused afterwards. Every line should start with `OK`. It shows no password, token or cookie.

**Tests**

```powershell
.\mvnw.cmd verify "-Dtest=SecurityConfigTest" "-Dit.test=AuthenticationIT"
```

`AuthenticationIT` uses its own accounts in a temporary database, never `officer_demo` or the local records.

## Review list (A04)

`GET /api/v1/reviews` returns the signed-in officer's reviews and the dashboard counts. It is read-only: it never changes a status, a revision or an assessment.

| Parameter | Meaning | Answered with 422 `REQUEST` |
| --- | --- | --- |
| `clientRef` (optional) | Exact client reference, such as `Client A` | More than 40 characters, or control characters |
| `status` (optional) | One of the eight review statuses | Any other value |

Both can be combined. A missing or empty parameter matches everything. If nothing matches, the answer is 200 with zero counts and an empty list.

```text
GET /api/v1/reviews
```

With the registered sample data:

```json
{
  "counts": { "totalDevices": 2, "pendingReviews": 1, "approvedDevices": 1, "openGaps": 0 },
  "items": [
    {
      "reviewId": 1,
      "clientRef": "Client A",
      "projectRef": "PRJ-001",
      "projectName": { "en": "ERP Development", "ja": "ERPシステム開発" },
      "employeeRef": "EMP-002",
      "employeeName": { "en": "Aoi Yamada", "ja": "山田 葵" },
      "deviceRef": "PC-002",
      "status": "APPROVED",
      "passedCount": 5,
      "requiredCount": 5,
      "openGapCount": 0,
      "revision": 3
    },
    {
      "reviewId": 2,
      "clientRef": "Client B",
      "projectRef": "PRJ-002",
      "projectName": { "en": "Banking System", "ja": "銀行システム開発" },
      "employeeRef": "EMP-001",
      "employeeName": { "en": "Arjun", "ja": "アルジュン" },
      "deviceRef": "PC-001",
      "status": "REVIEW_REQUIREMENTS",
      "passedCount": null,
      "requiredCount": 5,
      "openGapCount": 0,
      "revision": 0
    }
  ]
}
```

The items are sorted by client, then review ID. `passedCount` is `null` until the first completed assessment. Zero means that every check failed. Errors follow the table under [Authentication](#authentication).

**Counts**

They are calculated from the rows in `items`, so they always match the list and its filters.

| Count | Rule |
| --- | --- |
| `totalDevices` | Different devices. A device with two reviews counts once |
| `pendingReviews` | Reviews with any status except `APPROVED` |
| `approvedDevices` | Different devices with an `APPROVED` review |
| `openGaps` | Sum of `openGapCount` |

`openGapCount` is the number of `GAP` findings in the latest completed run. Gaps of earlier runs are history and do not count. A gap stays open until a new run passes, even if IT has already responded. `pendingReviews` and `approvedDevices` add up to `totalDevices` only if each device has one review.

**How it works**

| Class | Task |
| --- | --- |
| `ReviewController` | Validates the filters and takes the officer from the session, never from the request |
| `ReviewService.list` | Read-only transaction, counts, response |
| `ReviewRepository.findAssigned` | The query. Returns one `AssignedReview` per review |

One SQL statement reads everything, whatever the number of reviews, so the list and the counts show the same moment. It selects the officer's reviews through `ix_review_officer_status`, joins the assignment and the run with the highest `run_no`, and counts the gaps of that run in a subquery. A left join keeps reviews without a run. Every request also reads the officer's account once.

**Tests**

```powershell
.\mvnw.cmd verify "-Dtest=SecurityConfigTest" "-Dit.test=ReviewListIT"
```

`ReviewListIT` uses its own temporary database, never the local records.

**Limits**

- There is no paging. The officer's whole list is returned.
- Clients are matched by their exact reference, including upper and lower case.

## Review details (A05)

`GET /api/v1/reviews/{id}` returns everything recorded for one review of the signed-in officer. It is read-only: it never confirms requirements, runs an assessment, or changes a status or revision.

| Request | Answer |
| --- | --- |
| Own review | 200 |
| Review of another officer, or an ID that does not exist | 404 `MISSING`, the same for both |
| Invalid ID, such as `0` or `abc` | 404 `MISSING` |
| Not signed in, session expired or account deactivated | 401 `AUTH` |
| Policy and assignment name different clients or projects | 500 `SAVE`. The log names the review |

```text
GET /api/v1/reviews/2
```

With the registered sample data, Client B. The IDs may differ, and three of the five rules are left out here:

```json
{
  "reviewId": 2,
  "status": "REVIEW_REQUIREMENTS",
  "revision": 0,
  "confirmed": false,
  "confirmedAt": null,
  "assignment": {
    "clientRef": "Client B",
    "projectRef": "PRJ-002",
    "projectName": { "en": "Banking System", "ja": "銀行システム開発" },
    "employeeRef": "EMP-001",
    "employeeName": { "en": "Arjun", "ja": "アルジュン" },
    "deviceRef": "PC-001",
    "startDate": "2027-01-12",
    "endDate": null
  },
  "policy": {
    "policyId": 2,
    "version": "CNT-002 v1",
    "effectiveDate": "2026-12-01",
    "frozen": false,
    "rules": [
      { "controlCode": "USB", "clause": "§4.1", "operator": "EQ", "targetValue": "BLOCKED", "unit": null },
      { "controlCode": "LOCK", "clause": "§4.3", "operator": "LTE", "targetValue": "5", "unit": "min" }
    ]
  },
  "settings": [],
  "latestRun": null,
  "request": null,
  "evidence": []
}
```

These parts are filled as the review progresses:

| Field | Contents | Empty until |
| --- | --- | --- |
| `settings` | `controlCode`, `observedValue`, `source`, `observedAt`, `verified`. Values are `null` where a draft is incomplete | Settings are recorded |
| `latestRun` | `runId`, `runNo`, `assessedAt`, `passedCount`, `requiredCount`, and `findings` with `controlCode`, `effectiveValue`, `outcome`, `reason` | The first completed assessment |
| `request` | `correctionId`, `runId`, `status`, `ownerTeam`, `dueDate`, `instructions`, `items` with `itemId`, `controlCode`, `requestedValue` and the `previousValue` that caused the gap, the latest `response` with its version, decision and return reason, every response in `history`, latest first, and `scenarios`, which A09 can simulate now | A correction is requested |
| `evidence` | Reports of that response, with `openedAt` and `reviewedAt` | IT responds |

- `policy.frozen` is `true` once any review has confirmed this agreement version. Its rules can then no longer change.
- Lists are in the order BR-01 to BR-05. Dates are `YYYY-MM-DD` and times are UTC.
- `request` is the most recent correction request. It stays after the recheck, so compare its `runId` with `latestRun.runId`.
- `initialRun` is the first assessment, in the same form as `latestRun`. `acceptedEvidence` lists the accepted reports of all requests, each with `correctionId`, `version`, `previousValue` and `report`.
- `approvalChecks` lists the four conditions of [A14](#approve-and-report-a14-and-a15), each with `code` and `passed`. `approval` has `runId`, `approvedBy` and `approvedAt`, or is null.
- Send `revision` as `If-Match` with the next command.
- The storage location of a report, the officer and account data are never returned.

**How it works**

| Class | Task |
| --- | --- |
| `ReviewController` | Takes the officer from the session, never from the request |
| `ReviewService.detail` | Reads the records and checks that policy and assignment match |
| `ReviewDetailResponse` | The answer |

- `findByIdAndOfficerId` finds the review only if it belongs to the officer, and loads its assignment and policy with it.
- Each other kind of record is read with one statement, whatever the number of rows. An unassessed review takes 7 statements and a complete one 14, including the account check.
- The transaction is read-only at `REPEATABLE READ`. All statements see the same moment, so the revision always belongs to the details next to it. Commands must keep `READ COMMITTED`, as described under [Integrity rules](#integrity-rules-and-transactions).

**Tests**

```powershell
.\mvnw.cmd verify "-Dtest=SecurityConfigTest" "-Dit.test=ReviewDetailIT"
```

`ReviewDetailIT` uses its own temporary database, never the local records.

**Limits**

- Of the runs, only the first and the latest are returned. Of the requests, only the latest, with the reports of its latest response. The others stay in the database, and the printed report (A15) lists them all.
- Tomcat rejects malformed addresses, such as an ID containing `%00`, with its own 400 page instead of a JSON error.

## Confirm requirements (A06)

`PUT /api/v1/reviews/{id}/policy` saves the officer's corrections to the rules and confirms the agreement version, in one step. This cannot be undone.

```text
PUT /api/v1/reviews/2/policy
If-Match: "0"
X-CSRF-TOKEN: <token from A01 or A02>
```

```json
{
  "version": "CNT-002 v1",
  "effectiveDate": "2026-12-01",
  "rules": [
    { "controlCode": "USB", "clause": "§4.1", "operator": "EQ", "targetValue": "BLOCKED" },
    { "controlCode": "MAIL", "clause": "§4.2", "operator": "EQ", "targetValue": "BLOCKED" },
    { "controlCode": "LOCK", "clause": "§4.3", "operator": "LTE", "targetValue": "5" },
    { "controlCode": "DISK", "clause": "§4.4", "operator": "EQ", "targetValue": "ENABLED" },
    { "controlCode": "FIREWALL", "clause": "§4.5", "operator": "EQ", "targetValue": "ENABLED" }
  ],
  "assignmentVerified": true,
  "requirementsReviewed": true
}
```

The answer is 200 with `reviewId`, `status` (`READY_TO_ASSESS`), the new `revision`, `confirmedAt`, and `policy` in the same form as in A05.

**Checks, in this order**

| Check | If it fails |
| --- | --- |
| The review belongs to the officer | 404 `MISSING` |
| `If-Match` is the current revision, in quotes. A missing or unreadable value fails too | 409 `STALE` |
| The status is `REVIEW_REQUIREMENTS` | 409 `STATE` |
| The input follows the rules below | 422 `POLICY` |

| Input | Rule | Name in `fields` |
| --- | --- | --- |
| `version` | The agreement version of the review, for the client and project of the assignment | `version` |
| `effectiveDate` | The date stored for that version, and not after the assignment starts | `effectiveDate` |
| `rules` | Each of the five controls exactly once, and no others | Control code, or `rules` for an unknown one |
| `operator` | `LTE` for `LOCK`, `EQ` for the others | Control code |
| `targetValue` | `USB`, `MAIL`: `ALLOWED` or `BLOCKED`. `DISK`, `FIREWALL`: `ENABLED` or `DISABLED`. `LOCK`: whole minutes from 1 to 60 | Control code |
| `clause` | 1 to 200 characters, not blank | Control code |
| `assignmentVerified`, `requirementsReviewed` | Both `true` | The same name |

If another review has already confirmed the version, its rules are frozen. The request succeeds only if every rule is the same as the stored one. Otherwise the differing controls are in `fields`.

**How it works**

`PolicyService.confirm` does everything in one `READ COMMITTED` transaction:

1. Lock the review row and make the checks above.
2. Take the lock that the V6 triggers use for this policy, then check whether it is frozen. Reviews that share a policy therefore wait for each other.
3. Write the changed rules.
4. Set `confirmed_at` and the status. The revision increases by one.
5. Add one `POLICY_CONFIRMED` audit event. It names the version and each change, such as `LOCK changed from 5 to 10.`

If any step fails, nothing is saved. When the same request arrives twice, the second waits and then gets 409 `STALE`.

**Tests**

```powershell
.\mvnw.cmd verify "-Dtest=SecurityConfigTest" "-Dit.test=PolicyConfirmationIT"
```

`PolicyConfirmationIT` uses its own temporary database, never the local records.

**Limits**

- A new agreement version cannot be created, and a confirmed version can never be corrected.
- The acknowledgements are checked but not stored separately.

## Agreement document (additional endpoint)

`GET /api/v1/reviews/{id}/agreement?lang=en` returns the agreement of a review as a PDF. Use `lang=ja` for Japanese. This endpoint belongs to the prototype and is not one of the designed operations A01 to A16.

| Request | Answer |
| --- | --- |
| Own review | 200 `application/pdf`, not cached |
| Review of another officer, unknown ID, or a version without a document | 404 `MISSING` |
| `lang` missing, or anything but `en` or `ja` | 422 `REQUEST` |
| Not signed in | 401 `AUTH` |

The documents are fictional and say so on the first page. They are in `src/main/resources/agreements`, one file per language. `index.json` there links each client, project and version to its files. The backend chooses the file from the stored review, so a request can never name one. It does not start if a listed file is missing.

The PDFs show the original agreement. Correcting a rule in A06 never changes them, and the backend never reads rules from them.

**Changing or adding a document**

1. Edit the agreements in `scripts/agreements/generate.mjs`, and add new ones to `index.json`.
2. Create the PDFs. This needs Node.js, Chrome or Edge, and the BIZ UDPGothic font that comes with Windows:

   ```powershell
   node scripts/agreements/generate.mjs
   ```

3. Run the tests. They compare the PDFs with the sample data and check that the fonts are embedded:

   ```powershell
   .\mvnw.cmd verify "-Dtest=AgreementDocumentsTest" "-Dit.test=AgreementIT"
   ```

## Assess a device (A07)

`POST /api/v1/reviews/{id}/runs` records the settings IT reported and compares them with the confirmed requirements. The officer enters the values. Nothing is read from the device.

```text
POST /api/v1/reviews/2/runs
If-Match: "1"
X-CSRF-TOKEN: <token from A01 or A02>
```

```json
{
  "source": "IT sample",
  "observedAt": "2026-12-27T09:00:00+09:00",
  "values": { "USB": "ALLOWED", "MAIL": "ALLOWED", "LOCK": 15, "DISK": "ENABLED", "FIREWALL": "ENABLED" }
}
```

The report decides which of two answers comes back:

| | Complete report | Incomplete report |
| --- | --- | --- |
| Answer | 201 with `runId`, `runNo`, `assessedAt`, `passedCount`, `requiredCount`, `findings` | 200 with `code` `INCOMPLETE`, `messageKey` `M05` and `fields`, which names what is missing |
| Status | `READY_FOR_APPROVAL` if all five pass, otherwise `GAPS_FOUND` | `EVIDENCE_NEEDED` |
| Saved | Five settings, one assessment, five findings | Five settings, some of them empty |
| Audit event | `RUN_SAVED`, `SUCCESS` | `DRAFT_SAVED`, `INCOMPLETE` |

Both also contain `reviewId`, `status`, the new `revision` and `settings`. For the example above, USB, MAIL and LOCK are gaps, and DISK and FIREWALL pass.

A draft can be sent again as often as needed, and each one replaces the last. After an assessment, the settings can no longer change. Later runs come from accepted corrections (A13). Passing all five checks does not approve the device.

**Checks, in this order**

| Check | If it fails |
| --- | --- |
| The review belongs to the officer | 404 `MISSING` |
| `If-Match` is the current revision, in quotes | 409 `STALE` |
| The status is `READY_TO_ASSESS` or `EVIDENCE_NEEDED`, and there is no assessment yet | 409 `STATE` |
| The policy belongs to the client and project of the assignment and has five rules | 422 `POLICY` |
| The report can be stored, as described below | 422 `REQUEST` |

| Input | Makes a draft | Refused with 422, nothing saved |
| --- | --- | --- |
| `source` | Missing or blank | Over 120 characters, or control characters |
| `observedAt` | Missing or blank | In the future, not a date and time, or without an offset |
| `values` | A control is missing, or its value cannot be compared, such as `0` minutes or an unknown word | An unknown or repeated control code, or a value over 64 characters |

An invalid value in a draft is stored as reported and counts as unverified. Without a source and time, no value counts as verified. In A05 and A07, `settings[].verified` shows this. Anything else in the request, such as a result, is ignored.

**Comparison**

`AssessmentService.evaluate` uses the operator and target of each confirmed rule. `EQ` needs the same value. `LTE` passes up to and including the maximum, so with a limit of 5 minutes, 5 passes and 6 is a gap.

**How it works**

Everything happens in one `READ COMMITTED` transaction. It locks the review, saves the settings, then the assessment and its findings, the status and one audit event. The revision increases by one. If any step fails, nothing is saved. When the same request arrives twice, the second waits and then gets 409 `STALE`.

The settings are written before the findings, because the database refuses changes to a setting once a finding refers to it.

**Tests**

```powershell
.\mvnw.cmd verify "-Dtest=AssessmentServiceTest" "-Dit.test=AssessmentIT"
```

`AssessmentIT` uses its own temporary database, never the local records. It assesses Client B with `client-b-observations.json`.

## Request corrections (A08)

`POST /api/v1/reviews/{id}/corrections` asks the IT team to correct every gap of the latest assessment. No email or notification is sent.

```text
POST /api/v1/reviews/2/corrections
If-Match: "2"
X-CSRF-TOKEN: <token from A01 or A02>
```

```json
{ "runId": 71, "ownerTeam": "IT", "dueDate": "2027-01-15", "instructions": "Correct USB, email and screen lock." }
```

The answer is 201 with `reviewId`, `status` (`IN_PROGRESS`), the new `revision`, `correctionId`, and `request` in the same form as in A05. Its `items` are the failed controls. The server reads them from the findings and takes each requested value from the agreement. Gaps sent by the browser are ignored.

**Checks, in this order**

| Check | If it fails |
| --- | --- |
| The review belongs to the officer | 404 `MISSING` |
| `If-Match` is the current revision, in quotes | 409 `STALE` |
| The status is `GAPS_FOUND`, the latest run has gaps, and it has no request yet | 409 `STATE` |
| The input follows the rules below | 422 `REQUEST` |

| Input | Rule |
| --- | --- |
| `runId` | The latest run |
| `ownerTeam` | `IT` |
| `dueDate` | `YYYY-MM-DD`, today or later in Japan |
| `instructions` | 1 to 1000 characters without surrounding spaces. Line breaks are allowed, other control characters are not |

The request, its items, the status and one `CORRECTION_CREATED` event are saved in one transaction. The revision increases by one.

## Simulate the IT response (A09)

`POST /api/v1/corrections/{id}/simulate` stands in for the IT administrator, who has no login. It makes up one test report for each requested correction. It never checks or changes a device.

```text
POST /api/v1/corrections/80/simulate
If-Match: "3"
X-CSRF-TOKEN: <token from A01 or A02>

{ "scenario": "ALL_FIXED" }
```

| Scenario | Reported values |
| --- | --- |
| `ALL_FIXED` | Every requested value |
| `LOCK_6` | The same, but the screen lock is one minute above its limit. For Client B, that is six minutes. Only available if the lock was requested |
| `WRONG_DEVICE` | Every requested value, but the first report names the device `PC-999`. An invalid submission for AC-10, which the officer can only return |

The answer is 201 with `reviewId`, `status` (`REVIEW_EVIDENCE`), the new `revision`, `responseId`, `version`, `evidenceIds`, and `request` and `evidence` in the same form as in A05. Nothing is accepted, assessed again or approved.

**Checks, in this order**

| Check | If it fails |
| --- | --- |
| `policygap.simulated-it.enabled` is `true`. Only the `local` profile turns it on | 403 `DENIED` |
| The request belongs to a review of the officer | 404 `MISSING` |
| `If-Match` is the current revision of the review, in quotes | 409 `STALE` |
| The status is `IN_PROGRESS` and the request is open | 409 `STATE` |
| The scenario is available for this request | 422 `REQUEST` |
| Each correction has one report, for the assigned device, with a usable time and value. Only `WRONG_DEVICE` may contain one report for `PC-999` | 409 `EVIDENCE` |
| The files can be stored | 503 `STORAGE` |

**Report files**

Each report is a one-page PDF in English and Japanese, marked as simulated. It is written to the private container `evidence` as `reviews/{id}/requests/{id}/v{version}/item-{id}-{random}.pdf`. That name is only in `evidence.blob_key`, never in an answer. A file is never replaced. With the `local` profile, the storage is Azurite from `docker/compose.yaml`. If you changed its port, set `EVIDENCE_STORAGE_CONNECTION_STRING`.

Files cannot take part in a database transaction, so the order is:

1. Check the request and write the PDFs.
2. Store the files. No transaction is open meanwhile.
3. Lock the review and check the request again. Save the response, its reports, the status and one `RESPONSE_SIMULATED` event, with the actor type `SIMULATED_IT` and the officer who started it.

If step 2 or 3 fails, nothing is saved in the database. `EvidenceCleanup` then removes the stored files, after checking that no saved report uses them. If the storage is down, it tries again every minute.

The PDFs use the font BIZ UDPGothic from `src/main/resources/fonts`, under the SIL Open Font License in `OFL.txt`.

**Tests**

```powershell
.\mvnw.cmd verify "-Dtest=TestReportPdfTest,EvidenceStorageTest" "-Dit.test=CorrectionIT,SimulationIT,EvidenceStorageIT"
```

They use their own temporary database and Azurite container, never the local records or files.

**Limits**

- The list of files to remove is in memory. If the backend stops before removing them, they stay in the storage as unused private files.
- The PDF names the request, version and control, but not the evidence ID, because that exists only after the files are stored.

## Review the evidence (A10 to A13)

| Operation | Body | Answer |
| --- | --- | --- |
| A10 `GET /api/v1/evidence/{id}` | | 200 with the PDF, `Cache-Control: no-store, private`. Works for every version of a response and marks nothing |
| A11 `PUT /api/v1/evidence/{id}/review` | `{"action":"OPEN"}`, later `{"action":"REVIEW"}` | 200 with `reviewId`, `revision`, `evidenceId`, `openedAt` and `reviewedAt` |
| A12 `POST /api/v1/responses/{id}/return` | `{"reason":"…"}` | 200 with `reviewId`, `status` (`IN_PROGRESS`), `revision`, `responseId`, `version` and `request` |
| A13 `POST /api/v1/responses/{id}/accept` | None. Any values are ignored | 201 with `reviewId`, `status`, `revision`, `runId`, `passedCount`, `latestRun` and `request` |

`request` and `latestRun` have the same form as in A05. A11 to A13 need the CSRF token and `If-Match` with the current revision. Each one raises the revision by one, so reviewing three reports raises it by six.

**Marks (A11)**

- The browser sends `OPEN` once the report is on the screen. `REVIEW` needs an earlier `OPEN` by the same officer, otherwise the answer is 409 `EVIDENCE`. Repeating either one is a 409 `STATE`.
- A mark says that the officer has looked at the report. It does not accept it, so an unusable report can be marked too.

**Return (A12)**

- The reason has 1 to 500 characters after trimming. The reports may be unread or unusable.
- The response becomes `RETURNED`, and the request stays open. The reports and their marks stay as they are. No assessment is created. The next A09 adds a new version without marks.

**Accept (A13)**

1. The request covers every gap of the latest run. Each correction has exactly one report. Each report names the assigned device, a tester, a method, a result, a time that is not in the future and a valid value. This officer has reviewed all of them. Otherwise the answer is 409 `EVIDENCE`, and only a return is possible.
2. The response becomes `ACCEPTED` and the request `CLOSED`.
3. All five controls are compared again with the confirmed requirements, by the same code as in A07. The corrected ones use the values of the reports. The others keep the value of the previous run.
4. The new run and its five findings are saved. The status becomes `READY_FOR_APPROVAL` if all five pass, otherwise `GAPS_FOUND`, which allows another request. Nothing is approved.

A11 to A13 lock the review, and save their changes and audit events in one transaction. The events are `OPENED`, `REVIEWED`, `RETURNED` with the reason, and `ACCEPTED` followed by `RUN_SAVED`. All three refuse an older version or a decided response with 409 `STATE`.

**Tests**

```powershell
.\mvnw.cmd verify "-Dtest=AssessmentServiceTest,EvidenceStorageTest" "-Dit.test=EvidenceReviewIT"
```

**Limits**

- The server cannot know whether the officer really saw a report. It relies on the browser to send `OPEN` after displaying it.
- A mark belongs to one officer. If a review is transferred in between, the new officer has to return the response.
- A13 checks the data of the reports, not whether their files still exist.

## Approve and report (A14 and A15)

| Operation | Input | Answer |
| --- | --- | --- |
| A14 `POST /api/v1/reviews/{id}/approval` | `{"runId":72,"confirmed":true}`, CSRF token and `If-Match` | 201 with `reviewId`, `status` (`APPROVED`), `revision`, `runId`, `approvedBy` and `approvedAt` |
| A15 `GET /api/v1/reviews/{id}/report` | `format=csv` or `print`, and `lang=en` or `ja` | 200 with the file, `Cache-Control: no-store, private` |

**Approval (A14)**

`ApprovalRules` decides on these conditions. A05 shows the same results in `approvalChecks`.

| Condition | Holds if |
| --- | --- |
| `REQUIREMENTS_CONFIRMED` | The requirements are confirmed |
| `CONTROLS_PASSED` | The latest run has one finding for each of the five controls, and all are `PASS` |
| `CORRECTIONS_CLOSED` | No correction request is open |
| `EVIDENCE_REVIEWED` | Every gap of any run has an accepted and reviewed report for the assigned device. Without gaps, none is needed |

- The status has to be `READY_FOR_APPROVAL`, `confirmed` has to be `true` and `runId` has to be the latest run. If anything is missing, the answer is 409 `STATE` and the log names the failed conditions.
- The officer comes from the session and the time from the server. The request cannot set them.
- The review is locked first. The approval, the status, the revision and the `APPROVED` audit event are saved in one transaction. A second request at the same time waits and then gets 409 `STALE`.
- An approval is final. It does not give anyone access to a project or another system.

**Report (A15)**

| Format | Contents |
| --- | --- |
| `csv` | UTF-8 with byte order mark, so that Excel reads Japanese. A header and one row for each control. Every row repeats the data of the review |
| `print` | HTML page for A4 with the whole correction history. The browser prints it or saves it as a PDF |

- Only an approved review has a report. Otherwise the answer is 409 `STATE`. The review of another officer is a 404.
- The report describes the approved run and is built from the database on every call. Each call saves one `REPORT_EXPORTED` event with format and language. Status and revision stay the same.
- Every CSV value is quoted. A value that a spreadsheet could run as a formula starts with an apostrophe, even if spaces come first. The page escapes every value and contains no scripts.
- Both formats say that the data is fictional and that no laptop was scanned. Neither contains storage locations.
- The labels are in `src/main/resources/reports`. Text entered by the officer, such as instructions, is not translated.

**Tests**

```powershell
.\mvnw.cmd verify "-Dtest=ReportCsvTest" "-Dit.test=ApprovalIT,ReportIT"
```

**Limits**

- There is no stored report number. `REV-` followed by the review ID identifies the report.
- The server can record that it generated a report, not whether someone printed or saved it.
- The server creates no PDF of the report. The design asks only for the printable page.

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
- **Keep the default `READ COMMITTED` isolation in every transaction that writes.** Rule edits and confirmations of the same policy wait for each other, and so do new runs and approvals of the same review. The one that waits is then checked against what the other committed. This does not hold at `REPEATABLE READ`.

V6 also checks existing records. If any break the rules, it lists them and applies nothing.

The database does not check whether `PASS` or `GAP` is the correct result for a value, the order of status changes, the policy's effective date, or future dates. The application must.

## Persistence conventions

| Package | Contents |
| --- | --- |
| `entity` | 15 entities, one per table, covering all 98 columns |
| `repository` | 15 repositories |
| `common` | 10 enums that are stored as text with exactly the names the database allows, and `SimulationScenario`, which is not stored in a column of its own |

**Entities**

- Relationships are lazy and point from child to parent only. Nothing cascades. Read related data inside a transaction, or use a repository method that loads it with `@EntityGraph`.
- Records that never change are marked `@Immutable` and have no setters. Hibernate ignores changes to them, and PostgreSQL refuses them.
- `Officer`, `Assignment`, `Policy`, `Rule` and `Review` are preloaded, so they have no public constructor.
- Methods such as `Review.changeStatus` only set values. Whether a step is allowed is for the service to decide.
- Timestamps are `Instant`. The database keeps milliseconds, so truncate a new value with `truncatedTo(ChronoUnit.MILLIS)` before comparing it with a stored one.

**Names**

| Name | English | Japanese | If both are missing |
| --- | --- | --- | --- |
| Officer | `officer_name` | `officer_name_ja` | `login_name` |
| Employee | `employee_name` (required) | `employee_name_ja` | `employee_ref` |
| Project | `project_name` | `project_name_ja` | `project_ref` |

- `getOfficerName()`, `getEmployeeName()` and `getProjectName()` return a `LocalizedName` with `en` and `ja`. If one language is missing, both contain the other.
- Return both languages from the API, so the browser can switch language without reloading or storing names of its own.
- `project_ref` is an identifier such as `PRJ-001`. It links an assignment to its policy, so never use it for a translated name.

**Repositories**

- They extend `Repository`, not `JpaRepository`, and declare only what the workflow needs. There are no delete methods.
- To update a record, load it inside a transaction and change it. Hibernate writes the change at commit.
- `ControlCode` is declared in the order BR-01 to BR-05. Rules, settings and findings are returned in no particular order, so sort by it before display.
- `findAssigned` returns `AssignedReview` rows for the list, not entities. Use `findByIdAndOfficerId` to work with one review.
- For the audit history, start with `ScrollPosition.keyset()` and continue from the position of the last event received.

**Revision**

`Review.revision` is the optimistic lock. Every successful command must increase it by exactly one. A failed command leaves it unchanged.

| The command | Load the review with |
| --- | --- |
| Changes the review, for example its status | `findByIdAndOfficerId` |
| Leaves the review unchanged, for example marking a report | `findForRevisionIncrement` |
| May do either, for example saving a draft again | `findForUpdate`, then call `entityManager.lock(review, LockModeType.PESSIMISTIC_FORCE_INCREMENT)` only if nothing on the review will change. The new revision is available at once |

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

`AuditEvent` rejects other combinations. Sign-in and sign-out are not review events. They go to the application security log, described under [Authentication](#authentication).

To run only the persistence tests:

```powershell
.\mvnw.cmd verify "-Dit.test=EntityMappingIT,RepositoryIT,PersistenceRulesIT"
```

## Packages

Under `com.policygapmanagement`: `controller`, `service`, `repository`, `entity`, `dto`, `config`, `security`, `exception` and `common`.
