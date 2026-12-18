-- Synthetic test data for local development only (no real persons). Idempotent: running it again changes nothing.
--   Testverein Alpha (test-alpha): admin@example.ch is ADMIN, trainer@example.ch is TRAINER.
--   Testverein Beta  (test-beta):  admin@example.ch is TRAINER; the club has no logo.
-- All accounts share the password from README.md in this folder. Apply as superuser (bypasses row-level security):
--   docker exec -i clubnesh-dev-postgres-1 psql -U postgres -d clubnesh < deploy/dev-seed/test-clubs.sql
BEGIN;
INSERT INTO club (code, name) VALUES ('test-alpha', 'Testverein Alpha'), ('test-beta', 'Testverein Beta')
	ON CONFLICT (code) DO NOTHING;
INSERT INTO app_user (email, display_name, password_hash) VALUES
	('admin@example.ch', 'Test Admin', '$argon2id$v=19$m=16384,t=2,p=1$j4LM1rWqEOwI3/F9ag7sfg$2fiOFI/S9ccVl3jbfvUgH66IhI9NW14e8wnKqMCGxrY'),
	('trainer@example.ch', 'Test Trainer', '$argon2id$v=19$m=16384,t=2,p=1$j4LM1rWqEOwI3/F9ag7sfg$2fiOFI/S9ccVl3jbfvUgH66IhI9NW14e8wnKqMCGxrY')
	ON CONFLICT (email) DO NOTHING;
INSERT INTO user_club_role (club_id, user_id, role)
SELECT c.id, u.id, r.role
FROM (VALUES ('test-alpha', 'admin@example.ch', 'ADMIN'), ('test-alpha', 'trainer@example.ch', 'TRAINER'),
	('test-beta', 'admin@example.ch', 'TRAINER')) AS r (code, email, role)
JOIN club c ON c.code = r.code
JOIN app_user u ON u.email = r.email
ON CONFLICT DO NOTHING;
COMMIT;
