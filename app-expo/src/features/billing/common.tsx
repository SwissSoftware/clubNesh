import { useState, type ReactNode } from 'react';
import { useTranslation } from 'react-i18next';

import { ApiError } from '@/api/client';
import { useSession } from '@/auth/session';
import { formatAmount, formatDate } from '@/lib/format';
import { Badge, Notice, Screen } from '@/ui';

import type { DeliveryStatus, InvoiceSource, InvoiceState, RunStatus } from './api';

/** Fees and invoices are for treasurer and admin only (`@PreAuthorize` on FeeController and InvoiceController). */
export function BillingGuard({ children }: { children: ReactNode }) {
  const { t } = useTranslation();
  const { hasRole } = useSession();
  if (!hasRole('ADMIN', 'TREASURER')) {
    return (
      <Screen>
        <Notice tone="warning" text={t('common.errors.forbidden')} />
      </Screen>
    );
  }
  return <>{children}</>;
}

type Tone = 'neutral' | 'info' | 'success' | 'warning' | 'danger';

const stateTone: Record<InvoiceState, Tone> = {
  DRAFT: 'neutral',
  OPEN: 'info',
  PARTIAL: 'warning',
  PAID: 'success',
  OVERDUE: 'danger',
  CANCELLED: 'neutral',
};

export function StateBadge({ state }: { state: InvoiceState }) {
  const { t } = useTranslation();
  return <Badge label={t(`billing.state.${state}`)} tone={stateTone[state]} />;
}

const deliveryTone: Record<DeliveryStatus, Tone> = {
  NONE: 'neutral',
  EMAIL_QUEUED: 'info',
  EMAIL_SENT: 'success',
  EMAIL_FAILED: 'danger',
  PRINT: 'warning',
};

/** Delivery status; a queued e-mail waiting for a later day of the sending quota also shows the expected day. */
export function DeliveryBadge({ status, expectedSendDate }: { status: DeliveryStatus; expectedSendDate?: string | null }) {
  const { t } = useTranslation();
  if (status === 'NONE') return null;
  const label = t(`billing.delivery.${status}`);
  return (
    <Badge
      label={status === 'EMAIL_QUEUED' && expectedSendDate ? `${label}, ${t('billing.mailQuota.expected', { date: formatDate(expectedSendDate) })}` : label}
      tone={deliveryTone[status]}
    />
  );
}

/** "aus Clubdesk" and "ohne Mitglied" for invoices imported from Clubdesk (spec invoice-import). */
export function ImportBadges({ source, noMember }: { source?: InvoiceSource; noMember?: boolean }) {
  const { t } = useTranslation();
  if (source !== 'CLUBDESK') return null;
  return (
    <>
      <Badge label={t('billing.import.badge')} tone="info" />
      {noMember ? <Badge label={t('billing.import.noMemberBadge')} tone="warning" /> : null}
    </>
  );
}

const runTone: Record<RunStatus, Tone> = { DRAFT: 'neutral', ISSUING: 'info', ISSUED: 'success' };

export function RunStatusBadge({ status }: { status: RunStatus }) {
  const { t } = useTranslation();
  return <Badge label={t(`billing.runStatus.${status}`)} tone={runTone[status]} />;
}

/**
 * Runs one action at a time and keeps its error; returns the action's result or undefined on failure.
 * `busy` holds the key of the running action, so each button can show its own spinner.
 */
export function useAction() {
  const [busy, setBusy] = useState<string | null>(null);
  const [error, setError] = useState<unknown>(null);
  const run = async <T,>(key: string, action: () => Promise<T>): Promise<T | undefined> => {
    setBusy(key);
    setError(null);
    try {
      return await action();
    } catch (e) {
      setError(e);
      return undefined;
    } finally {
      setBusy(null);
    }
  };
  return { busy, error, setError, run };
}

/** Field error from a validation problem, e.g. `fieldError(error, 'title')`. */
export function fieldError(error: unknown, field: string): string | null {
  return error instanceof ApiError ? (error.fieldErrors[field] ?? null) : null;
}

/** Amount as input text (`1'600.00`); empty for no amount. */
export function amountText(value: number | null | undefined): string {
  return formatAmount(value);
}
