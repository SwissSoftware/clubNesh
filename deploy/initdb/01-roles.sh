#!/bin/sh
# Database roles of ClubNesh (design decision 2), production variant of dev-initdb/01-roles.sql with the passwords
# from deploy/.env. Runs once, on an empty data volume.
#   clubnesh_owner     runs the Flyway migrations and owns the tables.
#   clubnesh_app       runtime role: DML only, no BYPASSRLS; sees only rows of the club in app.club_id.
#   clubnesh_platform  platform operator actions (create/delete club, login before the club is chosen).
# The table grants for clubnesh_app and clubnesh_platform are part of the Flyway migrations.
set -eu

psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" \
	-v owner_password="$CLUBNESH_DB_OWNER_PASSWORD" \
	-v app_password="$CLUBNESH_DB_APP_PASSWORD" \
	-v platform_password="$CLUBNESH_DB_PLATFORM_PASSWORD" <<'SQL'
CREATE ROLE clubnesh_owner LOGIN PASSWORD :'owner_password' NOSUPERUSER NOBYPASSRLS;
CREATE ROLE clubnesh_app LOGIN PASSWORD :'app_password' NOSUPERUSER NOBYPASSRLS;
CREATE ROLE clubnesh_platform LOGIN PASSWORD :'platform_password' NOSUPERUSER NOBYPASSRLS;

DO $$
BEGIN
	EXECUTE format('ALTER DATABASE %I OWNER TO clubnesh_owner', current_database());
	EXECUTE format('GRANT CONNECT ON DATABASE %I TO clubnesh_app, clubnesh_platform', current_database());
END
$$;

-- pg_trgm needs a superuser; create it here so the migrations need not.
CREATE EXTENSION IF NOT EXISTS pg_trgm;
ALTER SCHEMA public OWNER TO clubnesh_owner;
REVOKE CREATE ON SCHEMA public FROM PUBLIC;
GRANT USAGE ON SCHEMA public TO clubnesh_app, clubnesh_platform;

-- Only the superuser may connect to the default databases.
REVOKE CONNECT ON DATABASE postgres FROM PUBLIC;
REVOKE CONNECT ON DATABASE template1 FROM PUBLIC;
SQL
