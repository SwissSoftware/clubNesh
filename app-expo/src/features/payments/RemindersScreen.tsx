import { useState } from 'react';
import { Text, View } from 'react-native';
import { router, Stack, useLocalSearchParams } from 'expo-router';
import { useTranslation } from 'react-i18next';

import { downloadFile } from '@/api/files';
import { formatAmount, formatDate } from '@/lib/format';
import { useLoad } from '@/lib/useLoad';
import { Badge, Button, Card, EmptyState, ErrorBanner, ListItem, Loading, Notice, Screen, spacing } from '@/ui';

import { invoiceLabel, paymentsApi } from './api';
import { RequireFinance } from './RequireFinance';

/** `/finance/payments/reminders` (optional `?batchId=`): sent reminders with delivery state; PDF of a batch. */
export default function RemindersScreen() {
  const { t } = useTranslation();
  return (
    <>
      <Stack.Screen options={{ title: t('payments.reminders.title') }} />
      <RequireFinance>
        <Reminders />
      </RequireFinance>
    </>
  );
}

const DELIVERY_TONE = { EMAIL_QUEUED: 'info', EMAIL_SENT: 'success', EMAIL_FAILED: 'danger', PRINT: 'warning' } as const;

function Reminders() {
  const { t } = useTranslation();
  const { batchId } = useLocalSearchParams<{ batchId?: string }>();
  const { data, error, loading, reload } = useLoad(() => paymentsApi.reminders(batchId ? { batchId } : {}), [batchId]);
  const [downloadError, setDownloadError] = useState<unknown>(null);

  const download = async () => {
    if (!batchId) return;
    setDownloadError(null);
    try {
      await downloadFile(paymentsApi.reminderPdfPath(batchId), t('payments.reminders.pdfName'));
    } catch (e) {
      setDownloadError(e);
    }
  };

  const hasPrint = data?.some((r) => r.deliveryStatus === 'PRINT');

  return (
    <Screen onRefresh={reload} refreshing={loading}>
      {batchId ? <Notice text={t('payments.reminders.onlyBatch')} /> : null}
      {batchId && hasPrint ? <Button label={t('payments.reminders.downloadPdf')} onPress={download} /> : null}
      <ErrorBanner error={downloadError} />
      <ErrorBanner error={error} onRetry={reload} />
      {loading && !data ? <Loading /> : null}
      {data && data.length === 0 ? <EmptyState text={t('payments.reminders.empty')} /> : null}
      {data && data.length > 0 ? (
        <Card>
          {data.map((r) => (
            <ListItem
              key={r.id}
              title={invoiceLabel(t, r)}
              subtitle={[
                t(`payments.level.${r.level}`),
                formatDate(r.reminderDate),
                r.email,
                r.deliveryStatus === 'EMAIL_QUEUED' && r.expectedSendDate
                  ? t('billing.mailQuota.expected', { date: formatDate(r.expectedSendDate) })
                  : null,
                r.deliveryError,
              ]
                .filter(Boolean)
                .join(' · ')}
              onPress={() => router.push(`/finance/invoices/${r.invoiceId}`)}
              right={
                <View style={{ alignItems: 'flex-end', gap: spacing.xs }}>
                  <Text style={{ fontWeight: '600' }}>{formatAmount(r.openAmount)}</Text>
                  {r.deliveryStatus ? (
                    <Badge
                      tone={DELIVERY_TONE[r.deliveryStatus as keyof typeof DELIVERY_TONE] ?? 'neutral'}
                      label={t(`payments.delivery.${r.deliveryStatus}`, { defaultValue: r.deliveryStatus })}
                    />
                  ) : null}
                </View>
              }
            />
          ))}
        </Card>
      ) : null}
    </Screen>
  );
}
