# Design

## Context

- `InvoiceService` löst den Empfänger einer Rechnung beim Erstellen eines Laufs auf (`householdRecipient`, `childRecipient`, `memberRecipient`) und speichert `recipient_email` und `shipping` als Snapshot im Entwurf. Bei der Freigabe gilt: `shipping = 'EMAIL'` mit Adresse ergibt `EMAIL_QUEUED`, alles andere `PRINT`.
- `FeeService.preview` liefert Empfänger, Summen und `reviews` aus dem reinen `FeeCalculator`, kennt aber keine E-Mail-Adressen. `InvoiceService` hängt von `FeeService` ab (`fees.input`, `fees.preview`).
- `RunSummary.draftEmails` zählt schon die Entwürfe mit E-Mail (für den Quota-Hinweis in `RunDetail.tsx`).
- Der Haushaltsempfänger ist `household.recipient_member_id`. Bei `NULL` greift `HouseholdService.defaultRecipient` (ältester Erwachsener mit E-Mail).

## Goals / Non-Goals

**Goals:**
- Vorschau, Lauf und Haushalt verwenden **dieselbe** Empfänger- und E-Mail-Auflösung wie die Entwürfe. Es gibt also keine zweite, abweichende Logik.
- Alle Änderungen sind additiv: neue Felder und Parameter, keine DB-Migration.

**Non-Goals:**
- Die Freigabe nicht blockieren. Rechnungen ohne Adresse gehen wie bisher in den Druck.
- Kein Versand an mehrere Adressen pro Rechnung (z. B. CC an zweiten Elternteil).
- `email_alt` nicht als Fallback verwenden. Das wäre eine Verhaltensänderung beim Versand und ist eine eigene Entscheidung.

## Decisions

1. **Empfänger-Auflösung in eigene Komponente `InvoiceRecipients` (billing) auslagern.** Die drei Methoden ziehen aus `InvoiceService` um, und `InvoiceService` ruft sie auf. `FeeService.preview` nutzt dieselbe Komponente.
   *Alternative:* `FeeService` ruft `InvoiceService` auf. Das ergäbe eine zyklische Abhängigkeit, weil `InvoiceService` schon `FeeService` nutzt. *Alternative:* die E-Mail-Prüfung in `FeeCalculator`. Der ist bewusst rein und ohne DB, und Adressen gehören nicht zur Beitragsberechnung.

2. **Eigene Liste statt neuem `ReviewReason`.** `Preview` bekommt `missingEmail: List<MissingEmail>` mit (`householdId`, `recipient: MemberRef`, `members: List<MemberRef>`, `rule`). Ein `ReviewReason` bedeutet laut Spec "einzeln berechnen bis geklärt". Eine fehlende E-Mail beeinflusst die Berechnung aber nicht und darf nicht mit "zu prüfen" vermischt werden.

3. **Lauf: Zählung aus dem Entwurfs-Snapshot.** `RunSummary` bekommt `draftPrint`. Das sind Entwürfe mit `shipping = 'POST'` oder ohne `recipient_email` und deckt sich mit der CASE-Bedingung in `issue`. Die Liste "Ohne E-Mail – wird gedruckt" ist ein Filter `missingEmail=true` auf der bestehenden Rechnungsliste des Laufs (`InvoiceService.list`), damit kein neuer Endpunkt nötig ist. `RunCreated` bekommt `missingEmail: int`.
   *Alternative:* neu aus den Mitgliedern auflösen. Das widerspräche dem Snapshot-Prinzip, denn im Entwurf nachgetragene Adressen würden ignoriert.

4. **Mitgliederfilter `missingEmail` in `MemberSearch.Filter`.** SQL: `coalesce(m.email,'') = ''` und kein erster Erziehungsberechtigter (`guardian.position` minimal) mit `guardian.email` oder mit verknüpftem Mitglied mit `email`. Damit entspricht der Filter `childRecipient` für den häufigen Fall. Der Status kommt aus dem bestehenden Statusfilter. Im UI ist "Ohne E-Mail" ein Toggle neben den übrigen Filtern.

5. **Haushaltshinweis im `Household`-DTO.** Neue Felder: `recipientHasEmail: boolean` und `suggestedRecipientId: UUID` (ältester Erwachsener mit E-Mail ≠ aktueller Empfänger, sonst `null`). Die Logik wiederverwendet `defaultRecipient`. Die Schnellaktion ruft den bestehenden `setRecipient` auf, es braucht keinen neuen Endpunkt.

## Risks / Trade-offs

- [Der Filter weicht in Randfällen von `childRecipient` ab. Dort gilt ein Mitglied nur als Kind, wenn es laut Berechnung als Kind bewertet wird.] → Der Filter ist ein Arbeitswerkzeug, verbindlich ist die Liste in Vorschau und Lauf. Das steht im Tooltip.
- [Die Vorschau löst pro Empfänger die Adresse aus der DB auf, das bedeutet zusätzliche Queries.] → Bei ca. 100–300 Empfängern ist das unkritisch. Falls nötig, ein Batch-Lookup der Mitglieder-E-Mails in `InvoiceRecipients`.
- [Das Refactoring der Empfänger-Auflösung könnte die Entwürfe verändern.] → Die bestehenden `InvoiceService`-Tests müssen unverändert grün bleiben, und die Methoden werden 1:1 verschoben.

## Migration Plan

Keine Migration. Backend und App sind abwärtskompatibel, die neuen Felder sind optional und werden im Frontend mit `?? 0` bzw. `?? []` gelesen.
