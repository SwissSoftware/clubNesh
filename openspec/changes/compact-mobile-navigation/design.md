# Design

## Context

- Die Tab-Leiste kommt aus `expo-router/js-tabs` (`src/app/(app)/_layout.tsx`). Die Bibliothek stellt die Labels frühestens ab 768 px Breite neben das Icon, und nur wenn für jede Route 125 px Platz sind. Weil sie die ausgeblendete Route `trainings` mitzählt, geschieht das erst ab 875 px. Eine eigene Grenze für kleine Bildschirme gibt es in der App noch nicht.
- Mit `tabBarShowLabel: false` rendert die Bibliothek das Label gar nicht. Auf iOS setzt sie trotzdem selbst ein `aria-label` ("Mitglieder, tab, 2 of 6"), auf Web und Android nicht. Dort hätte der Tab dann keinen Namen.
- `HeaderBrand` wählt Logo oder Bildmarke bisher nur nach `Platform.OS`. Alle Köpfe nach der Anmeldung verwenden diese Komponente. `BrandLogo` (Login usw.) ist davon getrennt.
- `ClubHeaderTitle` zeigt den Vereinsnamen nur im Web, fest mit 17 px und einer Zeile. In den Apps ist `headerTitle` ein String mit der Standardgrösse der Bibliothek (iOS 17, Android 20).
- Der Kopf der Bibliothek hält rechts 52 px frei. Die Bildmarke (28 px + 12 px Rand) passt hinein, das Logo mit Schriftzug (112 px + 12 px) nicht. Ein langer Name kann es heute also überdecken.
- Der Vereinsname hat in der Datenbank keine Höchstlänge.

## Goals / Non-Goals

**Goals:**
- Eine einzige Grenze für "kleiner Bildschirm", die Tab-Leiste und Kopf gemeinsam verwenden.
- Keine neuen Pakete, kein sichtbares Springen der Schriftgrösse beim Laden.

**Non-Goals:**
- Kein allgemeines Responsive-System mit mehreren Stufen.
- Keine geänderte Höhe der Tab-Leiste: Die 49 px der Bibliothek halten die Touch-Fläche über 44 px. Platz gewinnt die Leiste in der Breite.

## Decisions

### 1. Grenze 768 px, per Hook `useCompactLayout()`
`compactBreakpoint = 768` kommt nach `src/ui/theme.ts`. Der Hook `src/ui/useCompactLayout.ts` gibt `useWindowDimensions().width < compactBreakpoint` zurück und wird aus `src/ui/index.ts` exportiert. Er reagiert von selbst auf Fenstergrösse und Drehen. 768 px ist die übliche Tablet-Grenze, die auch die Bibliothek verwendet. Zusammen mit der festen Position neben dem Icon (Entscheidung 2) gibt es nur zwei Zustände: nur Icon oder Icon mit Text daneben.
- *Alternative:* Grenze 600 px. Verworfen, weil dazwischen ein dritter Zustand (Text unter dem Icon) bliebe.
- *Alternative:* Nach `Platform.OS` unterscheiden. Verworfen, weil die Web-Version auf Smartphones der Hauptfall ist.
- *Folge:* Ein Smartphone im Querformat ab 768 px Breite zeigt die Texte neben den Icons. Das kostet keine Höhe.

### 2. Tab-Leiste
In `(app)/_layout.tsx`: `tabBarShowLabel: !compact` und ab 768 px `tabBarLabelPosition: 'beside-icon'`, weil die Bibliothek die Labels sonst bis 875 px unter das Icon stellt. Auf Web und Android zusätzlich `tabBarAccessibilityLabel: t(tab.label)`. Auf iOS bleibt es `undefined`, damit die Ansage der Bibliothek mit der Position erhalten bleibt. Ohne Label stünde das Icon oben im Tab, weil die Bibliothek die Inhalte oben ausrichtet. Es wird deshalb bei `compact` über `tabBarIconStyle` bzw. `tabBarItemStyle` vertikal zentriert.
- *Alternative:* `title` leeren. Verworfen, weil damit auch der Name für Screenreader und der Titel des Browser-Tabs verloren gingen.

### 3. ClubNesh-Logo im Kopf
`HeaderBrand` zeigt den Schriftzug nur bei `Platform.OS === 'web' && !compact`, sonst die Bildmarke `clubnesh-mark-96.png`. Damit gilt die Regel automatisch für Startseite, Tabs und Unterseiten. `BrandLogo` bleibt unverändert, weil auf Login und Vereinsauswahl genug Platz ist und der Produktname dort wichtig ist.

### 4. Schriftgrösse des Vereinsnamens berechnen statt messen
Eine reine Funktion `clubNameFontSize(name, availableWidth, baseSize)` in `src/features/club/clubNameFontSize.ts` schätzt die Textbreite (Zeichenzahl × 0.6 × Schriftgrösse) und gibt die grösste ganze Grösse zwischen `baseSize` und 13 zurück, bei der der Name auf eine Zeile passt, sonst 13. `ClubHeaderTitle` berechnet die verfügbare Breite aus der Fensterbreite minus Ränder, Vereinslogo mit Abstand und ClubNesh-Logo. `numberOfLines` ist 1, bei 13 px 2. Zeile und Text bekommen `flexShrink: 1`, das Vereinslogo `flexShrink: 0`. Der Titelbereich wird über `headerTitleContainerStyle` so begrenzt, dass rechts die tatsächliche Breite von `HeaderBrand` frei bleibt. Diese Breite stellt `HeaderBrand.tsx` bereit, damit sie nicht doppelt gepflegt wird.
- *Alternative:* `adjustsFontSizeToFit`. Verworfen, weil `react-native-web` es nicht unterstützt.
- *Alternative:* Text mit `onLayout` messen. Verworfen, weil die Schrift nach dem ersten Rendern springt und Jest kein Layout berechnet.
- *Alternative:* Feste Stufen nach Zeichenzahl. Verworfen, weil dann auch auf grossen Bildschirmen verkleinert würde, wo der Name Platz hat.

### 5. `ClubHeaderTitle` auch in den Apps
Der Start-Tab verwendet auf allen Plattformen `ClubHeaderTitle`. Das Vereinslogo bleibt auf das Web beschränkt, weil `useClubLogo()` nativ immer `uri = null` liefert. `baseSize` ist auf Android 20 und sonst 17, damit kurze Namen gleich gross bleiben wie heute. Der Name behält die Rolle "heading", die der String-Titel in den Apps heute hat. iOS zentriert den Titel. Die verfügbare Breite rechnet dort deshalb auf beiden Seiten mit der Breite der Bildmarke.

## Risks / Trade-offs

- [Icons ohne Text sind für neue Benutzer schwerer zu verstehen, z. B. Kalender für "Gruppen"] → Die Seitentitel im Kopf nennen den Bereich, und der aktive Tab ist hervorgehoben. Andere Icons wären ein eigener Change.
- [Die geschätzte Textbreite ist ungenau, z. B. bei vielen Grossbuchstaben] → Der Faktor ist eher grosszügig, und `flexShrink` mit "…" verhindert in jedem Fall ein Überdecken.
- [Grössere Systemschrift in den Apps macht den Namen breiter als geschätzt] → Gleiche Absicherung. Die Schriftskalierung wird nicht abgeschaltet.
- [Das Jest-Preset meldet 750 px Fensterbreite, also "klein"] → Tests setzen die Breite ausdrücklich. Der bestehende Web-Test in `headerBrand.test.tsx`, der den Schriftzug erwartet, braucht eine grosse Breite.
