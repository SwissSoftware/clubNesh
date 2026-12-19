import type { EventStatus } from './api';

export const STATUS_TONE: Record<EventStatus, 'neutral' | 'info' | 'success' | 'warning' | 'danger'> = {
  DRAFT: 'neutral',
  PUBLISHED: 'success',
  CLOSED: 'info',
  CANCELLED: 'danger',
};

/** "Ana Muster", or an empty string after the personal data was deleted. */
export function fullName(first: string | null, last: string | null): string {
  return [first, last].filter((s) => s && s.trim()).join(' ');
}
