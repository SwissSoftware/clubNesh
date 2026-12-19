# Design

## Context

Das Warum steht in proposal.md, die Anforderungen stehen in `specs/event-staffing/spec.md`. Für den Entwurf zählt vom heutigen Stand Folgendes:

- Alle Vereine laufen auf einer Instanz. Vereinsdaten liegen in Tabellen mit `club_id` und erzwungener Row-Level Security auf `app_club_id()`. `TenantTransactionManager` setzt `app.club_id` pro Transaktion, `TenantContext.callAs(clubId, …)` wählt den Verein. Die Rolle `clubnesh_platform` sieht nur Plattformtabellen (`PlatformDb`). Regeln und Vorlage stehen in `docs/migrations.md`, `RlsCoverageTest` prüft sie.
- Ohne Login sind heute nur Login, Passwort-Reset, Token-Links (`/api/auth/tokens/**`) und Export-Downloads erreichbar (`SecurityConfig`). Der Token-Link löst zuerst auf Plattformebene den Benutzer auf.
- Die Mail-Outbox (`OutgoingMail` mit `kind`, `replyTo`, Priorität 0/1, Kontingent) und der Datenexport über `ExportContributor` bestehen schon.
- Nächtliche Jobs laufen über alle Vereine: Sie lesen die Vereins-IDs über `PlatformDb` und arbeiten pro Verein mit `TenantContext.callAs` (Vorlage `TrainingPlanJob`).
- Die App (Expo Router) hat Seiten ohne Login auf oberster Ebene (`login`, `token/[token]`) und Tabs nach Rolle in `src/app/(app)/_layout.tsx`.

## Goals / Non-Goals

**Goals:**
- Das Modul baut nur auf bestehenden Bausteinen auf: Mandantentrennung, Rollen, Outbox, Export und Audit. Es gibt keine neue Infrastruktur und keine neue Abhängigkeit.
- Die öffentliche Seite gibt nie Daten anderer Helfer oder fremder Vereine preis, auch nicht bei manipulierten Anfragen.
- Volle Schichten bleiben auch bei gleichzeitigen Einträgen korrekt besetzt.

**Non-Goals:**
- Keine Konten oder Logins für Helfer. Der persönliche Link ist der einzige Zugang.
- Keine Double-Opt-in-Bestätigung der E-Mail vor dem Eintrag (siehe Risiken).
- Kein eigenes Layout der öffentlichen Seite pro Verein. Es gelten das ClubNesh-Design, das Vereinslogo und der Vereinsname.

## Decisions

### 1. Modul in ClubNesh statt eigener App "EventNesh"
Das neue Package `ch.clubnesh.event` liegt im bestehenden Backend und der neue Tab "Events" in der bestehenden App.
- *Warum:* Eine eigene App müsste Login, Mandantentrennung, Mail-Versand mit Kontingent, Vereinsstammdaten und Logo, Betrieb mit Backup und CI noch einmal bauen und betreiben. Die Helfer sind meist Mitglieder bzw. Eltern, und der Abgleich mit den Mitgliedern ist nur innerhalb von ClubNesh möglich. Der Ersatz der Clubdesk-Webseite und ein Ticketverkauf (später) brauchen dieselben öffentlichen Bausteine.
- *Alternativen:* Eigenes Repo EventNesh nach dem Muster von PayNesh: doppelter Betriebsaufwand und kein Mitgliederbezug. Eigenes Deployment aus demselben Repo: bringt bei der aktuellen Last nichts. Falls Events später einzeln verkauft werden, kommt ein Feature-Schalter pro Verein dazu, keine Abspaltung.

### 2. Datenmodell
Neue Migration `V17__events.sql` nach der Vorlage in `docs/migrations.md`:
- `event` (id, club_id, title, description, location, starts_at, ends_at, signup_deadline nullable, status `DRAFT|PUBLISHED|CLOSED|CANCELLED`, public_token, purged_at nullable, created_at). `CHECK (ends_at > starts_at)`.
- `event_shift` (id, club_id, event_id, task, description, starts_at, ends_at, needed `>= 1`, position für die Sortierung). Fremdschlüssel `(club_id, event_id)` mit `ON DELETE CASCADE`.
- `event_signup` (id, club_id, shift_id, person_id, first_name, last_name, email, phone, comment, source `PUBLIC|ADMIN`, created_at). Personenfelder können nach dem Löschlauf leer sein. Unique-Index `(shift_id, lower(email))`, wenn `email IS NOT NULL`.
- `person_id` fasst alle Einträge einer Person aus einem Absenden zusammen. Ein Eintrag über mehrere Schichten erzeugt also eine `event_signup_person` (id, club_id, event_id, access_token, created_at) und je Schicht eine Zeile in `event_signup`. Über den persönlichen Link sind alle Einträge dieser Person erreichbar.
- Die Besetzung wird gezählt (`count(*)` pro Schicht) und nicht als Zähler gespeichert. Nach dem Löschlauf bleiben die Zeilen ohne Personendaten bestehen, deshalb stimmt die Zahl weiterhin.
- Zeiten sind `timestamptz`. Angezeigt werden sie in `Europe/Zurich` (wie `TimeConfig`).
- *Alternative:* Gespeicherter Zähler `taken` pro Schicht. Spart einen Count, kann aber auseinanderlaufen. Bei Anlässen mit wenigen Dutzend Einträgen lohnt sich das nicht.

