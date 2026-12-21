# Proposal

## Why

Fehlende E-Mail-Adressen fallen heute erst nach "Freigeben und versenden" auf. Die Rechnung landet dann still im Sammel-PDF. Teilweise ist das schon abgedeckt:

- Freigabe: Ohne Adresse geht die Rechnung auf `PRINT` statt in die Mail-Outbox (`InvoiceService.issue`).
- Haushalt: Es gibt genau einen Rechnungsempfänger (`household.recipient_member_id`). Ohne manuelle Wahl gilt der älteste Erwachsene mit E-Mail (`HouseholdService.defaultRecipient`). Bei mehreren E-Mails im Haushalt muss also nicht jedes Mal einer ausgewählt werden.

Was fehlt, ist eine Prüfung **vor** dem Lauf. Der Kassier sieht nicht, welche Mitglieder oder Haushalte keine E-Mail haben und welche Rechnungen dadurch gedruckt werden müssten. Er sieht auch nicht, wenn ein manuell gewählter Haushaltsempfänger keine E-Mail hat, ein anderer Erwachsener im Haushalt aber schon.

## What Changes

- **Beitragsvorschau und Rechnungslauf**: Zusätzlich zur Liste "zu prüfen" kommt die Liste "Ohne E-Mail". Sie enthält jeden Rechnungsempfänger mit Versandart E-Mail, für den sich keine Adresse ermitteln lässt, und den Hinweis "geht per Post". Die Auflösung ist dieselbe wie bei den Entwürfen (Haushalt → Empfänger, Kind → Erziehungsberechtigter, sonst das Mitglied). Die Berechnung ändert sich dadurch nicht.
- **Lauf-Detail (Entwürfe)**: Vor "Freigeben und versenden" zeigt der Lauf, wie viele Entwürfe per E-Mail und wie viele per Post gehen. Er listet die Entwürfe, die mangels Adresse in den Druck gehen.
- **Haushalte**: Ein Hinweis erscheint, wenn der gewählte Empfänger keine E-Mail hat, ein anderes erwachsenes Haushaltsmitglied aber schon. Daneben gibt es eine Schnellaktion "Empfänger wechseln". Haushalte ganz ohne E-Mail werden markiert.
- **Mitgliederliste**: Neuer Filter "Ohne E-Mail". Er findet aktive Mitglieder ohne eigene E-Mail. Bei Kindern zählt auch die E-Mail des Erziehungsberechtigten. Damit lassen sich die Adressen vor dem Lauf gezielt nachtragen.
- Am Versand ändert sich nichts. Ohne Adresse wird die Rechnung weiterhin automatisch gedruckt, und der Versand wird nicht blockiert.

## Capabilities

### New Capabilities
<!-- keine -->

### Modified Capabilities
- `membership-fees`: Die Beitragsvorschau meldet Rechnungsempfänger ohne E-Mail-Adresse.
- `membership-billing`: Der Lauf zeigt vor der Freigabe die Aufteilung E-Mail/Post und listet die Entwürfe ohne Adresse.
- `member-management`: Mitglieder lassen sich nach fehlender E-Mail filtern. Die Haushaltsübersicht warnt bei einem Empfänger ohne E-Mail.

(Die Basis-Specs dieser drei Capabilities liegen noch in der offenen Änderung `add-club-core-attendance-billing`. Die Deltas hier ergänzen sie nur mit ADDED Requirements.)

## Impact

- Backend: `billing/FeeService` (Vorschau-Ausgabe), `billing/InvoiceService` (Empfänger-Auflösung wiederverwenden, Laufzusammenfassung), `member/MemberSearch` (Filter), `member/HouseholdService` (Hinweis im Haushalts-DTO).
- API: Neue Felder in den Antworten `Preview`, `RunCreated`, `Run` und `Household` sowie ein neuer Filterparameter `missingEmail` in der Mitgliedersuche. Alles ist additiv, es gibt keine Breaking Changes.
- Frontend (`app-expo`): `features/billing/FeePreview.tsx`, `RunsScreens.tsx`, `RunDetail.tsx`, `features/members/HouseholdsScreen.tsx`, `MemberListScreen.tsx` und i18n `de`.
- Keine DB-Migration.
