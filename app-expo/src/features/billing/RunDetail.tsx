import { useEffect } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { router } from 'expo-router';
import { useTranslation } from 'react-i18next';

import { ApiError } from '@/api/client';
import { downloadFile, openFile } from '@/api/files';
import { formatChf, formatDate, formatDateTime } from '@/lib/format';
import { useLoad } from '@/lib/useLoad';
import { Button, Card, EmptyState, ErrorBanner, KeyValue, Loading, Notice, Row, Screen, SectionTitle, colors, spacing, useConfirm } from '@/ui';

import { NO_DEFAULT_ACCOUNT, feesApi, invoicesApi, runsApi, type InvoiceRow, type Run } from './api';
import { DeliveryBadge, RunStatusBadge, StateBadge, useAction } from './common';
import { ReviewList } from './FeePreview';
import { quotaHint } from '../mail/api';

type Props = {
  runId: string;
  /** Result of the wizard, shown once after creating the run. */
  created?: number;
  skipped?: number;
  /** Drafts without e-mail address, shown once after creating the run. */
  missingEmail?: number;
  /** Poll interval while the run is being issued. */
  pollMs?: number;
};

/** A run with its drafts or invoices: check, "Freigeben und versenden", downloads (task 8.10). */
export function RunDetail({ runId, created, skipped, missingEmail, pollMs = 2000 }: Props) {
  const { t } = useTranslation();
  const confirm = useConfirm();
  const { data, error, reload, setData } = useLoad(() => runsApi.get(runId), [runId]);
  const action = useAction();
  const run = data?.run;
  const issuing = run?.status === 'ISSUING' && !run.issueError;

  // The issue job runs in the background: poll the run until it is done.
  useEffect(() => {
    if (!issuing) return;
    const timer = setTimeout(() => void reload(), pollMs);
    return () => clearTimeout(timer);
  }, [issuing, data, pollMs, reload]);

  // Cases "zu prüfen" for the run's parameters, as a warning before issuing (read-only preview).
  const draft = run?.status === 'DRAFT';
  const reviews = useLoad(
    () => (run && draft ? feesApi.preview(run.referenceDate, run.groupIds).then((p) => p.reviews) : Promise.resolve([])),
    [run?.id, draft],
  );
  const reviewCount = reviews.data?.length ?? 0;

  // Drafts with shipping by e-mail but without address: they go to print when issued. Reloads with the run's counts.
  const draftPrint = run?.draftPrint ?? 0;
  const missing = useLoad(
    () => (run && draft && draftPrint ? invoicesApi.list({ runId: run.id, missingEmail: true }) : Promise.resolve([] as InvoiceRow[])),
    [run?.id, draft, draftPrint, run?.draftEmails],
  );
  const missingRows = missing.data ?? [];

  if (!data || !run) {
    return <Screen>{error ? <ErrorBanner error={error} onRetry={reload} /> : <Loading />}</Screen>;
  }

  const issue = async () => {
    const warning =
      (reviewCount ? `\n\n${t('billing.run.issueReviewWarning', { count: reviewCount })}` : '') +
      (missingRows.length ? `\n\n${t('billing.run.issueMissingEmail', { count: missingRows.length })}` : '');
    const quota = await quotaHint(t, run.draftEmails ?? 0);
    const ok = await confirm(`${t('billing.run.issueConfirm', { count: run.drafts })}${warning}${quota ? `\n\n${quota}` : ''}`, {
      title: t('billing.run.issue'),
      confirmLabel: t('billing.run.issue'),
    });
    if (!ok) return;
    const started = await action.run('issue', () => runsApi.issue(run.id));
    if (started) setData({ ...data, run: started });
  };

  const removeRun = async () => {
    if (!(await confirm(t('billing.run.deleteConfirm', { title: run.title }), { danger: true, confirmLabel: t('common.delete') }))) return;
    const ok = await action.run('delete', () => runsApi.remove(run.id).then(() => true));
    if (ok) router.replace('/finance/runs');
  };

  const removeDraft = async (row: InvoiceRow) => {
    if (!(await confirm(t('billing.invoice.deleteDraftConfirm', { name: row.recipientName }), { danger: true, confirmLabel: t('common.delete') }))) return;
    const ok = await action.run(`delete-${row.id}`, () => invoicesApi.remove(row.id).then(() => true));
    if (ok) await reload();
  };

  const noAccount = action.error instanceof ApiError && action.error.properties.code === NO_DEFAULT_ACCOUNT;
  return (
    <Screen onRefresh={reload}>
      <Card>
        <Row justify="space-between">
          <Text style={styles.title}>{run.title}</Text>
          <RunStatusBadge status={run.status} />
        </Row>
        <KeyValue label={t('billing.preview.referenceDate')} value={formatDate(run.referenceDate)} />
        <KeyValue label={t('billing.invoice.invoiceDate')} value={formatDate(run.invoiceDate)} />
        <KeyValue label={t('billing.invoice.dueDate')} value={formatDate(run.dueDate)} />
        <KeyValue label={t('billing.run.drafts')} value={String(run.drafts)} />
        <KeyValue label={t('billing.run.issued')} value={String(run.issued)} />
        {run.issued ? <KeyValue label={t('billing.run.emails')} value={String(run.emails)} /> : null}
        {run.issued ? <KeyValue label={t('billing.run.print')} value={String(run.print)} /> : null}
        {run.failed ? <KeyValue label={t('billing.run.failed')} value={String(run.failed)} /> : null}
        <KeyValue label={t('billing.run.total')} value={formatChf(run.total)} />
        {run.issuedAt ? <KeyValue label={t('billing.run.issuedAt')} value={formatDateTime(run.issuedAt)} /> : null}
      </Card>

      {created !== undefined ? <Notice tone="success" text={t('billing.run.created', { count: created, skipped: skipped ?? 0 })} /> : null}
      {draft && missingEmail ? <Notice tone="warning" text={t('billing.run.missingEmailCreated', { count: missingEmail })} /> : null}

      {issuing ? <Progress run={run} /> : null}
      {run.issueError ? <Notice tone="warning" text={t('billing.run.issueError', { error: run.issueError })} /> : null}
      {run.failed ? <Notice tone="warning" text={t('billing.run.failedHint', { count: run.failed })} /> : null}

      {draft && reviewCount ? <ReviewList reviews={reviews.data ?? []} /> : null}

      <ErrorBanner error={action.error} />
      {noAccount ? (
        <Row>
          <Button label={t('billing.run.toClubSettings')} variant="secondary" onPress={() => router.push('/club')} />
        </Row>
      ) : null}

      {draft ? (
        <Card title={t('billing.run.issue')}>
          <Text style={styles.text}>{t('billing.run.issueHint')}</Text>
          {run.draftEmails !== undefined && run.draftPrint !== undefined ? (
            <Text style={styles.split} testID="run-shipping-split">
              {t('billing.run.shippingSplit', { email: run.draftEmails, post: run.draftPrint })}
            </Text>
          ) : null}
          {missingRows.length ? (
            <View style={styles.missing} testID="run-missing-email">
              <Text style={styles.missingTitle}>{t('billing.run.missingEmailList', { count: missingRows.length })}</Text>
              <Text style={styles.muted}>{t('billing.run.missingEmailListHint')}</Text>
              {missingRows.map((row) => (
                <Text key={row.id} style={styles.missingLink} accessibilityRole="link" onPress={() => router.push(`/finance/invoices/${row.id}`)}>
                  {row.recipientName}
                </Text>
              ))}
            </View>
          ) : null}
          <Row justify="flex-end">
            <Button label={t('billing.run.delete')} variant="danger" onPress={removeRun} loading={action.busy === 'delete'} disabled={run.issued > 0} />
            <Button label={t('billing.run.issue')} onPress={issue} loading={action.busy === 'issue'} disabled={!run.drafts} testID="run-issue" />
          </Row>
        </Card>
      ) : null}

      {run.issued && !issuing ? (
        <Card title={t('billing.run.downloads')}>
          <Row>
            <Button label={t('billing.run.pdfPrint')} variant="secondary" onPress={() => action.run('pdf', () => downloadFile(runsApi.pdfPath(run.id), 'Rechnungen-Post.pdf', { printOnly: true }))} loading={action.busy === 'pdf'} disabled={!run.print} />
            <Button label={t('billing.run.pdfAll')} variant="secondary" onPress={() => action.run('pdfAll', () => downloadFile(runsApi.pdfPath(run.id), 'Rechnungen-alle.pdf', { printOnly: false }))} loading={action.busy === 'pdfAll'} />
            <Button label={t('billing.run.zip')} variant="secondary" onPress={() => action.run('zip', () => downloadFile(runsApi.zipPath(run.id), 'Rechnungen.zip'))} loading={action.busy === 'zip'} />
          </Row>
        </Card>
      ) : null}

      <SectionTitle>{t('billing.run.invoices', { count: data.invoices.length })}</SectionTitle>
      {data.invoices.length === 0 ? <EmptyState text={t('billing.run.noInvoices')} /> : null}
      {data.invoices.map((row) => (
        <View key={row.id} style={styles.invoice} testID="run-invoice">
          <Row justify="space-between">
            <Text style={styles.recipient} accessibilityRole="link" onPress={() => router.push(`/finance/invoices/${row.id}`)}>
              {row.number ? `${row.number} · ${row.recipientName}` : row.recipientName}
            </Text>
            <Text style={styles.amount}>{formatChf(row.total)}</Text>
          </Row>
          <Row>
            <StateBadge state={row.state} />
            <DeliveryBadge status={row.deliveryStatus} expectedSendDate={row.expectedSendDate} />
          </Row>
          <Row>
            <Button
              label={row.state === 'DRAFT' ? t('billing.invoice.pdfPreview') : t('billing.invoice.pdf')}
              variant="secondary"
              compact
              onPress={() => action.run(`pdf-${row.id}`, () => openFile(invoicesApi.pdfPath(row.id), `${row.number ?? 'Entwurf'}.pdf`))}
              loading={action.busy === `pdf-${row.id}`}
              accessibilityLabel={`PDF ${row.recipientName}`}
            />
            <Button label={row.state === 'DRAFT' ? t('common.edit') : t('billing.invoice.open')} variant="secondary" compact onPress={() => router.push(`/finance/invoices/${row.id}`)} />
            {row.state === 'DRAFT' && draft ? (
              <Button label={t('common.delete')} variant="ghost" compact onPress={() => removeDraft(row)} loading={action.busy === `delete-${row.id}`} accessibilityLabel={`${t('common.delete')} ${row.recipientName}`} />
            ) : null}
          </Row>
        </View>
      ))}
    </Screen>
  );
}

