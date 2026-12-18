import { useState } from 'react';
import { Text, View } from 'react-native';
import { router, Stack, useLocalSearchParams } from 'expo-router';
import { useTranslation } from 'react-i18next';

import { ApiError } from '@/api/client';
import { formatAmount, formatChf, formatDate, formatDateTime, parseAmount } from '@/lib/format';
import { useLoad } from '@/lib/useLoad';
import {
  Badge,
  Button,
  Card,
  EmptyState,
  ErrorBanner,
  KeyValue,
  ListItem,
  Loading,
  Notice,
  Row,
  Screen,
  TextField,
  colors,
  spacing,
  useConfirm,
} from '@/ui';

import { invoiceLabel, paymentsApi, type Payment, type Suggestion } from './api';
import { InvoicePicker } from './InvoicePicker';
import { PaymentStateBadge } from './PaymentRow';
import { RequireFinance } from './RequireFinance';

/** `/finance/payments/[id]`: payment data, allocations, suggestions, manual allocation and settling. */
export default function PaymentDetailScreen() {
  const { t } = useTranslation();
  const { id } = useLocalSearchParams<{ id: string }>();
  return (
    <>
      <Stack.Screen options={{ title: t('payments.payment.title') }} />
      <RequireFinance>
        <Detail id={id} />
      </RequireFinance>
    </>
  );
}

type Draft = { invoiceId: string; label: string; openAmount: number; amount: string };

const round = (n: number) => Math.round(n * 100) / 100;

