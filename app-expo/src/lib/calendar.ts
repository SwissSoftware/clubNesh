/**
 * Month grid for the date picker. Weeks start on Monday (Swiss convention). All arithmetic is in UTC, like
 * `parseDate`, so time zones and daylight saving time cannot shift a day.
 */

export type CalendarDay = {
  /** ISO date, e.g. `2026-12-18`. */
  iso: string;
  day: number;
  /** False for the leading and trailing days of the neighbouring months. */
  inMonth: boolean;
};

/** 6 weeks × 7 days starting on the Monday on or before the 1st of the month; `month` is 1–12. */
export function monthGrid(year: number, month: number): CalendarDay[] {
  const first = new Date(Date.UTC(year, month - 1, 1));
  const offset = (first.getUTCDay() + 6) % 7; // Monday = 0 … Sunday = 6
  const start = Date.UTC(year, month - 1, 1 - offset);
  return Array.from({ length: 42 }, (_, i) => {
    const date = new Date(start + i * 86_400_000);
    return {
      iso: date.toISOString().slice(0, 10),
      day: date.getUTCDate(),
      inMonth: date.getUTCMonth() === month - 1,
    };
  });
}

/** Moves by `delta` months across year boundaries; `month` is 1–12. */
export function shiftMonth(year: number, month: number, delta: number): { year: number; month: number } {
  const date = new Date(Date.UTC(year, month - 1 + delta, 1));
  return { year: date.getUTCFullYear(), month: date.getUTCMonth() + 1 };
}