function Progress({ run }: { run: Run }) {
  const { t } = useTranslation();
  const share = run.issueTotal ? Math.min(1, run.issueDone / run.issueTotal) : 0;
  return (
    <View style={styles.progress} accessibilityRole="progressbar" accessibilityValue={{ min: 0, max: run.issueTotal, now: run.issueDone }} testID="run-progress">
      <Text style={styles.text}>{t('billing.run.progress', { done: run.issueDone, total: run.issueTotal })}</Text>
      <View style={styles.bar}>
        <View style={[styles.fill, { width: `${Math.round(share * 100)}%` }]} />
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  title: { fontSize: 20, fontWeight: '700', color: colors.text, flexShrink: 1 },
  text: { fontSize: 14, color: colors.text },
  split: { fontSize: 15, fontWeight: '600', color: colors.text },
  muted: { fontSize: 13, color: colors.muted },
  missing: { gap: spacing.xs, borderTopWidth: StyleSheet.hairlineWidth, borderTopColor: colors.border, paddingTop: spacing.sm },
  missingTitle: { fontSize: 15, fontWeight: '700', color: colors.text },
  missingLink: { fontSize: 14, color: colors.primary, textDecorationLine: 'underline' },
  invoice: { backgroundColor: colors.surface, borderRadius: 10, borderWidth: 1, borderColor: colors.border, padding: spacing.md, gap: spacing.sm },
  recipient: { fontSize: 16, fontWeight: '600', color: colors.primary, flexShrink: 1 },
  amount: { fontSize: 15, fontWeight: '600', color: colors.text },
  progress: { gap: spacing.sm, backgroundColor: colors.selected, borderRadius: 10, padding: spacing.lg },
  bar: { height: 10, borderRadius: 5, backgroundColor: colors.surface, overflow: 'hidden' },
  fill: { height: 10, backgroundColor: colors.primary },
});
