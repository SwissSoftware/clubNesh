# Proposal

## Why

Neue Mitglieder lassen sich heute nur im Bereich "Mitglieder" und nur vom Vereinsadmin erfassen; danach muss er sie in einem zweiten Schritt der Gruppe zuweisen. Trainer, bei denen sich neue Kinder zuerst melden, können in der App niemanden aufnehmen und sehen nur den Hinweis "Neue Mitglieder nimmt der Admin in die Gruppe auf."

## What Changes

- Die Gruppenansicht erhält die Aktion "Neues Mitglied erfassen" für den Vereinsadmin und die Trainer der Gruppe. Das Mitglied wird in einem Schritt angelegt und der Gruppe zugewiesen.
- Ein kurzes Formular fragt die Angaben ab, die bei der Aufnahme bekannt sind: Name, Geburtsdatum, Geschlecht, Adresse, Kontakt, Erziehungsberechtigte, Zusatzfelder, Bemerkungen, Funktion und "In der Gruppe ab".
- Trainer dürfen die Adresse bei der Aufnahme eingeben, weil sie für Rechnungen und Haushalte gebraucht wird. Danach sehen sie sie wie bisher nicht.
- Gibt es bereits ein Mitglied mit gleichem Namen, warnt das System, bevor ein Duplikat entsteht. Ist es eindeutig dieselbe Person, lässt sich das bestehende Mitglied direkt in die Gruppe aufnehmen.
- Jede Erfassung über eine Gruppe steht im Protokoll, damit der Vereinsadmin sieht, wer wen aufgenommen hat.
- Der Hinweis "Neue Mitglieder nimmt der Admin in die Gruppe auf." entfällt.

**Nicht Teil dieses Changes:** Mitgliedersuche für Trainer, Bearbeiten der Stammdaten durch Trainer nach dem Speichern, Freigabe neuer Mitglieder durch den Admin, Benachrichtigung des Admins per E-Mail, Selbstanmeldung durch Eltern. "Mitglied hinzufügen" (bestehendes Mitglied suchen) bleibt dem Admin vorbehalten.

## Capabilities

### New Capabilities
- `training-groups`: Neue Mitglieder direkt in einer Gruppe erfassen. Die Capability wird im laufenden Change `add-club-core-attendance-billing` eingeführt und liegt noch nicht unter `openspec/specs/`; dieser Change ergänzt sie nur um neue Anforderungen.

### Modified Capabilities
- keine

## Impact

- **Backend:** neuer Endpunkt `POST /api/groups/{id}/new-member` (`GroupController`, `GroupService`), Duplikatsuche im Paket `member`, neue Protokollaktion in `Audit`, Texte in `i18n/messages.properties`. Keine Datenbankmigration.
- **App (`app-expo/`):** neuer Screen `groups/[id]/new-member`, Gruppenansicht, `GuardiansEditor` ohne Mitgliedersuche verwendbar, API-Typen, Texte `de` und `en`.
- **Berechtigungen:** `POST /api/members` bleibt dem Vereinsadmin vorbehalten. Trainer können nur über eine ihrer Gruppen Mitglieder anlegen.
- **Beiträge:** Neue Mitglieder sind sofort aktiv und werden bei Rechnungsläufen wie alle anderen berücksichtigt.
