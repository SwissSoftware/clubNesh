-- Database roles of ClubNesh (design decision 2). Development and test passwords only.
--   clubnesh_owner     runs the Flyway migrations and owns the tables.
--   clubnesh_app       runtime role: DML only, no BYPASSRLS; sees only rows of the club in app.club_id.
--   clubnesh_platform  platform operator actions (create/delete club, login before the club is chosen).
-- The table grants for clubnesh_app and clubnesh_platform are part of the Flyway migrations.
-- Runs on the database being initialised (POSTGRES_DB in Docker, also used by the Testcontainers tests).
CREATE ROLE clubnesh_owner LOGIN PASSWORD 'clubnesh_owner' NOSUPERUSER NOBYPASSRLS;
CREATE ROLE clubnesh_app LOGIN PASSWORD 'clubnesh_app' NOSUPERUSER NOBYPASSRLS;
CREATE ROLE clubnesh_platform LOGIN PASSWORD 'clubnesh_platform' NOSUPERUSER NOBYPASSRLS;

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
