# Datenbank-Migrationen

Migrationen liegen in `backend/src/main/resources/db/migration` (Flyway, `V<n>__<name>.sql`) und laufen als
`clubnesh_owner`. Die Anwendung arbeitet zur Laufzeit als `clubnesh_app` (nur DML, Row-Level Security gilt), Aktionen
des Plattformbetreibers laufen als `clubnesh_platform`.

## Regeln

1. **Jede vereinsbezogene Tabelle hat `club_id uuid NOT NULL`** mit Fremdschlüssel auf `club (id) ON DELETE CASCADE`.
2. **Row-Level Security ist aktiviert und erzwungen**, mit einer Policy für `clubnesh_app` auf `app_club_id()` für
   `USING` und `WITH CHECK`. `app_club_id()` liest die transaktionslokale Einstellung `app.club_id`, die der
   `TenantTransactionManager` zu Beginn jeder Transaktion setzt.
3. **Fremdschlüssel zwischen Vereinstabellen sind zusammengesetzt** (`(club_id, member_id)`), damit kein Datensatz auf
   einen Datensatz eines anderen Vereins zeigen kann. Dafür braucht die Zieltabelle `UNIQUE (club_id, id)`.
4. **Rechte werden pro Tabelle vergeben**, nur so weit nötig (`GRANT SELECT, INSERT, UPDATE, DELETE … TO
   clubnesh_app`). `clubnesh_platform` erhält nur Rechte auf Plattformtabellen.
5. **Views mit `club_id` werden mit `WITH (security_invoker = true)` angelegt**, sonst lesen sie als Besitzer an der
   Row-Level Security vorbei.
6. Rückwärtskompatible Migrationen bevorzugen (alle Vereine teilen eine Datenbank).

`RlsCoverageTest` prüft Regeln 2 und 5 gegen den Postgres-Katalog und bricht den Build ab, wenn eine Tabelle oder View
mit `club_id` ungeschützt ist.

## Vorlage

```sql
CREATE TABLE example (
	id uuid NOT NULL DEFAULT gen_random_uuid(),
	club_id uuid NOT NULL REFERENCES club (id) ON DELETE CASCADE,
	member_id uuid NOT NULL,
	note text,
	PRIMARY KEY (id),
	UNIQUE (club_id, id),
	FOREIGN KEY (club_id, member_id) REFERENCES member (club_id, id) ON DELETE CASCADE
);

ALTER TABLE example ENABLE ROW LEVEL SECURITY;
ALTER TABLE example FORCE ROW LEVEL SECURITY;
CREATE POLICY example_tenant ON example TO clubnesh_app
	USING (club_id = app_club_id()) WITH CHECK (club_id = app_club_id());
GRANT SELECT, INSERT, UPDATE, DELETE ON example TO clubnesh_app;

-- Views:
CREATE VIEW example_summary WITH (security_invoker = true) AS
	SELECT club_id, count(*) AS notes FROM example GROUP BY club_id;
GRANT SELECT ON example_summary TO clubnesh_app;
```

**Plattformtabellen mit `club_id`** (z. B. `public_event_link`, siehe `docs/events.md`) brauchen für
`RlsCoverageTest` trotzdem die Policy für `clubnesh_app`. Ohne `GRANT` gibt sie `clubnesh_app` keinen Zugriff.
Geschrieben wird dann über eine `SECURITY DEFINER`-Funktion, die `club_id = app_club_id()` prüft. Weil die Funktion als
Eigentümer läuft und die Row-Level Security erzwungen ist, braucht auch `clubnesh_owner` eine Policy.

Neue Tabellen müssen zusätzlich im Datenexport (`2.9`) und, falls nötig, in den Testbereinigungen berücksichtigt
werden.
