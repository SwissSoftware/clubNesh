import { useState } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import { router, Stack } from 'expo-router';
import { useTranslation } from 'react-i18next';

import { downloadFile } from '@/api/files';
import { formatAmount, formatChf, formatDate } from '@/lib/format';
import { useLoad } from '@/lib/useLoad';
import {
  Badge,
  Button,
  Card,
  ChoiceChips,
  EmptyState,
  ErrorBanner,
  KeyValue,
  Loading,
  Notice,
  Row,
  Screen,
  SwitchRow,
  colors,
  spacing,
  useConfirm,
} from '@/ui';

import { quotaHint } from '../mail/api';
import { invoiceLabel, paymentsApi, type OpenItem, type ReminderResult } from './api';
import { RequireFinance } from './RequireFinance';

/** `/finance/payments/open-items`: open, partially paid and overdue invoices; send reminders for a selection. */
export default function OpenItemsScreen() {
  const { t } = useTranslation();
  return (
    <>
      <Stack.Screen options={{ title: t('payments.openItems.title') }} />
      <RequireFinance>
        <OpenItems />
      </RequireFinance>
    </>
  );
}

const ALL = 'all';
const STATE_TONE = { OPEN: 'info', PARTIAL: 'neutral', OVERDUE: 'danger' } as const;

function OpenItems() {
  const { t } = useTranslation();
  const confirm = useConfirm();
  const [runId, setRunId] = useState<string>(ALL);
  const [level, setLevel] = useState<string>(ALL);
  const [overdue, setOverdue] = useState(false);
  const runs = useLoad(() => paymentsApi.runs(), []);
  const { data, error, loading, reload } = useLoad(
    () => paymentsApi.openItems({ runId: runId === ALL ? null : runId, reminderLevel: level === ALL ? null : Number(level), overdue }),
    [runId, level, overdue],
  );
  const [selected, setSelected] = useState<string[]>([]);
  const [sending, setSending] = useState<1 | 2 | null>(null);
  const [sendError, setSendError] = useState<unknown>(null);
  const [result, setResult] = useState<ReminderResult | null>(null);
  const [downloadError, setDownloadError] = useState<unknown>(null);

  const items = data?.items ?? [];
  const visibleSelected = selected.filter((id) => items.some((i) => i.invoiceId === id));
  const toggle = (id: string) => setSelected(selected.includes(id) ? selected.filter((s) => s !== id) : [...selected, id]);

  const send = async (reminderLevel: 1 | 2) => {
    // Upper bound: recipients without e-mail go into the print PDF.
    const quota = await quotaHint(t, visibleSelected.length);
    const ok = await confirm(
      t(reminderLevel === 1 ? 'payments.openItems.confirmLevel1' : 'payments.openItems.confirmLevel2', { count: visibleSelected.length }) +
        (quota ? `\n\n${quota}` : ''),
      { confirmLabel: t('payments.openItems.send') },
    );
    if (!ok) return;
    setSending(reminderLevel);
    setSendError(null);
    try {
      setResult(await paymentsApi.sendReminders(visibleSelected, reminderLevel));
      setSelected([]);
      void reload();
    } catch (e) {
      setSendError(e);
    } finally {
      setSending(null);
    }
  };

  const downloadPdf = async (batchId: string) => {
    setDownloadError(null);
    try {
      await downloadFile(paymentsApi.reminderPdfPath(batchId), t('payments.reminders.pdfName'));
    } catch (e) {
      setDownloadError(e);
    }
  };

  return (
    <Screen onRefresh={reload} refreshing={loading}>
      <Card>
        {runs.data && runs.data.length > 0 ? (
          <ChoiceChips
            label={t('payments.openItems.run')}
            options={[{ value: ALL, label: t('common.all') }, ...runs.data.map((r) => ({ value: r.id, label: r.title }))]}
            value={runId}
            onChange={setRunId}
          />
        ) : null}
        <ChoiceChips
          label={t('payments.openItems.level')}
          options={[
            { value: ALL, label: t('common.all') },
            ...[0, 1, 2].map((l) => ({ value: String(l), label: t(`payments.level.${l}`) })),
          ]}
          value={level}
          onChange={setLevel}
          testID="filter-level"
        />
        <SwitchRow label={t('payments.openItems.overdueOnly')} value={overdue} onChange={setOverdue} testID="filter-overdue" />
      </Card>

      {result ? (
        <Card title={t('payments.openItems.resultTitle', { level: t(`payments.level.${result.level}`) })} testID="reminder-result">
          <KeyValue label={t('payments.openItems.emailed')} value={result.emailed} />
          <KeyValue label={t('payments.openItems.print')} value={result.print} />
          {result.skipped.length > 0 ? (
            <>
              <Text style={{ fontWeight: '600' }}>{t('payments.openItems.skipped', { count: result.skipped.length })}</Text>
              {result.skipped.map((s) => (
                <Text key={s.invoiceId} style={{ color: colors.muted }}>
                  {invoiceLabel(t, s) || s.invoiceId}: {t(`payments.skip.${s.reason}`)}
                </Text>
              ))}
            </>
          ) : null}
          <Row>
            {result.print > 0 ? (
              <Button label={t('payments.reminders.downloadPdf')} onPress={() => downloadPdf(result.batchId)} testID="download-pdf" />
            ) : null}
            <Button
              variant="secondary"
              label={t('payments.openItems.showBatch')}
              onPress={() => router.push(`/finance/payments/reminders?batchId=${result.batchId}`)}
            />
          </Row>
          <ErrorBanner error={downloadError} />
        </Card>
      ) : null}

      <ErrorBanner error={error} onRetry={reload} />
      {loading && !data ? <Loading /> : null}

      {data ? (
        <Notice text={t('payments.openItems.total', { count: data.count, total: formatChf(data.totalOpen) })} />
      ) : null}
      {data && items.length === 0 ? <EmptyState text={t('payments.openItems.empty')} /> : null}

      {items.length > 0 ? (
        <>
          <Row>
            <Button
              compact
              variant="ghost"
              label={visibleSelected.length === items.length ? t('payments.openItems.selectNone') : t('payments.openItems.selectAll')}
              onPress={() => setSelected(visibleSelected.length === items.length ? [] : items.map((i) => i.invoiceId))}
              testID="select-all"
            />
            <Text style={{ color: colors.muted }}>{t('payments.openItems.selected', { count: visibleSelected.length })}</Text>
          </Row>
          <Card>
            {items.map((item) => (
              <SelectableItem key={item.invoiceId} item={item} selected={visibleSelected.includes(item.invoiceId)} onToggle={() => toggle(item.invoiceId)} />
            ))}
          </Card>
          <ErrorBanner error={sendError} />
          <Row>
            <Button
              label={t('payments.openItems.sendLevel1')}
              disabled={visibleSelected.length === 0}
              loading={sending === 1}
              onPress={() => send(1)}
              testID="send-level-1"
            />
            <Button
              variant="secondary"
              label={t('payments.openItems.sendLevel2')}
              disabled={visibleSelected.length === 0}
              loading={sending === 2}
              onPress={() => send(2)}
              testID="send-level-2"
            />
          </Row>
        </>
      ) : null}
    </Screen>
  );
}

