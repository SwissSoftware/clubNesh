import { useState } from 'react';
import { Text } from 'react-native';
import { router, Stack, useLocalSearchParams } from 'expo-router';
import { useTranslation } from 'react-i18next';

import { ApiError } from '@/api/client';
import { formatAmount, formatChf, parseAmount, today } from '@/lib/format';
import { useLoad } from '@/lib/useLoad';
import { Button, Card, ChoiceChips, DateField, ErrorBanner, KeyValue, Notice, Row, Screen, TextField, colors } from '@/ui';

import { invoiceLabel, paymentsApi, type OpenItem, type Payment } from './api';
import { InvoicePicker } from './InvoicePicker';
import { RequireFinance } from './RequireFinance';

/** `/finance/payments/manual` (optional `?invoiceId=`): cash at the training or another payment entered by hand. */
export default function ManualPaymentScreen() {
  const { t } = useTranslation();
  return (
    <>
      <Stack.Screen options={{ title: t('payments.manual.title') }} />
      <RequireFinance>
        <ManualForm />
      </RequireFinance>
    </>
  );
}

const CASH = 'cash';

function ManualForm() {
  const { t } = useTranslation();
  const { invoiceId: preset } = useLocalSearchParams<{ invoiceId?: string }>();
  const accounts = useLoad(() => paymentsApi.accounts(), []);
  const presetItem = useLoad(
    async () => (preset ? ((await paymentsApi.openItems()).items.find((i) => i.invoiceId === preset) ?? null) : null),
    [preset],
  );
  const [picked, setPicked] = useState<OpenItem | null>(null);
  const [amount, setAmount] = useState<string | null>(null);
  const [date, setDate] = useState<string | null>(today());
  const [account, setAccount] = useState<string>(CASH);
  const [remark, setRemark] = useState('');
  const [error, setError] = useState<unknown>(null);
  const [busy, setBusy] = useState(false);
  const [saved, setSaved] = useState<{ payment: Payment; invoice: OpenItem } | null>(null);

  const invoice = picked ?? presetItem.data ?? null;
  const amountText = amount ?? (invoice ? formatAmount(invoice.openAmount) : '');
  const parsedAmount = parseAmount(amountText);
  const fieldErrors = error instanceof ApiError ? error.fieldErrors : {};

  const submit = async () => {
    if (!invoice || parsedAmount === null || !date) return;
    setBusy(true);
    setError(null);
    try {
      const payment = await paymentsApi.manual({
        invoiceId: invoice.invoiceId,
        bookingDate: date,
        amount: parsedAmount,
        accountId: account === CASH ? null : account,
        remark: remark.trim() || null,
      });
      setSaved({ payment, invoice });
    } catch (e) {
      setError(e);
    } finally {
      setBusy(false);
    }
  };

  if (saved) {
    return (
      <Screen>
        <Notice
          tone="success"
          text={t('payments.manual.saved', { amount: formatChf(saved.payment.amount), invoice: invoiceLabel(t, saved.invoice) })}
        />
        <Row>
          <Button label={t('payments.manual.toInvoice')} variant="secondary" onPress={() => router.push(`/finance/invoices/${saved.invoice.invoiceId}`)} />
          <Button
            label={t('payments.manual.another')}
            variant="ghost"
            onPress={() => {
              setSaved(null);
              setPicked(null);
              setAmount(null);
              setRemark('');
            }}
          />
        </Row>
      </Screen>
    );
  }

  return (
    <Screen>
      <Card title={t('payments.manual.invoice')}>
        {invoice ? (
          <>
            <KeyValue label={invoiceLabel(t, invoice)} value={formatChf(invoice.openAmount)} />
            {invoice.title ? <Text style={{ color: colors.muted }}>{invoice.title}</Text> : null}
            <Button compact variant="ghost" label={t('payments.manual.otherInvoice')} onPress={() => { setPicked(null); setAmount(null); presetItem.setData(null); }} />
          </>
        ) : (
          <InvoicePicker onSelect={(item) => { setPicked(item); setAmount(null); }} />
        )}
        {fieldErrors.invoiceId ? <Text style={{ color: colors.danger }}>{fieldErrors.invoiceId}</Text> : null}
      </Card>

      <Card>
        <TextField
          label={t('payments.manual.amount')}
          value={amountText}
          onChangeText={setAmount}
          keyboardType="decimal-pad"
          error={amountText && parsedAmount === null ? t('common.errors.invalidAmount') : fieldErrors.amount}
        />
        <DateField label={t('payments.manual.date')} value={date} onChange={setDate} error={fieldErrors.bookingDate} />
        <ChoiceChips
          label={t('payments.manual.account')}
          options={[{ value: CASH, label: t('payments.manual.cash') }, ...(accounts.data ?? []).map((a) => ({ value: a.id, label: a.label }))]}
          value={account}
          onChange={setAccount}
        />
        <TextField label={t('payments.manual.remark')} value={remark} onChangeText={setRemark} error={fieldErrors.remark} />
      </Card>

      <ErrorBanner error={error ?? accounts.error} />
      <Button
        label={t('payments.manual.submit')}
        onPress={submit}
        disabled={!invoice || parsedAmount === null || parsedAmount <= 0 || !date}
        loading={busy}
        testID="manual-submit"
      />
    </Screen>
  );
}
