/** Smallest font size of the club name; if the name is still too long, it wraps instead. */
export const MIN_CLUB_NAME_FONT_SIZE = 13;

/** Estimated average character width relative to the font size; on the generous side for semi-bold text. */
const CHAR_WIDTH = 0.6;

/**
 * Largest whole font size from `baseSize` down to the minimum at which the name is estimated to fit on one line of
 * `availableWidth`; the minimum if none fits. Estimated rather than measured, so the text does not jump on load.
 */
export function clubNameFontSize(name: string, availableWidth: number, baseSize: number): number {
  for (let size = baseSize; size > MIN_CLUB_NAME_FONT_SIZE; size--) {
    if (name.length * CHAR_WIDTH * size <= availableWidth) return size;
  }
  return MIN_CLUB_NAME_FONT_SIZE;
}
