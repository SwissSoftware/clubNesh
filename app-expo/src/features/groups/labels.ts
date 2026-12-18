import { useTranslation } from 'react-i18next';

import type { Option } from '@/ui';

/** ISO weekday (1 = Monday … 7 = Sunday) of an ISO date. */
export function isoWeekday(iso: string): number {
  return new Date(`${iso}T00:00:00Z`).getUTCDay() || 7;
}

/** Short weekday name of an ISO date, e.g. "Di". */
export function useWeekday(): (iso: string) => string {
  const { t } = useTranslation();
  return (iso) => t(`groups.weekdaysShort.${isoWeekday(iso)}`);
}

export const WEEKDAYS = ['1', '2', '3', '4', '5', '6', '7'] as const;

export function useWeekdayOptions(): Option<string>[] {
  const { t } = useTranslation();
  return WEEKDAYS.map((d) => ({ value: d, label: t(`groups.weekdaysShort.${d}`) }));
}
