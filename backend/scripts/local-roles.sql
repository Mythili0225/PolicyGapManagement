-- Creates or updates the two restricted accounts. Safe to run again. Touches no tables or data.
-- Run through Initialize-LocalDatabase.ps1, which supplies the password variables.
\set ON_ERROR_STOP on
BEGIN;

SELECT format('CREATE ROLE %I', r)
FROM unnest(ARRAY['policygap_migrator', 'policygap_app']) AS r
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = r)
\gexec

ALTER ROLE policygap_migrator LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS PASSWORD :'migration_password';
ALTER ROLE policygap_app LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS PASSWORD :'app_password';

REVOKE ALL ON DATABASE policygapmanagement_db FROM PUBLIC;
GRANT CONNECT ON DATABASE policygapmanagement_db TO policygap_migrator, policygap_app;

REVOKE ALL ON SCHEMA public FROM PUBLIC;
GRANT USAGE, CREATE ON SCHEMA public TO policygap_migrator;
GRANT USAGE ON SCHEMA public TO policygap_app;

-- No default table privileges: each migration grants policygap_app only what it needs.
COMMIT;
