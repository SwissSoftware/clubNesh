# ClubNesh-Produktlogo

Quelle sind die SVG-Dateien. Die Schrift ist als Pfade gezeichnet, es gibt keine `<text>`-Elemente und keine externen Verweise.

- `clubnesh-mark.svg`: Bildmarke (quadratisch, 96 × 96)
- `clubnesh-logo.svg`: Bildmarke mit Schriftzug "ClubNesh" (Höhe 96)
- `clubnesh-logo.png`: Export für die Web-Version (Höhe 96 px, für 2x-Displays)
- `clubnesh-mark-48.png`: Favicon (48 × 48 px)
- `clubnesh-mark-96.png`: Bildmarke im Kopf der Startseite (96 × 96 px, angezeigt mit 32 px)

Farben aus dem PayNesh-Logo: Grün `#2BC48A` als Hauptfarbe (Fläche der Bildmarke, "Nesh"), Petrol `#1C6585` als Nebenfarbe ("N" in der Münze, "Club"), dazu Weiss ("C" und Münze).

## PNGs neu erzeugen

Nach einer Änderung an den SVGs in diesem Ordner ausführen (`rsvg-convert` kommt aus `librsvg`, z. B. `brew install librsvg`):

```bash
rsvg-convert -h 96 clubnesh-logo.svg -o clubnesh-logo.png
rsvg-convert -w 48 -h 48 clubnesh-mark.svg -o clubnesh-mark-48.png
rsvg-convert -w 96 -h 96 clubnesh-mark.svg -o clubnesh-mark-96.png
```

Kontrolle: `file *.png` meldet 383 × 96, 48 × 48 bzw. 96 × 96.
