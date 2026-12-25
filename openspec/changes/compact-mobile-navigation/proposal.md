# Proposal

## Why

Auf Smartphones ist der Platz im Kopf und in der Tab-Leiste knapp: Bis zu sechs Tabs mit Text stehen eng nebeneinander, und das ClubNesh-Logo mit Schriftzug nimmt dem Vereinsnamen den Platz weg. Mit weniger Text und einer angepassten Schriftgrösse wirkt die App aufgeräumter.

## What Changes

- Auf kleinen Bildschirmen (Breite unter 768 px) zeigt die Tab-Leiste nur noch die Icons. Für Screenreader bleiben die Namen der Tabs erhalten.
- Auf kleinen Bildschirmen zeigt der Kopf nach der Anmeldung auch in der Web-Version nur die ClubNesh-Bildmarke ohne Schriftzug. In den Apps für Android und iOS ist das schon heute so.
- Ein langer Vereinsname im Kopf der Startseite erscheint in kleinerer Schrift, wenn er sonst nicht in den Kopf passt. Reicht auch die kleinste Schrift nicht für eine Zeile, bricht er auf zwei Zeilen um.
- Auf grossen Bildschirmen bleiben Tab-Leiste und ClubNesh-Logo unverändert.

**Nicht Teil dieses Changes:** neue Icons, andere Reihenfolge oder Anzahl der Tabs, eine niedrigere Tab-Leiste, das Logo auf den Seiten ohne Anmeldung und bei der Vereinsauswahl (dort bleibt der Schriftzug), Schriftgrösse der Seitentitel auf den anderen Tabs.

## Capabilities

### New Capabilities
- `app-navigation`: Darstellung der Hauptnavigation (Tab-Leiste) je nach Bildschirmbreite.

### Modified Capabilities
- `app-branding`: Das ClubNesh-Logo im Kopf hängt in der Web-Version neu von der Bildschirmbreite ab. Neu ist ausserdem die Anforderung, dass sich die Schriftgrösse eines langen Vereinsnamens anpasst.

## Impact

- **App (`app-expo/`):** `src/app/(app)/_layout.tsx`, `src/ui/HeaderBrand.tsx`, `src/ui/theme.ts`, `src/features/club/ClubHeaderTitle.tsx` und ein neuer kleiner Hook in `src/ui/`, dazu die Tests unter `__tests__/`.
- **Backend, API, Datenbank, Übersetzungen, Abhängigkeiten:** keine Änderung.