function Detail({ id }: { id: string }) {
  const { t } = useTranslation();
  const confirm = useConfirm();
  const payment = useLoad(() => paymentsApi.get(id), [id]);
  const suggestions = useLoad(() => paymentsApi.suggestions(id), [id]);
  const [drafts, setDrafts] = useState<Draft[]>([]);
  const [reason, setReason] = useState('');
  const [busy, setBusy] = useState<string | null>(null);
  const [error, setError] = useState<unknown>(null);

  const p = payment.data;
  if (!p) {
    return (
      <Screen>
        <ErrorBanner error={payment.error} onRetry={payment.reload} />
        {payment.loading ? <Loading /> : null}
      </Screen>
    );
  }

  const open = p.kind === 'PAYMENT' && !p.settledAt && Number(p.remainder) > 0;
  const fieldErrors = error instanceof ApiError ? error.fieldErrors : {};

  const run = async (key: string, action: () => Promise<Payment>) => {
    setBusy(key);
    setError(null);
    try {
      payment.setData(await action());
      void suggestions.reload();
      return true;
    } catch (e) {
      setError(e);
      return false;
    } finally {
      setBusy(null);
    }
  };

  const remainingForDrafts = (except?: string) =>
    round(Number(p.remainder) - drafts.filter((d) => d.invoiceId !== except).reduce((s, d) => s + (parseAmount(d.amount) ?? 0), 0));

  const addDraft = (item: { invoiceId: string; number: number | null; recipientName: string | null; openAmount: number }) => {
    if (drafts.some((d) => d.invoiceId === item.invoiceId)) return;
    const amount = Math.max(0, Math.min(Number(item.openAmount), remainingForDrafts()));
    setDrafts([...drafts, { invoiceId: item.invoiceId, label: invoiceLabel(t, item), openAmount: Number(item.openAmount), amount: formatAmount(amount) }]);
  };

  const draftAmounts = drafts.map((d) => parseAmount(d.amount));
  const draftsValid = drafts.length > 0 && draftAmounts.every((a) => a !== null && a > 0) && remainingForDrafts() >= 0;

  const saveDrafts = async () => {
    const ok = await run('drafts', () =>
      paymentsApi.allocate(p.id, drafts.map((d, i) => ({ invoiceId: d.invoiceId, amount: draftAmounts[i] }))),
    );
    if (ok) setDrafts([]);
  };

  const allocateSuggestion = (s: Suggestion) =>
    run(`suggest-${s.invoiceId}`, () => paymentsApi.allocate(p.id, [{ invoiceId: s.invoiceId, amount: null }]));

  const unallocate = async (invoiceId: string, label: string) => {
    const ok = await confirm(t('payments.payment.unallocateConfirm', { invoice: label }), {
      confirmLabel: t('payments.payment.unallocate'),
      danger: true,
    });
    if (ok) await run(`unallocate-${invoiceId}`, () => paymentsApi.unallocate(p.id, invoiceId));
  };

  const settle = async () => {
    if (await run('settle', () => paymentsApi.settle(p.id, reason))) setReason('');
  };

  return (
    <Screen onRefresh={payment.reload} refreshing={payment.loading}>
      <Card>
        <Row justify="space-between">
          <Text style={{ fontSize: 22, fontWeight: '700' }}>{formatChf(p.amount)}</Text>
          <PaymentStateBadge payment={p} />
        </Row>
        <KeyValue label={t('payments.payment.date')} value={formatDate(p.bookingDate)} />
        <KeyValue label={t('payments.payment.payer')} value={p.payerName || '–'} />
        {p.payerAddress ? <KeyValue label={t('payments.payment.address')} value={p.payerAddress} /> : null}
        {p.phone ? <KeyValue label={t('payments.payment.phone')} value={p.phone} /> : null}
        {p.email ? <KeyValue label={t('payments.payment.email')} value={p.email} /> : null}
        <KeyValue label={t('payments.payment.reference')} value={p.reference || '–'} />
        {p.message ? <KeyValue label={t('payments.payment.message')} value={p.message} /> : null}
        {p.fee != null && Number(p.fee) !== 0 ? <KeyValue label={t('payments.payment.fee')} value={formatChf(p.fee)} /> : null}
        <KeyValue
          label={t('payments.payment.source')}
          value={[t(`payments.source.${p.source}`, { defaultValue: p.source }), p.method, p.accountLabel].filter(Boolean).join(' · ')}
        />
        <KeyValue label={t('payments.payment.allocated')} value={formatChf(p.allocated)} />
        <KeyValue label={t('payments.payment.remainder')} value={formatChf(p.remainder)} />
        {p.reviewReason ? <Notice tone="warning" text={t(`payments.reviewReasonHint.${p.reviewReason}`)} /> : null}
        {p.kind === 'COLLECTIVE_PAYOUT' ? <Notice text={t('payments.payment.payoutHint')} /> : null}
      </Card>

      <ErrorBanner error={error} />

      <Card title={t('payments.payment.allocations')}>
        {p.allocations.length === 0 ? <EmptyState text={t('payments.payment.noAllocations')} /> : null}
        {p.allocations.map((a) => {
          const label = invoiceLabel(t, { number: a.invoiceNumber, recipientName: a.recipientName });
          return (
            <View key={a.id} style={{ gap: spacing.xs }}>
              <ListItem
                title={label}
                subtitle={[a.title, a.automatic ? t('payments.payment.automatic') : t('payments.payment.manualAllocation')].filter(Boolean).join(' · ')}
                right={<Text style={{ fontWeight: '600' }}>{formatAmount(a.amount)}</Text>}
                onPress={() => router.push(`/finance/invoices/${a.invoiceId}`)}
              />
              <Row justify="flex-end">
                <Button
                  compact
                  variant="ghost"
                  label={t('payments.payment.unallocate')}
                  loading={busy === `unallocate-${a.invoiceId}`}
                  onPress={() => unallocate(a.invoiceId, label)}
                  testID={`unallocate-${a.invoiceId}`}
                />
              </Row>
            </View>
          );
        })}
      </Card>

      {open ? (
        <Card title={t('payments.payment.suggestions')}>
          <ErrorBanner error={suggestions.error} onRetry={suggestions.reload} />
          {suggestions.loading && !suggestions.data ? <Loading /> : null}
          {suggestions.data?.length === 0 ? <EmptyState text={t('payments.payment.noSuggestions')} /> : null}
          {suggestions.data?.map((s) => (
            <View key={s.invoiceId} style={{ gap: spacing.xs, paddingVertical: spacing.xs }} testID={`suggestion-${s.invoiceId}`}>
              <Row justify="space-between">
                <Text style={{ fontWeight: '600', flexShrink: 1 }}>{invoiceLabel(t, s)}</Text>
                <Badge tone="info" label={t('payments.payment.score', { score: s.score.toFixed(1) })} />
              </Row>
              <Text style={{ color: colors.muted }}>
                {[s.title, t('payments.payment.openAmount', { amount: formatAmount(s.openAmount) })].filter(Boolean).join(' · ')}
              </Text>
              <Row>
                {s.reasons.map((r) => (
                  <Badge key={r} label={t(`payments.suggestionReason.${r}`)} />
                ))}
              </Row>
              <Row>
                <Button
                  compact
                  label={t('payments.payment.allocate')}
                  loading={busy === `suggest-${s.invoiceId}`}
                  onPress={() => allocateSuggestion(s)}
                  testID={`allocate-${s.invoiceId}`}
                />
                <Button compact variant="secondary" label={t('payments.payment.addToSplit')} onPress={() => addDraft(s)} />
              </Row>
            </View>
          ))}
        </Card>
      ) : null}

      {open ? (
        <Card title={t('payments.payment.manualTitle')}>
          <Text style={{ color: colors.muted }}>{t('payments.payment.manualHint')}</Text>
          <InvoicePicker onSelect={addDraft} exclude={drafts.map((d) => d.invoiceId)} />
          {drafts.map((d, i) => (
            <View key={d.invoiceId} style={{ gap: spacing.xs }}>
              <Text style={{ fontWeight: '600' }}>{d.label}</Text>
              <Row>
                <View style={{ flexGrow: 1, minWidth: 140 }}>
                  <TextField
                    label={t('payments.payment.amountFor', { invoice: d.label })}
                    hint={t('payments.payment.openAmount', { amount: formatAmount(d.openAmount) })}
                    value={d.amount}
                    onChangeText={(amount) => setDrafts(drafts.map((x) => (x.invoiceId === d.invoiceId ? { ...x, amount } : x)))}
                    error={draftAmounts[i] === null ? t('common.errors.invalidAmount') : null}
                    keyboardType="decimal-pad"
                  />
                </View>
                <Button compact variant="ghost" label={t('common.delete')} onPress={() => setDrafts(drafts.filter((x) => x.invoiceId !== d.invoiceId))} />
              </Row>
            </View>
          ))}
          {drafts.length > 0 ? (
            <>
              <Text style={{ color: remainingForDrafts() < 0 ? colors.danger : colors.muted }}>
                {t('payments.payment.rest', { amount: formatAmount(remainingForDrafts()) })}
              </Text>
              {fieldErrors.amount ? <Text style={{ color: colors.danger }}>{fieldErrors.amount}</Text> : null}
              <Button
                label={t('payments.payment.saveAllocations')}
                onPress={saveDrafts}
                disabled={!draftsValid}
                loading={busy === 'drafts'}
                testID="save-allocations"
              />
            </>
          ) : null}
        </Card>
      ) : null}

      {p.kind === 'PAYMENT' ? (
        <Card title={t('payments.payment.settleTitle')}>
          {p.settledAt ? (
            <>
              <KeyValue label={t('payments.payment.settledReason')} value={p.settledReason ?? ''} />
              <KeyValue label={t('payments.payment.settledAt')} value={formatDateTime(p.settledAt)} />
              <Button
                variant="secondary"
                label={t('payments.payment.unsettle')}
                loading={busy === 'unsettle'}
                onPress={() => run('unsettle', () => paymentsApi.unsettle(p.id))}
                testID="unsettle"
              />
            </>
          ) : open ? (
            <>
              <Text style={{ color: colors.muted }}>{t('payments.payment.settleHint')}</Text>
              <TextField
                label={t('payments.payment.settleReason')}
                value={reason}
                onChangeText={setReason}
                error={fieldErrors.reason}
              />
              <Button
                variant="secondary"
                label={t('payments.payment.settle')}
                disabled={!reason.trim()}
                loading={busy === 'settle'}
                onPress={settle}
                testID="settle"
              />
            </>
          ) : (
            <Text style={{ color: colors.muted }}>{t('payments.payment.nothingToSettle')}</Text>
          )}
        </Card>
      ) : null}
    </Screen>
  );
}
