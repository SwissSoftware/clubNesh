import type { TFunction } from 'i18next';

import { api } from '@/api/client';
import { formatDate } from '@/lib/format';

/** Forecast of the mail quota for new invoice or reminder mails (`GET /api/mail/forecast`, spec mail-delivery). */
export type MailForecast = { limited: boolean; today: number; lastDay: string };

export const mailApi = {
  forecast: (count: number) => api.get<MailForecast>('/api/mail/forecast', { count }),
};

/**
 * Hint for a confirm dialog when the mail quota does not suffice for {@code count} mails today; '' otherwise. A failing
 * forecast must not block sending, so errors also give ''.
 */
export async function quotaHint(t: TFunction, count: number): Promise<string> {
  if (count <= 0) return '';
  try {
    const f = await mailApi.forecast(count);
    return f.limited ? t('billing.mailQuota.hint', { today: f.today, rest: count - f.today, date: formatDate(f.lastDay) }) : '';
  } catch {
    return '';
  }
}
