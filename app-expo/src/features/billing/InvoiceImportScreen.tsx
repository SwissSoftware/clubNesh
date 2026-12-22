import { useMemo, useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import * as DocumentPicker from 'expo-document-picker';
import { router, Stack } from 'expo-router';
import { useTranslation } from 'react-i18next';

import { ApiError } from '@/api/client';
import { formatChf, formatDate } from '@/lib/format';
import { useLoad } from '@/lib/useLoad';
import { useReloadOnFocus } from '@/lib/useReloadOnFocus';
import { Badge, Button, Card, ChoiceChips, EmptyState, ErrorBanner, KeyValue, ListItem, Loading, Notice, Row, Screen, colors, spacing, useConfirm } from '@/ui';

import {
  IMPORT_ACTIONS,
  invoiceImportsApi,
  type ImportAction,
  type InvoiceImportLine,
  type InvoiceImportPreview,
  type InvoiceImportProtocol,
} from './api';
import { BillingGuard } from './common';

/** `/finance/invoices/import`: import the Clubdesk invoice export with preview (spec invoice-import). */
export default function InvoiceImportScreen() {
  const { t } = useTranslation();
  return (
    <>
      <Stack.Screen options={{ title: t('billing.import.title') }} />
      <BillingGuard>
        <ImportFlow />
      </BillingGuard>
    </>
  );
}

type LineFilter = 'ALL' | ImportAction | 'NO_MEMBER';

const actionTone: Record<ImportAction, 'neutral' | 'info' | 'success' | 'warning' | 'danger'> = {
  NEW: 'success',
  ALREADY_IMPORTED: 'neutral',
  CONFLICT: 'warning',
  SKIPPED: 'neutral',
  ERROR: 'danger',
};

function ImportFlow() {
  const { t } = useTranslation();
  const confirmDialog = useConfirm();
  const accounts = useLoad(() => invoiceImportsApi.accounts(), []);
  // An account added meanwhile in the club tab appears when coming back.
  useReloadOnFocus(accounts.reload);
  const [chosenAccount, setChosenAccount] = useState<string | null>(null);
  const [asset, setAsset] = useState<DocumentPicker.DocumentPickerAsset | null>(null);
  const [preview, setPreview] = useState<InvoiceImportPreview | null>(null);
  const [result, setResult] = useState<InvoiceImportProtocol | null>(null);
  const [error, setError] = useState<unknown>(null);
  const [busy, setBusy] = useState<'upload' | 'confirm' | 'discard' | null>(null);

  // The default account for invoices is preselected.
  const accountId = chosenAccount ?? accounts.data?.find((a) => a.isDefault)?.id ?? accounts.data?.[0]?.id ?? null;
  const fieldErrors = error instanceof ApiError ? error.fieldErrors : {};

  const run = async <T,>(key: 'upload' | 'confirm' | 'discard', action: () => Promise<T>): Promise<T | undefined> => {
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

  const pick = async () => {
    const picked = await DocumentPicker.getDocumentAsync({ copyToCacheDirectory: true, multiple: false });
    if (picked.canceled || !picked.assets?.[0]) return;
    setAsset(picked.assets[0]);
    setPreview(null);
    setError(null);
  };

  const upload = async () => {
    if (!asset) return;
    const next = await run('upload', () => invoiceImportsApi.upload(asset, accountId));
    if (next) setPreview(next);
  };

  const confirm = async () => {
    if (!preview) return;
    const ok = await confirmDialog(
      t('billing.import.confirmQuestion', { count: preview.newCount, total: formatChf(preview.openTotal) }),
      { title: t('billing.import.confirm'), confirmLabel: t('billing.import.confirm') },
    );
    if (!ok) return;
    const done = await run('confirm', () => invoiceImportsApi.confirm(preview.id));
    if (done) setResult(done);
  };

  const discard = async () => {
    if (!preview) return;
    const ok = await run('discard', () => invoiceImportsApi.discard(preview.id).then(() => true));
    if (ok) {
      setPreview(null);
      setAsset(null);
    }
  };

  const restart = () => {
    setAsset(null);
    setPreview(null);
    setResult(null);
    setError(null);
  };

  if (result) {
    return (
      <Screen>
        <Card title={t('billing.import.resultTitle')} testID="invoice-import-result">
          <Notice tone="success" text={t('billing.import.resultSummary', { count: result.newCount ?? 0, total: formatChf(result.openTotal ?? 0) })} />
          <KeyValue label={t('billing.import.counts.ALREADY_IMPORTED')} value={result.alreadyImported ?? 0} />
          <KeyValue label={t('billing.import.counts.noMember')} value={result.noMember ?? 0} />
        </Card>
        <Row>
          <Button label={t('billing.import.toInvoices')} onPress={() => router.push('/finance/invoices')} />
          <Button label={t('billing.import.toProtocol')} variant="secondary" onPress={() => router.push('/finance/invoices/imports')} />
          <Button label={t('billing.import.another')} variant="ghost" onPress={restart} testID="invoice-import-another" />
        </Row>
      </Screen>
    );
  }

  return (
    <Screen>
      <Notice text={t('billing.import.intro')} />
      <Row>
        <Button label={t('billing.import.toProtocol')} variant="ghost" compact onPress={() => router.push('/finance/invoices/imports')} />
      </Row>
      <Card title={t('billing.import.stepAccount')}>
        {accounts.loading && !accounts.data ? (
          <Loading />
        ) : accounts.error ? (
          <ErrorBanner error={accounts.error} onRetry={accounts.reload} />
        ) : !accounts.data?.length ? (
          <Notice tone="warning" text={t('billing.import.noAccounts')} />
        ) : (
          <ChoiceChips
            options={accounts.data.map((a) => ({ value: a.id, label: a.label }))}
            value={accountId}
            onChange={(id) => {
              setChosenAccount(id);
              setPreview(null);
            }}
            testID="invoice-import-account"
          />
        )}
        {fieldErrors.accountId ? <Text style={styles.error}>{fieldErrors.accountId}</Text> : null}
      </Card>

      <Card title={t('billing.import.stepFile')}>
        <Row>
          <Button label={asset ? t('billing.import.otherFile') : t('billing.import.pickFile')} variant="secondary" onPress={pick} testID="invoice-import-pick" />
          {asset ? <Text testID="invoice-import-file-name">{asset.name}</Text> : null}
        </Row>
        {fieldErrors.file ? <Text style={styles.error} testID="invoice-import-file-error">{fieldErrors.file}</Text> : null}
        {asset && !preview ? (
          <Button label={t('billing.import.showPreview')} onPress={upload} loading={busy === 'upload'} disabled={!accountId} testID="invoice-import-upload" />
        ) : null}
      </Card>

      <ErrorBanner error={error instanceof ApiError && Object.keys(error.fieldErrors).length ? null : error} />

      {preview ? (
        <PreviewCard preview={preview} onConfirm={confirm} onDiscard={discard} busy={busy} />
      ) : null}
    </Screen>
  );
}

function PreviewCard({
  preview,
  onConfirm,
  onDiscard,
  busy,
}: {
  preview: InvoiceImportPreview;
  onConfirm: () => void;
  onDiscard: () => void;
  busy: string | null;
}) {
  const { t } = useTranslation();
  const [filter, setFilter] = useState<LineFilter>('ALL');
  const lines = useMemo(
    () =>
      preview.lines.filter((l) =>
        filter === 'ALL' ? true : filter === 'NO_MEMBER' ? l.action === 'NEW' && l.noMember : l.action === filter,
      ),
    [preview.lines, filter],
  );
  const counts: Record<ImportAction, number> = {
    NEW: preview.newCount,
    ALREADY_IMPORTED: preview.alreadyImported,
    CONFLICT: preview.conflicts,
    SKIPPED: preview.skipped,
    ERROR: preview.errors,
  };
  const filterOptions = [
    { value: 'ALL' as LineFilter, label: `${t('common.all')} (${preview.rows})` },
    ...IMPORT_ACTIONS.map((a) => ({ value: a as LineFilter, label: `${t(`billing.import.counts.${a}`)} (${counts[a]})` })),
    { value: 'NO_MEMBER' as LineFilter, label: `${t('billing.import.counts.noMember')} (${preview.noMember})` },
  ];

  return (
    <>
      <Card title={t('billing.import.previewTitle')} testID="invoice-import-preview">
        <KeyValue label={t('billing.import.file')} value={preview.fileName} />
        <KeyValue label={t('billing.import.account')} value={`${preview.accountLabel} · ${preview.accountHolderName}`} />
        <KeyValue label={t('billing.import.counts.rows')} value={preview.rows} />
        {IMPORT_ACTIONS.map((a) => (
          <KeyValue key={a} label={t(`billing.import.counts.${a}`)} value={counts[a]} />
        ))}
        <KeyValue label={t('billing.import.counts.noMember')} value={preview.noMember} />
        <KeyValue label={t('billing.import.openTotal')} value={formatChf(preview.openTotal)} />
        <Text style={styles.hint}>{t('billing.import.compareHint')}</Text>
        <Row>
          <Button
            label={t('billing.import.confirmCount', { count: preview.newCount })}
            onPress={onConfirm}
            disabled={preview.newCount === 0}
            loading={busy === 'confirm'}
            testID="invoice-import-confirm"
          />
          <Button label={t('billing.import.discard')} variant="secondary" onPress={onDiscard} loading={busy === 'discard'} testID="invoice-import-discard" />
        </Row>
      </Card>
      <Card title={t('billing.import.rowsTitle')}>
        <ChoiceChips options={filterOptions} value={filter} onChange={setFilter} testID="invoice-import-filter" />
        {lines.length === 0 ? <EmptyState text={t('billing.import.noRows')} /> : null}
        {lines.map((l) => (
          <PreviewLine key={l.line} line={l} />
        ))}
      </Card>
    </>
  );
}

function PreviewLine({ line: l }: { line: InvoiceImportLine }) {
  const { t } = useTranslation();
  const subtitle = [
    l.title,
    l.dueDate ? t('billing.invoices.due', { date: formatDate(l.dueDate) }) : null,
    l.amount != null ? formatChf(l.amount) : null,
    l.openAmount != null && l.action === 'NEW' && l.target !== 'CANCELLED' ? t('billing.invoices.open', { amount: formatChf(l.openAmount) }) : null,
    l.sourceStatus,
  ]
    .filter(Boolean)
    .join(' · ');
  return (
    <View testID={`invoice-import-line-${l.line}`}>
      <ListItem
        title={`${l.number ?? '–'} · ${l.recipientName || '–'}`}
        subtitle={subtitle}
        right={
          <View style={styles.badges}>
            <Badge label={t(`billing.import.counts.${l.action}`)} tone={actionTone[l.action]} />
            {l.action === 'NEW' && l.noMember ? <Badge label={t('billing.import.noMemberBadge')} tone="warning" /> : null}
          </View>
        }
      />
      {l.messages.map((m) => (
        <Text key={m} style={styles.message}>
          {m}
        </Text>
      ))}
    </View>
  );
}

const styles = StyleSheet.create({
  error: { color: colors.danger },
  hint: { fontSize: 13, color: colors.muted },
  message: { fontSize: 13, color: colors.muted, paddingLeft: spacing.md, paddingBottom: spacing.xs },
  badges: { gap: spacing.xs, alignItems: 'flex-end' },
});
