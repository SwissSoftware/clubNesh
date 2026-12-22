import { useState } from 'react';
import { Text } from 'react-native';
import { router, Stack } from 'expo-router';
import { useTranslation } from 'react-i18next';

import { formatChf, formatDateTime } from '@/lib/format';
import { useLoad } from '@/lib/useLoad';
import { Badge, Button, Card, EmptyState, ErrorBanner, Loading, Row, Screen, colors, useConfirm } from '@/ui';

import { invoiceImportsApi, type InvoiceImportProtocol } from './api';
import { BillingGuard } from './common';

/** `/finance/invoices/imports`: protocol of the Clubdesk invoice imports, newest first, with undo (spec invoice-import). */
export default function InvoiceImportLogsScreen() {
  const { t } = useTranslation();
  return (
    <>
      <Stack.Screen options={{ title: t('billing.import.protocolTitle') }} />
      <BillingGuard>
        <Logs />
      </BillingGuard>
    </>
  );
}

function Logs() {
  const { t } = useTranslation();
  const confirm = useConfirm();
  const { data, error, loading, reload, setData } = useLoad(() => invoiceImportsApi.protocols(), []);
  const [busy, setBusy] = useState<string | null>(null);
  const [actionError, setActionError] = useState<unknown>(null);

  const undo = async (log: InvoiceImportProtocol) => {
    const ok = await confirm(t('billing.import.undoConfirm', { file: log.fileName, count: log.newCount ?? 0 }), {
      title: t('billing.import.undo'),
      confirmLabel: t('billing.import.undo'),
      danger: true,
    });
    if (!ok) return;
    setBusy(log.id);
    setActionError(null);
    try {
      const updated = await invoiceImportsApi.undo(log.id);
      setData((data ?? []).map((l) => (l.id === updated.id ? updated : l)));
    } catch (e) {
      // A refused undo names the invoices with payments or reminders in its message.
      setActionError(e);
    } finally {
      setBusy(null);
    }
  };

  return (
    <Screen
      onRefresh={reload}
      refreshing={loading}
      actions={<Button label={t('billing.import.action')} variant="secondary" onPress={() => router.push('/finance/invoices/import')} />}
    >
      <ErrorBanner error={error} onRetry={reload} />
      <ErrorBanner error={actionError} />
      {loading && !data ? <Loading /> : null}
      {data && data.length === 0 ? <EmptyState text={t('billing.import.protocolEmpty')} /> : null}
      {data?.map((log) => (
        <Card key={log.id} testID={`invoice-import-log-${log.id}`}>
          <Row justify="space-between">
            <Text style={{ fontWeight: '600', flexShrink: 1 }}>{log.fileName}</Text>
            {log.status === 'UNDONE' ? <Badge tone="danger" label={t('billing.import.undone')} /> : <Badge label={t('billing.import.badge')} tone="info" />}
          </Row>
          <Text style={{ color: colors.muted }}>
            {[formatDateTime(log.confirmedAt ?? log.createdAt), log.userEmail, log.accountLabel].filter(Boolean).join(' · ')}
          </Text>
          <Text>
            {t('billing.import.protocolCounts', {
              count: log.newCount ?? 0,
              already: log.alreadyImported ?? 0,
              conflicts: log.conflicts ?? 0,
              skipped: log.skipped ?? 0,
              errors: log.errors ?? 0,
              noMember: log.noMember ?? 0,
              total: formatChf(log.openTotal ?? 0),
            })}
          </Text>
          {log.status === 'UNDONE' ? (
            <Text style={{ color: colors.muted }}>{t('billing.import.undoneAt', { date: formatDateTime(log.undoneAt) })}</Text>
          ) : (
            <Row>
              <Button compact variant="danger" label={t('billing.import.undo')} loading={busy === log.id} onPress={() => undo(log)} testID={`invoice-import-undo-${log.id}`} />
            </Row>
          )}
        </Card>
      ))}
    </Screen>
  );
}
