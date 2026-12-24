# Tasks

## 1. Backend: Mitglied in der Gruppe anlegen

- [x] 1.1 `NewGroupMember` und `GroupService.createMember` nach design.md, Entscheidungen 1 und 2, sowie `POST /api/groups/{id}/new-member` in `GroupController`; fehlende Texte (z. B. Vorname fehlt) in `i18n/messages.properties`. Prüfen: Neue Testklasse `group/NewGroupMemberTest` deckt "Trainer erfasst neues Kind" (inkl. Nummer, Status, Eintritt), "Vereinsadmin erfasst mit Funktion", "Ungültige Angaben" (keine Zeile in `member` und `group_membership`), "Name fehlt" und "Kind mit Mutter als Kontakt" ab.
- [x] 1.2 Zugriff und Datenschutz absichern. Prüfen: Tests für "Fremde Gruppe", "Kassier", "Archivierte Gruppe" (409), "Verknüpfung über die Schnittstelle" und "Trainer gibt Adresse ein" (Adresse in `GET /api/members/{id}` des Admins, nicht in Antwort und Gruppenansicht des Trainers); `POST /api/members` als Trainer ergibt weiterhin 403.
- [x] 1.3 Protokollaktion `MEMBER_CREATED_IN_GROUP` in `Audit` schreiben und in der App anzeigen (`features/audit/api.ts`, `audit.json` in `de` und `en`). Prüfen: Backend-Test für "Admin prüft Neuerfassungen", der auch zeigt, dass der Eintrag keinen Namen des Mitglieds enthält; der bestehende Audit-Test der App ist grün.

## 2. Backend: Duplikate

- [x] 2.1 `MemberService.findSamePerson` und die 409-Antwort mit `duplicate` nach design.md, Entscheidung 4, samt `allowDuplicate`. Prüfen: Tests für alle Szenarien der Anforderungen "Warnung vor doppelter Erfassung" und "Bestehendes Mitglied statt Duplikat aufnehmen", je mit Prüfung, dass vor der Bestätigung nichts gespeichert ist; für `NAME_ONLY` enthält die Antwort weder Nummer noch ID noch Geburtsdatum, und der Admin erhält im selben Fall `ASSIGNABLE`.

## 3. App: Erfassung in der Gruppenansicht

- [x] 3.1 `GuardiansEditor` um `simple` erweitern (ohne `MemberPicker` und Adressfelder). Prüfen: Jest-Test zeigt, dass mit `simple` keine Mitgliedersuche erscheint; `memberForm.test.tsx` bleibt unverändert grün.
- [x] 3.2 `groupsApi.createMember` mit Typen, `features/groups/NewMemberForm.tsx`, Route `groups/[id]/new-member.tsx`, Titel in `groups/_layout.tsx` und Texte `groups.newMember.*` in `de` und `en`, inkl. Hinweis zu Adresse, Geburtsdatum und Korrekturen durch den Admin. Prüfen: Neuer Jest-Test `__tests__/groups/newMember.test.tsx` für Speichern als Trainer (Anfrage enthält Funktion und Datum, danach zurück zur Gruppe), fehlenden Nachnamen und Feldfehler des Servers.
- [x] 3.3 Duplikatwarnung im Formular mit "Bestehendes Mitglied aufnehmen" (nur bei `ASSIGNABLE`), "Trotzdem neu erfassen" und "Abbrechen". Prüfen: Jest-Tests für alle vier Zustände, für die Aufnahme über `POST /api/groups/{id}/members` und für das erneute Senden mit `allowDuplicate`.
- [x] 3.4 Button "Neues Mitglied erfassen" in `groups/[id]/index.tsx` für Admin und Trainer, nicht bei archivierten Gruppen; `addMemberAdminOnly` samt Texten entfernen. Prüfen: Jest-Test der Gruppenansicht als Trainer (nur "Neues Mitglied erfassen"), als Admin (beide Buttons) und mit archivierter Gruppe (keiner).

## 4. Integration

- [x] 4.1 Gesamtlauf. Prüfen: `./mvnw verify` in `backend/` (mit JDK 25) sowie `npm run lint`, `npm run typecheck`, `npm test` und `npm run build:web` in `app-expo/` sind grün; `openspec validate add-member-in-group --strict` ist "valid".
- [x] 4.2 Im Browser mit synthetischen Daten als Trainer ein Kind erfassen, dasselbe Kind in einer zweiten Gruppe nochmals erfassen und das bestehende Mitglied aufnehmen. Prüfen: Das Kind steht in beiden Gruppen und in der Anwesenheitsliste, existiert in der Mitgliederliste des Admins genau einmal mit Adresse, und das Protokoll enthält genau eine Neuerfassung.

## Workflow follow-up

- Nach der Abnahme archivieren (`openspec archive add-member-in-group`).
