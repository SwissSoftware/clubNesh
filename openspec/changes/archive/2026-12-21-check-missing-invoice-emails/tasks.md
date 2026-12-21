# Tasks

## 1. Empfänger-Auflösung auslagern (Backend)

- [x] 1.1 `memberRecipient`, `childRecipient`, `householdRecipient` und `MemberAddress` 1:1 aus `InvoiceService` in die neue Komponente `billing/InvoiceRecipients` verschieben. `InvoiceService` nutzt sie danach. Verifikation: `./mvnw test -Dtest='InvoiceTest,InvoiceMailQuotaTest'` bleibt unverändert grün.
- [x] 1.2 In `InvoiceRecipients` die Methode `forAssignment(FeeAssignment)` ergänzen (PACKAGE → Haushalt, Kind → Erziehungsberechtigter, sonst Mitglied) und in `createRun` verwenden. Verifikation: `InvoiceTest` grün.

## 2. Beitragsvorschau "Ohne E-Mail" (Backend)

- [x] 2.1 Record `FeeService.MissingEmail(rule, householdId, recipient, members)` und das Feld `Preview.missingEmail` hinzufügen. Gefüllt wird es für Zuweisungen, deren aufgelöster Empfänger `shipping = EMAIL` und keine E-Mail hat. Verifikation: neue Tests in `FeeTest` für alle vier Szenarien der Spec `membership-fees` (Haushalt mit E-Mail beim Empfänger, Einzelmitglied ohne E-Mail, Kind mit Erziehungsberechtigtem, Versandart Post).

## 3. Lauf: Aufteilung E-Mail/Post (Backend)

- [x] 3.1 `RunSummary` um `draftPrint` erweitern (Entwürfe mit `shipping = 'POST'` oder ohne `recipient_email`, gleiche Bedingung wie die CASE-Bedingung in `issue`). `RunCreated` um `missingEmail` erweitern. Verifikation: Test in `InvoiceTest`, ein Lauf mit Empfängern mit und ohne Adresse liefert korrekte `draftEmails` und `draftPrint`.
- [x] 3.2 Rechnungsliste (`InvoiceService.list` und `GET /api/invoices`) um den Filter `missingEmail=true` erweitern (nur Entwürfe mit Versandart E-Mail ohne Adresse). Verifikation: Test in `InvoiceTest`, und nach dem Nachtragen einer Adresse im Entwurf fällt der Entwurf aus dem Filter (Szenario "Adresse im Entwurf nachtragen").

## 4. Mitglieder und Haushalte (Backend)

- [x] 4.1 `MemberSearch.Filter` um `missingEmail` erweitern (SQL gemäss design.md Entscheidung 4) und den Request-Parameter in `MemberController` anbinden. Verifikation: Tests in `MemberSearchTest` für "Aktive ohne E-Mail", "Kind mit Erziehungsberechtigtem" und "Nur E-Mail-Alternative erfasst".
- [x] 4.2 `HouseholdService.Household` um `recipientHasEmail` und `suggestedRecipientId` ergänzen (über `defaultRecipient`). Verifikation: Tests in `HouseholdTest` für die drei Szenarien von "Haushaltsempfänger ohne E-Mail melden".

## 5. Frontend (app-expo)

- [x] 5.1 Typen in `features/billing/api.ts` und `features/members/api.ts` um die neuen Felder und Parameter erweitern. Verifikation: `npx tsc --noEmit` ohne Fehler.
- [x] 5.2 Komponente `MissingEmailList` in `FeePreview.tsx` neben `ReviewList`. `RunsScreens.tsx` zeigt nach dem Erstellen eines Laufs "N Rechnungen ohne E-Mail-Adresse". Verifikation: Jest-Test unter `__tests__/billing` rendert die Liste und den Hinweis.
- [x] 5.3 `RunDetail.tsx`: Vor der Freigabe "X per E-Mail, Y per Post" anzeigen, darunter die Liste "Ohne E-Mail – wird gedruckt" mit Links zu den Entwürfen. Der Bestätigungsdialog nennt die Anzahl. Verifikation: Jest-Test unter `__tests__/billing`.
- [x] 5.4 `MemberListScreen.tsx`: Toggle-Filter "Ohne E-Mail". `HouseholdsScreen.tsx`: Badge "Empfänger ohne E-Mail" bzw. "Keine E-Mail im Haushalt", dazu die Aktion "<Name> als Empfänger" (ruft `setRecipient` auf). Verifikation: Jest-Tests unter `__tests__/members`.
- [x] 5.5 Deutsche Texte in `i18n/locales/de` ergänzen. Verifikation: `__tests__/i18n.test.ts` grün.

## 6. Integration

- [x] 6.1 Ende-zu-Ende manuell prüfen: Mitglied ohne E-Mail anlegen, Vorschau zeigt es unter "Ohne E-Mail", Lauf erstellen, Hinweis erscheint, im Entwurf Adresse nachtragen, Zähler aktualisiert sich, Freigabe mit verbleibenden Fällen, Sammel-PDF enthält sie. Verifikation: `./mvnw test` und `npm test` in `app-expo` vollständig grün.