### 3. Öffentliche Links und Auflösung des Vereins ohne Login
- `public_token` (Anlass) und `access_token` (Person) sind 128 Bit Zufall, Base64url mit 22 Zeichen. Der Anlass-Token ist ein Teilen-Link, den der Admin wiederholt kopiert. Er wird deshalb im Klartext gespeichert. Der persönliche Token wird als SHA-256-Hash gespeichert und steht nur in der E-Mail, wie die Einladungslinks.
- Plattformtabelle `public_event_link (token_hash PRIMARY KEY, kind EVENT|PERSON, club_id, target_id)`. Sie hat eine Policy nur für `clubnesh_platform`, mit `ON DELETE CASCADE` über `club`. Der Event-Service pflegt sie in derselben Transaktion wie den Anlass. Weil die Rolle `clubnesh_app` für diese Tabelle nur INSERT und DELETE braucht, kommen die Schreibzugriffe über eine `SECURITY DEFINER`-Funktion `set_public_event_link(...)`, die prüft, dass `club_id = app_club_id()` ist.
- Ablauf einer öffentlichen Anfrage: Hash des Tokens bilden → über `PlatformDb` `club_id` und `target_id` lesen → `TenantContext.callAs(clubId, …)` → normale Abfrage unter RLS. Unbekannte Tokens und Entwürfe ergeben 404, beide mit derselben Antwort.
- Routen: Backend `GET /api/public/events/{token}`, `GET /api/public/events/{token}/logo`, `POST /api/public/events/{token}/signups`, `GET|DELETE /api/public/signups/{token}[/shifts/{shiftId}]`. Freigabe in `SecurityConfig` per `permitAll` nur für `/api/public/**`. App: `/e/[token]` und `/e/signup/[token]`, ausserhalb der Gruppe `(app)`, ohne Session.
- *Alternativen:* Ein Slug pro Verein und Anlass (z. B. `/tanzverein/sommerfest`) ist lesbar, aber erratbar, und Entwürfe wären über Raten auffindbar. Eine `SECURITY DEFINER`-Funktion für das ganze Lesen der öffentlichen Seite würde die RLS-Logik doppelt führen.

### 4. Besetzung bei gleichzeitigen Einträgen
Ein Eintrag läuft in einer Transaktion. Die gewählten Schichten werden nach ID sortiert mit `SELECT … FROM event_shift WHERE id = ANY(?) ORDER BY id FOR UPDATE` gesperrt (die feste Reihenfolge verhindert Deadlocks). Danach zählt der Service die Einträge und prüft Status und Frist. Ist eine Schicht voll, wird die ganze Transaktion zurückgerollt (409 mit den vollen Schichten), damit nicht nur ein Teil gespeichert wird. Der Unique-Index fängt doppelte E-Mails ab, der Service übersetzt das in 409. Ein Test mit parallelen Threads gegen Testcontainers prüft das Verhalten.

### 5. Schutz der öffentlichen Formulare
- Verstecktes Honeypot-Feld: Ist es ausgefüllt, antwortet das Backend mit 202 und speichert nichts.
- Begrenzung pro Client-IP (aus `X-Forwarded-For` von Caddy) im Speicher: höchstens 10 Einträge pro 10 Minuten. Eine einzige Instanz reicht dafür, ein verteilter Speicher ist nicht nötig. Umgesetzt als einfacher Sliding Window in einem `ConcurrentHashMap`, ohne neue Bibliothek.
- Pro Absenden höchstens 10 Schichten, Längen der Felder begrenzt, E-Mail wie bei den Mitgliedern validiert.
- *Alternative:* CAPTCHA (z. B. Friendly Captcha). Das wäre eine externe Abhängigkeit mit Datenschutzfragen. Kommt dazu, falls Missbrauch auftritt.

### 6. E-Mails
Neue `kind`-Werte in der Outbox: `EVENT_SIGNUP_CONFIRMATION`, `EVENT_SIGNUP_REMOVED` (Schicht gelöscht oder Admin entfernt), `EVENT_CANCELLED`, alle mit Priorität 1. `replyTo` ist die Kontaktadresse des Vereins, `refId` die `event_signup_person`. Pro Person geht eine einzige Mail, auch bei mehreren Schichten, damit das Kontingent geschont wird. Bei der Absage eines Anlasses erhält jede Person genau eine Mail. Die Texte kommen in die bestehenden Mail-Vorlagen bzw. Textdateien des Backends, Deutsch als Vorlage.

