# Tasks

Alle Befehle in `app-expo/` ausführen, mit Node 24 (`export PATH=~/.nvm/versions/node/v24.20.0/bin:$PATH`).

## 1. Kalenderlogik

- [x] 1.1 `monthGrid(year, month)` (6×7 Zellen ab Montag, ISO-Datum, Flag "im Monat") und `shiftMonth(year, month, delta)` in `src/lib/` hinzufügen. Die Rechnung erfolgt in UTC (design.md, Entscheidung 4). Prüfen mit neuem `__tests__/ui/calendar.test.ts`: Monat beginnt an einem Sonntag (z. B. Februar 2026), Schaltjahr (Februar 2028), Wechsel Dezember→Januar und Januar→Dezember. `npx jest __tests__/ui/calendar.test.ts` ist grün.

## 2. Übersetzungen

- [x] 2.1 `common.datePicker` in `src/i18n/locales/de.json` und `en.json` ergänzen: `open` ("{{label}}: Kalender öffnen" / "{{label}}: open calendar"), `previousMonth`, `nextMonth`, `chooseYear`, `months` (12 Namen), `weekdays` (Mo–So). Prüfen: `npx jest __tests__/i18n.test.ts` ist grün (gleiche Schlüssel in beiden Sprachen).

## 3. Kalender-Dialog

- [x] 3.1 `TextField` um den optionalen Prop `trailing?: ReactNode` erweitern. Er rendert rechts im Eingaberahmen. Ohne `trailing` bleibt das Layout unverändert (design.md, Entscheidung 2). Prüfen: `npx tsc --noEmit` ist ohne Fehler, die bestehende Test-Suite ist grün.
- [x] 3.2 `src/ui/DatePickerModal.tsx` bauen. Props: `visible`, `value` (ISO oder null), `onSelect(iso)`, `onClose`. Inhalt: Monatsansicht mit Titel "Monat Jahr", Schaltflächen für vorherigen und nächsten Monat, Jahresliste beim Tippen auf den Titel, Hervorhebung von gewähltem Tag und heute, "Abbrechen", Schliessen über Hintergrund und `onRequestClose`. Styling aus `theme.ts`, Tageszellen mindestens 40 px. Prüfen mit `__tests__/ui/datePickerModal.test.tsx`: Start beim Monat des Werts bzw. beim heutigen Monat, erste Spalte "Mo", Blättern über den Jahreswechsel, Jahr 2012 wählen, Tag antippen ruft `onSelect` mit ISO auf, "Abbrechen" ruft nur `onClose` auf. Englische Monatsnamen in einem Test mit `en`.

## 4. DateField erweitern

- [x] 4.1 `DateField` setzt die Kalender-Schaltfläche (`Ionicons` `calendar-outline`, Label "<Label>: Kalender öffnen") als `trailing` und öffnet damit `DatePickerModal`. Startwert ist `parseDate(text)`. Bei Auswahl werden `text = formatDate(iso)` und `invalid = false` gesetzt und `onChange(iso)` aufgerufen. Die Props-Schnittstelle bleibt unverändert, und `src/ui/index.ts` exportiert bei Bedarf `DatePickerModal`. Prüfen mit `__tests__/ui/dateField.test.tsx`: Texteingabe wie bisher (gültig, kurzes Jahr, ungültig mit Meldung, leer ohne Meldung), Auswahl zeigt "19.06.2027" und meldet `2027-06-19`, Auswahl ersetzt ungültigen Text und entfernt die Meldung, Abbrechen lässt "05.03.2025" stehen, ungültiger Text öffnet beim heutigen Monat ohne Markierung.
- [x] 4.2 Im `__tests__/events/eventForm.test.tsx` einen Fall ergänzen: Beginn per Kalender auf den 19.06.2027 setzen, das leere Ende-Datum übernimmt "19.06.2027". Prüfen: `npx jest __tests__/events` ist grün.

## 5. Integration

- [x] 5.1 Gesamte Prüfung: `npm run lint`, `npm run typecheck` und `npm test` sind grün. Alle bestehenden Tests, die Datumsfelder per `getByLabelText` befüllen, laufen ohne Anpassung.
- [x] 5.2 Manuell im Web prüfen (`npm run web`): Mitgliedformular (Geburtsdatum per Jahresauswahl), Anlassformular (Beginn/Ende in der `Row` neben der Zeit, Symbol passt ins Feld) und Rechnungsfilter von/bis. Esc schliesst den Kalender. Mit Screenshot belegen.
