import { useState } from 'react';
import { Text } from 'react-native';
import { router, Stack } from 'expo-router';
import { useTranslation } from 'react-i18next';

import { formatDateTime } from '@/lib/format';
import { useLoad } from '@/lib/useLoad';
import { Badge, Button, Card, EmptyState, ErrorBanner, Loading, Row, Screen, colors, useConfirm } from '@/ui';

import { paymentsApi, type ImportLog } from './api';
import { RequireFinance } from './RequireFinance';

/** `/finance/payments/imports`: import logs, newest first, with undo. */
export default function ImportLogsScreen() {
  const { t } = useTranslation();
  return (
    <>
      <Stack.Screen options={{ title: t('payments.imports.title') }} />
      <RequireFinance>
        <Logs />
      </RequireFinance>
    </>
  );
}

function Logs() {
  const { t } = useTranslation();
  const confirm = useConfirm();
  const { data, error, loading, reload, setData } = useLoad(() => paymentsApi.importLogs(), []);
  const [busy, setBusy] = useState<string | null>(null);
  const [actionError, setActionError] = useState<unknown>(null);

  const undo = async (log: ImportLog) => {
    const ok = await confirm(t('payments.imports.undoConfirm', { file: log.fileName, count: log.newCount }), {
      title: t('payments.imports.undo'),
      confirmLabel: t('payments.imports.undo'),
      danger: true,
    });
    if (!ok) return;
    setBusy(log.id);
    setActionError(null);
    try {
      const updated = await paymentsApi.undoImport(log.id);
      setData((data ?? []).map((l) => (l.id === updated.id ? updated : l)));
    } catch (e) {
      setActionError(e);
    } finally {
      setBusy(null);
    }
  };

  return (
    <Screen onRefresh={reload} refreshing={loading}>
      <ErrorBanner error={error} onRetry={reload} />
      <ErrorBanner error={actionError} />
      {loading && !data ? <Loading /> : null}
      {data && data.length === 0 ? <EmptyState text={t('payments.imports.empty')} /> : null}
      {data?.map((log) => (
        <Card key={log.id} testID={`import-log-${log.id}`}>
          <Row justify="space-between">
            <Text style={{ fontWeight: '600', flexShrink: 1 }}>{log.fileName || t(`payments.format.${log.format}`)}</Text>
            {log.undoneAt ? <Badge tone="danger" label={t('payments.imports.undone')} /> : <Badge label={t(`payments.format.${log.format}`)} />}
          </Row>
          <Text style={{ color: colors.muted }}>
            {[formatDateTime(log.createdAt), log.userEmail, log.accountLabel].filter(Boolean).join(' · ')}
          </Text>
          <Text>
            {t('payments.imports.counts', {
              added: log.newCount,
              duplicates: log.duplicateCount,
              assigned: log.assignedCount,
              review: log.reviewCount,
              payouts: log.payoutCount,
            })}
          </Text>
          {log.undoneAt ? (
            <Text style={{ color: colors.muted }}>{t('payments.imports.undoneAt', { date: formatDateTime(log.undoneAt) })}</Text>
          ) : (
            <Row>
              <Button
                compact
                variant="secondary"
                label={t('payments.imports.showPayments')}
                onPress={() => router.push(`/finance/payments/list?importId=${log.id}`)}
              />
              <Button
                compact
                variant="danger"
                label={t('payments.imports.undo')}
                loading={busy === log.id}
                onPress={() => undo(log)}
                testID={`undo-${log.id}`}
              />
            </Row>
          )}
        </Card>
      ))}
    </Screen>
  );
}