### 7. Abgleich mit Mitgliedern
Beim Lesen der Übersicht verbindet ein `LEFT JOIN` über `lower(email)` die Einträge mit `member` (bzw. der Mail eines Erziehungsberechtigten). So wird der Treffer nicht gespeichert, und eine spätere Änderung der Mitglieder-E-Mail wird sofort sichtbar. Bei mehreren Treffern wird der erste nach Name angezeigt. Die öffentliche Seite macht keinen Abgleich.

### 8. Löschlauf und Lebenszyklus der Daten
`EventRetentionJob` läuft täglich um 03:00 Uhr (Europe/Zurich) nach dem Muster von `TrainingPlanJob`. Pro Verein setzt er bei Anlässen mit `ends_at < now() - 90 Tage` und `purged_at IS NULL` die Personenfelder in `event_signup` auf NULL, löscht `event_signup_person` mitsamt den Link-Einträgen und setzt `purged_at`. Die Frist von 90 Tagen ist eine Konstante, die in der Konfiguration überschrieben werden kann (`CLUBNESH_EVENT_RETENTION_DAYS`). Ein Anlass wird über `ON DELETE CASCADE` gelöscht. `EventExportContributor` schreibt `events.csv`, `event_shifts.csv` und `event_signups.csv` in den Datenexport.

### 9. App
- Neuer Tab `events` in `TABS` mit `roles: ['ADMIN']` und den Screens `events/index` (Liste mit Status und Gesamtbesetzung), `events/[id]` (Anlass bearbeiten, Schichten, Besetzung, Einträge, Link kopieren bzw. neu erzeugen, CSV-Export) und `events/new`.
- Öffentliche Seiten `src/app/e/[token].tsx` und `src/app/e/signup/[token].tsx`, zuerst für das Web optimiert (Handy-Breite), mit Produkt- und Vereinslogo nach den Mustern aus `add-club-logo-web`. Die Datenhaltung läuft über die bestehenden API-Hooks unter `src/features/events/`.
- Die nativen Apps zeigen den Tab ebenfalls (React Native), getestet wird zuerst im Web.

## Risks / Trade-offs

- [Fremde E-Mail-Adresse wird eingetragen und erhält Mails] → Pro Eintrag geht genau eine Bestätigung, und sie enthält einen Austragen-Link. Ratenbegrenzung und Honeypot schützen vor Massen-Einträgen. Double-Opt-in kommt später dazu, falls Missbrauch auftritt.
- [Öffentlicher Link wird über den Kreis der Mitglieder hinaus geteilt] → Gewollt einfach. Der Admin kann den Link neu erzeugen (der alte wird ungültig) oder den Anlass schliessen.
- [Ratenbegrenzung im Speicher geht beim Neustart verloren] → Das ist bei einer Instanz akzeptabel und hat kein Sicherheitsgewicht, weil keine Daten preisgegeben werden.
- [Die IP hinter Caddy ist falsch, und alle teilen sich ein Limit] → `server.forward-headers-strategy` ist so gesetzt, dass nur der Proxy vertraut wird. Ein Test prüft, dass die IP aus dem Header gelesen wird.
- [Mail-Kontingent bei grossen Absagen] → Eine Mail pro Person, Priorität 1. Die bestehende Kontingentlogik verteilt den Versand auf mehrere Tage, wenn nötig.
- [Zeitzonen, Schichten über Mitternacht] → `timestamptz` mit Beginn und Ende als Datum und Uhrzeit, nicht nur als Uhrzeit. Die Oberfläche schlägt das Datum des Anlasses vor.

## Migration Plan

1. Migration `V17__events.sql` (nur neue Tabellen und Funktionen, rückwärtskompatibel) und Backend deployen. Ohne Anlässe ändert sich für bestehende Vereine nichts.
2. Neue App-Version mit dem Tab "Events" ausliefern.
3. Mit dem eigenen Verein einen ersten Anlass als Pilot anlegen und den Link an die Mitglieder schicken.
4. Rollback: Den Tab in der App ausblenden, und in `SecurityConfig` die Freigabe für `/api/public/**` entfernen. Die Tabellen bleiben stehen, bis ein späterer Change sie wieder entfernt.

## Open Questions

- Genauer Wortlaut des Datenschutzhinweises auf der öffentlichen Seite (Zweck, Frist von 90 Tagen, Kontakt des Vereins). Er wird vor dem Pilot mit dem Vorstand abgestimmt und betrifft nur die Texte.
