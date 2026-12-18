/**
 * Swiss formats: dates as `18.12.2026`, amounts as `1'600.00`. The API uses ISO dates (`2026-12-18`) and numbers.
 */

const pad = (n: number) => String(n).padStart(2, '0');

/** `2026-12-18` or an ISO timestamp → `18.12.2026`; empty for null. */
export function formatDate(iso: string | null | undefined): string {
  if (!iso) return '';
  const [y, m, d] = iso.slice(0, 10).split('-');
  return d && m && y ? `${d}.${m}.${y}` : iso;
}

/** ISO timestamp → `18.12.2026 14:05` in local time. */
export function formatDateTime(iso: string | null | undefined): string {
  if (!iso) return '';
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return iso;
  return `${pad(date.getDate())}.${pad(date.getMonth() + 1)}.${date.getFullYear()} ${pad(date.getHours())}:${pad(date.getMinutes())}`;
}

/** `HH:mm:ss` or `HH:mm` → `HH:mm`. */
export function formatTime(time: string | null | undefined): string {
  return time ? time.slice(0, 5) : '';
}

/** `18.12.2026`, `18.12.26`, `1.2.2026` or `2026-12-18` → `2026-12-18`; null if not a valid date. */
export function parseDate(text: string): string | null {
  const value = text.trim();
  let y: number, m: number, d: number;
  const iso = /^(\d{4})-(\d{1,2})-(\d{1,2})$/.exec(value);
  const swiss = /^(\d{1,2})\.(\d{1,2})\.(\d{2}|\d{4})$/.exec(value);
  if (iso) [y, m, d] = [Number(iso[1]), Number(iso[2]), Number(iso[3])];
  else if (swiss) {
    [d, m, y] = [Number(swiss[1]), Number(swiss[2]), Number(swiss[3])];
    if (swiss[3].length === 2) y += 2000;
  } else return null;
  const date = new Date(Date.UTC(y, m - 1, d));
  if (date.getUTCFullYear() !== y || date.getUTCMonth() !== m - 1 || date.getUTCDate() !== d) return null;
  return `${y}-${pad(m)}-${pad(d)}`;
}

/** Today in local time as `2026-12-18`. */
export function today(): string {
  const now = new Date();
  return `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}`;
}

/** Adds days to an ISO date. */
export function addDays(iso: string, days: number): string {
  const date = new Date(`${iso}T00:00:00Z`);
  date.setUTCDate(date.getUTCDate() + days);
  return date.toISOString().slice(0, 10);
}

/** 1600 → `1'600.00`. */
export function formatAmount(value: number | string | null | undefined): string {
  if (value === null || value === undefined || value === '') return '';
  const number = typeof value === 'string' ? Number(value) : value;
  if (Number.isNaN(number)) return String(value);
  const [whole, cents] = Math.abs(number).toFixed(2).split('.');
  const grouped = whole.replace(/\B(?=(\d{3})+(?!\d))/g, "'");
  return `${number < 0 ? '-' : ''}${grouped}.${cents}`;
}

/** 1600 → `CHF 1'600.00`. */
export function formatChf(value: number | string | null | undefined): string {
  const amount = formatAmount(value);
  return amount ? `CHF ${amount}` : '';
}

/** `1'600.00`, `1600`, `1600,5` → 1600 / 1600.5; null if not a number. */
export function parseAmount(text: string): number | null {
  const cleaned = text.trim().replace(/['’\s]/g, '').replace(',', '.');
  if (!/^-?\d+(\.\d{1,2})?$/.test(cleaned)) return null;
  return Number(cleaned);
}
