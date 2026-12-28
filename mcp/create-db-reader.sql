-- Creates loanportal_reader, the database user the DBHub MCP server signs in with (ADR 0010). It can read every table
-- in the public schema and change none of them. Run it with `docker compose run --rm db-reader-setup`, once per database and
-- again after changing POSTGRES_READER_PASSWORD: it is safe to rerun. Not a Flyway migration, because the user is a
-- developer's tool rather than part of the application's schema.
\set ON_ERROR_STOP on
-- Keeps the password out of the server's log, also when a statement fails.
SET log_statement = 'none';
SET log_min_error_statement = 'panic';

\getenv reader_password POSTGRES_READER_PASSWORD

SELECT 'CREATE ROLE loanportal_reader'
WHERE NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'loanportal_reader') \gexec

ALTER ROLE loanportal_reader
    WITH LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS PASSWORD :'reader_password';
-- PostgreSQL lets every user change its own password and settings; a rerun puts both back. Settings for one database
-- are stored separately and win over the others, so both kinds are reset.
ALTER ROLE loanportal_reader RESET ALL;
ALTER ROLE loanportal_reader IN DATABASE loanportal RESET ALL;

-- PostgreSQL lets every user do the following by default. The app needs none of it, and connects as a superuser,
-- which these don't limit: create temporary tables, create large objects, and connect to the other databases.
REVOKE TEMPORARY ON DATABASE loanportal FROM PUBLIC;
REVOKE EXECUTE ON FUNCTION lo_create(oid), lo_creat(integer), lo_from_bytea(oid, bytea) FROM PUBLIC;
REVOKE CONNECT, TEMPORARY ON DATABASE postgres, template1 FROM PUBLIC;

GRANT CONNECT ON DATABASE loanportal TO loanportal_reader;
GRANT USAGE ON SCHEMA public TO loanportal_reader;
GRANT SELECT ON ALL TABLES IN SCHEMA public TO loanportal_reader;
-- Tables that Flyway, connecting as loanportal, creates later.
ALTER DEFAULT PRIVILEGES FOR ROLE loanportal IN SCHEMA public GRANT SELECT ON TABLES TO loanportal_reader;
