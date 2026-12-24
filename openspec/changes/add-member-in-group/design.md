# Design

## Context

- `POST /api/members` ist nur für ADMIN offen. `POST /api/groups/{id}/members` erlaubt Trainern bereits, ein bestehendes Mitglied aufzunehmen, verlangt aber dessen ID. Trainer können Mitglieder nicht suchen, darum zeigt die App den Button "Mitglied hinzufügen" nur dem Admin.
- `GroupAccess.requireTrainerOf` prüft den Zugriff auf eine Gruppe. `GroupService` nutzt `MemberService` schon heute. `MemberForTrainer` ist die Sicht des Trainers ohne Adresse.
- Leiter ohne Benutzerkonto können sich nicht anmelden. Mit "Als Trainer einladen" werden sie Trainer ihrer Gruppen; "Leiter bzw. Trainer" heisst technisch also: Rolle TRAINER und der Gruppe zugeordnet.
- `training-groups` und `access-control` liegen noch im Change `add-club-core-attendance-billing`. Darum enthält dieser Change nur ADDED-Anforderungen mit neuen Namen; beide Changes lassen sich in beliebiger Reihenfolge archivieren.

## Goals / Non-Goals

**Goals:**
- Eine Anfrage, eine Transaktion: kein Mitglied ohne Gruppe bei einem Fehler.
- Trainer erhalten über den neuen Weg keine Daten, die ihnen heute verborgen sind.

**Non-Goals:**
- Kein allgemeines Schreibrecht für Trainer auf Mitglieder.
- Kein Umbau von `MemberForm`.

## Decisions

1. **Eigener Endpunkt `POST /api/groups/{id}/new-member`** (`hasAnyRole('ADMIN', 'TRAINER')`), Antwort 201 mit `MemberForTrainer`. `GroupService.createMember` ruft `access.requireTrainerOf`, `requireActiveGroup`, die Duplikatprüfung, `members.create` und das bestehende `addMember` in derselben Transaktion auf.
   *Alternative:* `POST /api/members` für Trainer öffnen und danach zuweisen. Verworfen: zwei Anfragen, mögliche Mitglieder ohne Gruppe, und der Endpunkt gibt `MemberData` samt Adresse zurück.
2. **Eigenes Eingabe-Record `NewGroupMember`** statt `MemberData`: `firstName`, `lastName`, `birthDate`, `gender`, `street`, `addressExtra`, `postalCode`, `city`, `phoneMobile`, `phonePrivate`, `email`, `guardians` (`relation`, `name`, `email`, `phone`), `customFields`, `remarks`, `functionId`, `validFrom`, `allowDuplicate`. Bankdaten, Status und `linkedMemberId` gibt es darin nicht. Letzteres ist wichtig: Ein verknüpfter Erziehungsberechtigter würde dem Trainer E-Mail und Telefon eines beliebigen Mitglieds zeigen. Die übrige Validierung bleibt in `MemberService.validate`; zusätzlich ist der Vorname Pflicht. `entryDate` = `validFrom`, `status` = `ACTIVE`, `shipping` = Vorgabe.
3. **Gleiches Formular für Admin und Trainer.** Der Admin ergänzt weitere Angaben bei Bedarf in der Mitgliederansicht. *Alternative:* dem Admin das volle `MemberForm` zeigen. Verworfen: zwei Varianten desselben Ablaufs ohne Mehrwert bei der Aufnahme.
4. **Duplikatprüfung auf dem Server**, in `MemberService.findSamePerson(firstName, lastName, birthDate)`: Namen getrimmt und in Kleinschreibung verglichen, Geburtsdatum gleich oder auf einer Seite leer, ohne anonymisierte Mitglieder. Bei mehreren Treffern gewinnt der mit gleichem Geburtsdatum, dann die kleinste Nummer. Der CSV-Import behält seine eigene, strengere Prüfung über die ganze Datei.
   Ohne `allowDuplicate` antwortet der Server mit 409 und der Eigenschaft `duplicate`:

   | `state` | Bedingung | Weitere Felder |
   |---|---|---|
   | `ASSIGNABLE` | Aufnahme möglich | `memberId`, `displayName`, `number` |
   | `IN_GROUP` | gehört der Gruppe am gewählten Datum oder später schon an | `displayName`, `number` |
   | `LEFT` | ausgetreten | `displayName`, `number` |
   | `NAME_ONLY` | Trainer, Geburtsdatum nicht auf beiden Seiten gleich | keine |

   Für Trainer wird `NAME_ONLY` zuerst geprüft, damit auch Status und Gruppenzugehörigkeit verborgen bleiben. Der Admin erhält immer einen der drei anderen Zustände.
5. **Bestehendes Mitglied aufnehmen** nutzt das vorhandene `POST /api/groups/{id}/members` mit `memberId`, Funktion und Datum aus dem Formular. Die übrigen Eingaben werden verworfen; ein Trainer darf bestehende Stammdaten nicht überschreiben.
6. **Protokoll:** `Audit.MEMBER_CREATED_IN_GROUP`, Ziel "Mitglied <Nummer>", Details mit dem Gruppennamen, wie bei `MEMBER_DELETED` ohne Personennamen.
7. **App:** neuer Screen `groups/[id]/new-member.tsx` mit `features/groups/NewMemberForm.tsx`, das `CustomFieldInputs` und `GuardiansEditor` wiederverwendet. `GuardiansEditor` erhält die Eigenschaft `simple`, die `MemberPicker` und Adressfelder ausblendet; `MemberPicker` ruft `GET /api/members` auf und ergäbe für Trainer 403. In der Gruppenansicht steht "Neues Mitglied erfassen" für alle, die sie öffnen dürfen, neben "Mitglied hinzufügen" (nur Admin). Nach dem Speichern geht es zurück zur Gruppe, die beim Fokus neu lädt.

## Risks / Trade-offs

- [Ein Trainer kann durch Probieren von Name und Geburtsdatum herausfinden, ob jemand Mitglied ist, und die Person aufnehmen] → Er muss beide Angaben schon kennen, und das Aufnehmen bestehender Mitglieder ist ihm laut Spec erlaubt. Bei blosser Namensgleichheit gibt der Server nichts weiter preis.
- [Trainer legen unvollständige Mitglieder an, z. B. ohne Adresse oder Geburtsdatum, was Beitragsberechnung und Rechnungen erschwert] → Hinweis im Formular, wofür die Angaben gebraucht werden; keine Pflicht, damit die Aufnahme im Training nicht scheitert. Der Admin ergänzt sie später.
- [Tippfehler kann der Trainer nach dem Speichern nicht korrigieren] → Bewusst ausgeklammert; der Hinweis im Formular nennt den Admin.
- [Neue Adresse löst die Haushaltserkennung aus] → Gewünscht und identisch zur Erfassung durch den Admin. Die Antwort an den Trainer enthält keine Haushaltsdaten.
