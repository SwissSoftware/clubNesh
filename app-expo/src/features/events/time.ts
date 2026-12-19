/**
 * Event times are instants (ISO with `Z`) in the API and Swiss time on screen (design decision 2, `Europe/Zurich`),
 * whatever the time zone of the device. Conversion uses `Intl` with the time zone; no library needed.
 */

export const ZONE = 'Europe/Zurich';

const pad = (n: number) => String(n).padStart(2, '0');

type Parts = { year: number; month: number; day: number; hour: number; minute: number; weekday: number };

const partsFormat = new Intl.DateTimeFormat('en-GB', {
  timeZone: ZONE,
  year: 'numeric',
  month: '2-digit',
  day: '2-digit',
  hour: '2-digit',
  minute: '2-digit',
  weekday: 'short',
  hourCycle: 'h23',
});

const WEEKDAYS = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'];

function zurichParts(date: Date): Parts {
  const get = (type: string) => partsFormat.formatToParts(date).find((p) => p.type === type)?.value ?? '0';
  return {
    year: Number(get('year')),
    month: Number(get('month')),
    day: Number(get('day')),
    hour: Number(get('hour')) % 24,
    minute: Number(get('minute')),
    weekday: WEEKDAYS.indexOf(get('weekday')),
  };
}

/** Instant → Swiss date (`2027-06-19`) and time (`18:00`). */
export function toZurich(iso: string): { date: string; time: string } {
  const p = zurichParts(new Date(iso));
  return { date: `${p.year}-${pad(p.month)}-${pad(p.day)}`, time: `${pad(p.hour)}:${pad(p.minute)}` };
}

/** Swiss date (`2027-06-19`) and time (`18:00`) → instant (`2027-06-19T16:00:00.000Z`), daylight saving included. */
export function fromZurich(date: string, time: string): string {
  const [y, m, d] = date.split('-').map(Number);
  const [h, min] = time.split(':').map(Number);
  const wanted = Date.UTC(y, m - 1, d, h, min);
  // First guess with the offset at that moment, then correct once (changes of daylight saving time).
  let guess = wanted;
  for (let i = 0; i < 2; i++) {
    const p = zurichParts(new Date(guess));
    const shown = Date.UTC(p.year, p.month - 1, p.day, p.hour, p.minute);
    guess += wanted - shown;
  }
  return new Date(guess).toISOString();
}

/** One day later, ISO date. */
export function nextDay(date: string): string {
  const d = new Date(`${date}T00:00:00Z`);
  d.setUTCDate(d.getUTCDate() + 1);
  return d.toISOString().slice(0, 10);
}

/**
 * Start and end of a shift from a date and two times; an end not after the start lies on the next day (shift over
 * midnight, design risk "Zeitzonen, Schichten über Mitternacht").
 */
export function shiftTimes(date: string, from: string, to: string): { startsAt: string; endsAt: string } {
  return { startsAt: fromZurich(date, from), endsAt: fromZurich(to > from ? date : nextDay(date), to) };
}

const SHORT_DAYS: Record<string, string[]> = {
  de: ['So', 'Mo', 'Di', 'Mi', 'Do', 'Fr', 'Sa'],
  en: ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'],
};

/** `Sa, 19.06.2027` in Swiss time. */
export function formatDay(iso: string, language = 'de'): string {
  const p = zurichParts(new Date(iso));
  const day = (SHORT_DAYS[language] ?? SHORT_DAYS.de)[p.weekday];
  return `${day}, ${pad(p.day)}.${pad(p.month)}.${p.year}`;
}

/** `Sa, 19.06.2027, 18:00–21:00`; the end date is repeated when it falls on another day. */
export function formatRange(from: string, to: string, language = 'de'): string {
  const a = toZurich(from);
  const b = toZurich(to);
  const start = `${formatDay(from, language)}, ${a.time}`;
  return a.date === b.date ? `${start}–${b.time}` : `${start} – ${formatDay(to, language)}, ${b.time}`;
}

/** `19.06.2027 18:00` in Swiss time. */
export function formatMoment(iso: string | null | undefined): string {
  if (!iso) return '';
  const p = toZurich(iso);
  const [y, m, d] = p.date.split('-');
  return `${d}.${m}.${y} ${p.time}`;
}
