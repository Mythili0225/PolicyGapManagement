# PolicyGapManagement backend

Spring Boot 4.2.1 on Java 21. This is the project foundation: there is no business logic, sign-in or business table yet.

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

`policygap_app` has no access to a new table until a migration grants it, for example:

```sql
GRANT SELECT, INSERT, UPDATE ON review TO policygap_app;
GRANT SELECT, INSERT ON audit_event TO policygap_app; -- append only
```

Put migrations in `src/main/resources/db/migration`, named like `V1__create_tables.sql`. Hibernate only checks that entities match the schema.

## Packages

Under `com.policygapmanagement`: `controller`, `service`, `repository`, `entity`, `dto`, `config`, `security`, `exception` and `common`.
