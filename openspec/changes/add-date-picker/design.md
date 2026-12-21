# Design

## Context

- Alle 26 Datumsfelder in `app-expo` nutzen die gemeinsame Komponente `DateField` (`src/ui/DateField.tsx`). Sie hüllt `TextField` ein, führt den Text intern, parst ihn mit `parseDate` aus `src/lib/format.ts` und meldet ISO-Daten (`2026-12-18`) oder `null` an das Formular.
- `DateField` steht oft in einer `Row` neben einem `TimeField` (Anlässe, Schichten) oder neben einem zweiten Datumsfeld (von/bis). Die Breite ist also knapp.
- Die App läuft im Web (Hauptziel), auf iOS und auf Android. Sie verwendet nur Expo-Module, die in Expo Go enthalten sind. Ein Modal-Dialog existiert bereits (`Confirm.tsx`, RN `Modal`).
- Tests (Jest + Testing Library) befüllen Datumsfelder per `getByLabelText(<Label>)` und `changeText`. Das muss weiter funktionieren.

## Goals / Non-Goals

**Goals:**
- Kalenderauswahl in `DateField`, ohne die Props-Schnittstelle zu ändern. Kein Aufrufer muss angepasst werden.
- Ein Verhalten auf allen Plattformen, testbar in Jest.

**Non-Goals:**
- Kein Min/Max-Datum und keine gesperrten Tage im Kalender. Die Validierung von Bereichen (z. B. Ende nach Beginn) bleibt in den Formularen und im Backend.
- Keine Zeitauswahl. `TimeField` bleibt unverändert.
- Keine Datumsbereichs-Auswahl (von–bis in einem Kalender).

## Decisions

### 1. Eigener Kalender in JavaScript statt nativem Picker
Wir bauen eine `DatePickerModal`-Komponente in `src/ui/` mit RN `Modal`, `Pressable` und `Text`.

Alternativen:
- `@react-native-community/datetimepicker`: Diese Komponente ist nativ, funktioniert aber im Web nicht. Im Web bräuchten wir einen zweiten Weg. iOS und Android sähen dann verschieden aus, und das Verhalten liesse sich in Jest kaum testen.
- HTML `<input type="date">` im Web: Hier bestimmt der Browser das Format (z. B. `mm/dd/yyyy` bei englischem Browser). Das passt nicht zum Schweizer Textformat, und es gäbe zwei Eingabewege im selben Feld.
- Eine Kalender-Bibliothek (z. B. `react-native-calendars`): Das wäre eine zusätzliche Abhängigkeit für eine kleine Monatsansicht, und das Styling müssten wir ohnehin an `theme.ts` anpassen.

Der eigene Kalender umfasst etwa 150 Zeilen, hat keine Abhängigkeit und sieht überall gleich aus.

### 2. Kalender-Schaltfläche im Eingabefeld
`TextField` erhält einen optionalen Slot `trailing?: ReactNode`. Er rendert rechts im Eingaberahmen: Rahmen als `View` mit `flexDirection: 'row'`, `TextInput` mit `flex: 1`. `DateField` setzt dort ein `Ionicons`-Symbol `calendar-outline` aus `@expo/vector-icons` (bereits installiert) als `Pressable` mit `accessibilityRole="button"` und `accessibilityLabel` "<Label>: Kalender öffnen".

Eine separate Schaltfläche neben dem Feld würde in `Row`-Layouts zu viel Breite kosten.

`accessibilityLabel` von `TextInput` bleibt das Label. `getByLabelText('Beginn (Datum)')` findet also weiterhin genau das Textfeld. Die Schaltfläche hat ein anderes Label.

### 3. Datenfluss
- Beim Öffnen leitet `DateField` den Startmonat aus `parseDate(text)` ab. Ist der Text ungültig oder leer, nimmt es `today()`. Ein gültiger Text wird zum markierten gewählten Datum.
- Bei einer Auswahl ruft der Kalender `onSelect(iso)` auf. `DateField` setzt dann `text = formatDate(iso)` und `invalid = false` und ruft `onChange(iso)` auf. Das ist derselbe Pfad wie bei einer gültigen Texteingabe. Abhängige Logik wie die Ende-Übernahme im `EventForm` greift deshalb ohne Änderung.
- Bei "Abbrechen", `onRequestClose` (Android-Zurück, Esc im Web) oder einem Tippen auf den Hintergrund ruft der Kalender nur `onClose` auf.

### 4. Kalenderlogik als reine Funktionen
In `src/lib/format.ts` (oder `src/lib/calendar.ts`) kommen:
- `monthGrid(year, month)`: liefert 6×7 Zellen ab Montag mit ISO-Datum und dem Flag "im Monat".
- `shiftMonth(year, month, delta)`

Die Rechnung erfolgt in UTC wie bei `parseDate`, damit es keine Zeitzonen- oder Sommerzeit-Fehler gibt. Diese Funktionen bekommen eigene Unit-Tests.

### 5. Jahresauswahl
Ein Tippen auf den Titel "März 2025" schaltet in eine Jahresliste (`ScrollView`, Bereich heute −100 bis heute +10 Jahre, gewähltes Jahr vorgescrollt). Ein Tippen auf ein Jahr kehrt zur Monatsansicht desselben Monats in diesem Jahr zurück.

Alternative: ein Jahres-Dropdown. RN hat kein plattformübergreifendes Select, deshalb ist die Liste einfacher. Der Bereich deckt Geburtsdaten und Rechnungsdaten ab. Texteingabe bleibt für Ausreisser möglich.

### 6. Lokalisierung
Monatsnamen (Januar–Dezember), Wochentagskürzel (Mo–So) und die Texte der Schaltflächen ("Vorheriger Monat", "Nächster Monat", "Jahr wählen", "Kalender öffnen") stehen in `common.datePicker.*` in `de.json` und `en.json`. Die Woche beginnt in beiden Sprachen am Montag, weil der Verein in der Schweiz ist.

Alternative: `Intl.DateTimeFormat` für Monatsnamen. Wir nehmen es nicht, weil die `Intl`-Locale-Daten von Hermes je nach Gerät unvollständig sein können und die Ausgabe dann nicht zur App-Sprache passt. Die i18n-Dateien sind ausserdem schon die Quelle für alle anderen Texte.

## Risks / Trade-offs

- [Das Modal überdeckt auf kleinen Bildschirmen das Feld] → Der Dialog ist zentriert mit max. 360 px Breite, wie `Confirm`. Die Tageszellen sind mindestens 40 px gross, damit man sie gut treffen kann.
- [Bestehende Tests finden zwei Elemente per Label] → Die Schaltfläche bekommt ein abweichendes Label (siehe Entscheidung 2). Die bestehende Test-Suite läuft als Regressionstest mit.
- [Breiterer Eingaberahmen in `TextField` verändert das Layout anderer Felder] → `trailing` ist optional. Ohne `trailing` bleibt die bisherige Struktur unverändert.

## Migration Plan

Es ist eine reine Frontend-Änderung ohne Datenmigration. Für ein Rollback genügt ein Revert der Commits.
