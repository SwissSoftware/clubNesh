# Proposal

## Why

Für Vereinsanlässe (Auftritte, Turniere, Feste) braucht der Verein Helferinnen und Helfer: Bar, Kasse, Aufbau, Abbau. Heute läuft die Einteilung über Chats, Doodle oder Listen auf Papier. Niemand sieht auf einen Blick, welche Schicht noch Leute braucht, und Kontaktdaten müssen nachträglich zusammengesucht werden. ClubNesh soll das übernehmen: Der Vereinsadmin stellt einen Anlass mit Schichten online, und die Mitglieder tragen sich über einen Link selbst ein.

Die Funktion kommt als Modul in ClubNesh und wird keine eigene Applikation "EventNesh". Mandantentrennung, Mail-Versand mit Kontingent, Vereinslogo, Rollen und Betrieb bestehen schon und werden wiederverwendet. Die Helfer sind fast immer Mitglieder oder Eltern, die ClubNesh schon kennt. Wenn Events später einzeln verkauft werden sollen, wird daraus ein freischaltbares Modul, aber keine zweite Codebasis (siehe design.md, Entscheidung 1).

## What Changes

- Neuer Bereich "Events" in der App, nur für den Vereinsadmin. Er legt Anlässe an mit Titel, Beschreibung, Ort, Beginn und Ende sowie einem optionalen Anmeldeschluss. Ein Anlass ist zuerst ein Entwurf, wird dann veröffentlicht und kann geschlossen oder abgesagt werden.
- Pro Anlass gibt es Schichten bzw. Einsätze mit Aufgabe (z. B. "Bar"), Beginn und Ende, benötigter Anzahl Personen und optionaler Beschreibung.
- Jeder veröffentlichte Anlass hat einen öffentlichen, nicht erratbaren Link unter `app.clubnesh.ch`. Diese Webseite braucht keine Anmeldung. Sie zeigt Vereinslogo, Vereinsname, Anlass und Schichten mit den freien Plätzen. Wer sich einträgt, gibt Vorname, Nachname, E-Mail und Telefon an, optional eine Bemerkung, und stimmt dem Datenschutzhinweis zu. Mehrere Schichten können in einem Schritt gewählt werden.
- Volle Schichten nehmen keine Einträge mehr an. Das gilt auch, wenn sich zwei Personen gleichzeitig eintragen.
- Nach dem Eintrag kommt eine Bestätigung per E-Mail mit den Einsätzen und einem persönlichen Link. Über diesen Link kann man sich bis zum Anmeldeschluss selbst wieder austragen.
- Der Vereinsadmin sieht pro Anlass die Besetzung jeder Schicht (z. B. 3/4) und die eingetragenen Personen mit ihren Kontaktdaten. Stimmt die E-Mail mit einem Mitglied überein, wird die Person als Mitglied markiert. Er kann Personen von Hand eintragen oder austragen und die Liste als CSV exportieren.
- Wird ein Anlass abgesagt oder eine besetzte Schicht gelöscht, erhalten die betroffenen Helfer eine E-Mail.
- Datenschutz: 90 Tage nach dem Ende des Anlasses werden die Kontaktdaten der Helfer automatisch gelöscht. Übrig bleiben nur die Zahlen zur Besetzung. Anlässe und Helfereinträge gehören zum Datenexport des Vereins und werden mit dem Verein gelöscht.

**Nicht Teil dieses Changes** (spätere Changes): Ticketverkauf und Teilnehmeranmeldungen mit Bezahlung (eigenes Modul), öffentliche Übersicht aller Anlässe eines Vereins bzw. Vereinswebseite, Erinnerungs-Mails vor dem Einsatz, Benachrichtigung des Admins bei jedem neuen Eintrag, Kalender-Export (iCal), Login oder Self-Service-Portal für Helfer, Rollen ausser Vereinsadmin für die Eventverwaltung, eigenständige Vermarktung als "EventNesh".

## Capabilities

### New Capabilities
- `event-staffing`: Anlässe mit Schichten planen, über einen öffentlichen Link veröffentlichen, Selbsteintrag und Selbstaustrag der Helfer, Besetzungsübersicht und Export für den Vereinsadmin, Mails bei Bestätigung und Absage, Aufbewahrung und Löschung der Helferdaten.

### Modified Capabilities
- keine. `openspec/specs/` ist noch leer. Die betroffenen Capabilities `access-control`, `club-tenancy` und `mail-delivery` liegen noch in den nicht archivierten Changes `add-club-core-attendance-billing` und `mail-quota-aware-queue`. Dieser Change ändert ihre Anforderungen nicht. Er nutzt die Rolle Vereinsadmin, die Mandantentrennung, den Datenexport und die Mail-Outbox so, wie sie dort beschrieben sind.

## Impact

- Backend: neues Package `ch.clubnesh.event` (Verwaltungs-API unter `/api/events`, öffentliche API unter `/api/public/events/{token}` ohne Login), neue Flyway-Migration für `event`, `event_shift`, `event_signup` sowie eine Plattform-Tabelle, die den öffentlichen Token einem Verein zuordnet. Dazu kommen neue Mail-Arten in der Outbox, ein Export-Beitrag zum Datenexport, ein geplanter Job für die Löschung und Freigaben in `SecurityConfig`.
- App (`app-expo/`): neuer Tab "Events" für ADMIN unter `src/app/(app)/events/`, öffentliche Seiten ohne Login unter `src/app/e/[token].tsx` (Anlass und Eintrag) und `src/app/e/signup/[token].tsx` (eigene Einträge ansehen und austragen), Texte in `de.json` und `en.json`.
- Betrieb: keine neue Infrastruktur. Caddy liefert die neuen Routen der Web-App schon aus. Die zusätzlichen E-Mails zählen zum bestehenden Mail-Kontingent.
- Abhängigkeiten: keine neuen.