function SelectableItem({ item, selected, onToggle }: { item: OpenItem; selected: boolean; onToggle: () => void }) {
  const { t } = useTranslation();
  const label = invoiceLabel(t, item);
  return (
    <View style={styles.item}>
      <Pressable
        accessibilityRole="checkbox"
        aria-checked={selected}
        accessibilityLabel={t('payments.openItems.select', { invoice: label })}
        onPress={onToggle}
        style={[styles.box, selected && styles.boxSelected]}
        testID={`select-${item.invoiceId}`}
      >
        <Text style={styles.check}>{selected ? '✓' : ''}</Text>
      </Pressable>
      <Pressable style={styles.text} onPress={() => router.push(`/finance/invoices/${item.invoiceId}`)} accessibilityRole="link">
        <Text style={styles.title}>{label}</Text>
        <Text style={styles.subtitle}>
          {[
            item.title,
            // A run's invoices usually carry the run title; show it only when it adds something.
            item.runTitle !== item.title ? item.runTitle : null,
            item.dueDate ? t('payments.openItems.due', { date: formatDate(item.dueDate) }) : null,
            item.daysOverdue > 0 ? t('payments.openItems.daysOverdue', { count: item.daysOverdue }) : null,
            item.reminderLevel > 0
              ? t('payments.openItems.lastReminder', { level: t(`payments.level.${item.reminderLevel}`), date: formatDate(item.lastReminderDate) })
              : null,
          ]
            .filter(Boolean)
            .join(' · ')}
        </Text>
      </Pressable>
      <View style={styles.right}>
        <Text style={styles.amount}>{formatAmount(item.openAmount)}</Text>
        <Badge tone={STATE_TONE[item.state]} label={t(`payments.itemState.${item.state}`)} />
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  item: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.md,
    minHeight: 56,
    paddingVertical: spacing.sm,
    borderBottomWidth: StyleSheet.hairlineWidth,
    borderBottomColor: colors.border,
  },
  box: {
    width: 44,
    height: 44,
    borderRadius: 8,
    borderWidth: 2,
    borderColor: colors.border,
    alignItems: 'center',
    justifyContent: 'center',
  },
  boxSelected: { backgroundColor: colors.primary, borderColor: colors.primary },
  check: { color: colors.primaryText, fontSize: 20, fontWeight: '700' },
  text: { flex: 1, gap: 2 },
  title: { fontSize: 16, color: colors.text },
  subtitle: { fontSize: 13, color: colors.muted },
  right: { alignItems: 'flex-end', gap: spacing.xs },
  amount: { fontWeight: '600', color: colors.text },
});
