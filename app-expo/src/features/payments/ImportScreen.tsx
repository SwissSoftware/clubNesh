import { useState } from 'react';
import { Text } from 'react-native';
import * as DocumentPicker from 'expo-document-picker';
import { router, Stack } from 'expo-router';
import { useTranslation } from 'react-i18next';

import { ApiError } from '@/api/client';
import { formatAmount, formatDate } from '@/lib/format';
import { useLoad } from '@/lib/useLoad';
import { useReloadOnFocus } from '@/lib/useReloadOnFocus';
import { Button, Card, ChoiceChips, ErrorBanner, KeyValue, ListItem, Loading, Notice, Row, Screen, colors } from '@/ui';

import { IMPORT_FORMATS, paymentsApi, type CsvPreview, type ImportFormat, type ImportResult, type Mapping } from './api';
import { MappingEditor } from './MappingEditor';
import { RequireFinance } from './RequireFinance';

/** `/finance/payments/import`: format, account, file, (bank CSV) column mapping, then the result. */
export default function ImportScreen() {
  const { t } = useTranslation();
  return (
    <>
      <Stack.Screen options={{ title: t('payments.import.title') }} />
      <RequireFinance>
        <ImportFlow />
      </RequireFinance>
    </>
  );
}

const FORMAT_LABEL: Record<ImportFormat, string> = {
  CAMT: 'payments.format.CAMT',
  BANK_CSV: 'payments.format.BANK_CSV',
  RAISENOW: 'payments.format.RAISENOW',
  PAYPAL: 'payments.format.PAYPAL',
};

function ImportFlow() {
  const { t } = useTranslation();
  const accounts = useLoad(() => paymentsApi.accounts(), []);
  // An account added meanwhile in the club tab appears when coming back.
  useReloadOnFocus(accounts.reload);
  const [format, setFormat] = useState<ImportFormat | null>(null);
  const [chosenAccount, setChosenAccount] = useState<string | null>(null);
  const [asset, setAsset] = useState<DocumentPicker.DocumentPickerAsset | null>(null);
  const [preview, setPreview] = useState<CsvPreview | null>(null);
  const [mapping, setMapping] = useState<Mapping | null>(null);
  const [result, setResult] = useState<ImportResult | null>(null);
  const [error, setError] = useState<unknown>(null);
  const [busy, setBusy] = useState<'preview' | 'import' | null>(null);

  const isCsv = format !== null && format !== 'CAMT';
  const defaultAccount = accounts.data?.find((a) => a.isDefault)?.id ?? accounts.data?.[0]?.id ?? null;
  // Bank CSV needs an account; RaiseNow/PayPal may have none; camt finds it through the IBAN.
  const accountId = !isCsv ? null : chosenAccount === '' ? null : (chosenAccount ?? (format === 'BANK_CSV' ? defaultAccount : null));
  const fieldErrors = error instanceof ApiError ? error.fieldErrors : {};

  const reset = () => {
    setAsset(null);
    setPreview(null);
    setMapping(null);
    setResult(null);
    setError(null);
  };

  const loadPreview = async (file: DocumentPicker.DocumentPickerAsset, account: string, withMapping: Mapping | null) => {
    setBusy('preview');
    setError(null);
    try {
      const next = await paymentsApi.preview(file, account, withMapping);
      setPreview(next);
      setMapping(next.mapping);
    } catch (e) {
      setError(e);
    } finally {
      setBusy(null);
    }
  };

  const pick = async () => {
    const picked = await DocumentPicker.getDocumentAsync({ copyToCacheDirectory: true, multiple: false });
    if (picked.canceled || !picked.assets?.[0]) return;
    const file = picked.assets[0];
    setAsset(file);
    setPreview(null);
    setMapping(null);
    setError(null);
    if (format === 'BANK_CSV' && accountId) await loadPreview(file, accountId, null);
  };

  const submit = async () => {
    if (!format || !asset) return;
    setBusy('import');
    setError(null);
    try {
      setResult(await paymentsApi.importFile(asset, format, accountId, format === 'BANK_CSV' ? mapping : null));
    } catch (e) {
      setError(e);
    } finally {
      setBusy(null);
    }
  };

  if (result) {
    return (
      <Screen>
        <ImportResultCard result={result} />
        <Row>
          {result.reviewCount > 0 ? (
            <Button
              label={t('payments.import.showReview')}
              onPress={() => router.push(`/finance/payments/list?review=1&importId=${result.importId}`)}
            />
          ) : null}
          <Button label={t('payments.import.showLogs')} variant="secondary" onPress={() => router.push('/finance/payments/imports')} />
          <Button label={t('payments.import.another')} variant="ghost" onPress={reset} testID="import-another" />
        </Row>
      </Screen>
    );
  }

  const canImport = !!format && !!asset && (format !== 'BANK_CSV' || (!!accountId && !!mapping));

  return (
    <Screen>
      <Card title={t('payments.import.stepFormat')}>
        <ChoiceChips
          options={IMPORT_FORMATS.map((f) => ({ value: f, label: t(FORMAT_LABEL[f]) }))}
          value={format}
          onChange={(f) => {
            setFormat(f);
            setChosenAccount(null);
            reset();
          }}
          testID="import-format"
        />
        {format ? <Text style={{ color: colors.muted }}>{t(`payments.formatHint.${format}`)}</Text> : null}
        {fieldErrors.format ? <Text style={{ color: colors.danger }}>{fieldErrors.format}</Text> : null}
      </Card>

      {format ? (
        <Card title={t('payments.import.stepAccount')}>
          {format === 'CAMT' ? (
            <Notice text={t('payments.import.accountFromIban')} />
          ) : accounts.loading && !accounts.data ? (
            <Loading />
          ) : accounts.error ? (
            <ErrorBanner error={accounts.error} onRetry={accounts.reload} />
          ) : !accounts.data?.length ? (
            <Notice tone="warning" text={t('payments.import.noAccounts')} />
          ) : (
            <ChoiceChips
              options={[
                ...(format === 'BANK_CSV' ? [] : [{ value: '', label: t('payments.import.withoutAccount') }]),
                ...accounts.data.map((a) => ({ value: a.id, label: a.label })),
              ]}
              value={accountId ?? ''}
              onChange={(id) => {
                setChosenAccount(id);
                setPreview(null);
                setMapping(null);
              }}
              testID="import-account"
            />
          )}
          {fieldErrors.accountId ? <Text style={{ color: colors.danger }}>{fieldErrors.accountId}</Text> : null}
        </Card>
      ) : null}

      {format ? (
        <Card title={t('payments.import.stepFile')}>
          <Row>
            <Button label={asset ? t('payments.import.otherFile') : t('payments.import.pickFile')} variant="secondary" onPress={pick} testID="import-pick" />
            {asset ? <Text testID="import-file-name">{asset.name}</Text> : null}
          </Row>
          {fieldErrors.file ? <Text style={{ color: colors.danger }}>{fieldErrors.file}</Text> : null}
          {format === 'BANK_CSV' && asset && accountId && !preview ? (
            <Button
              label={t('payments.import.loadPreview')}
              variant="secondary"
              loading={busy === 'preview'}
              onPress={() => loadPreview(asset, accountId, null)}
            />
          ) : null}
        </Card>
      ) : null}

      {format === 'BANK_CSV' && asset && accountId && preview && mapping ? (
        <Card title={t('payments.import.stepMapping')}>
          <Text style={{ color: colors.muted }}>{t('payments.import.mappingHint')}</Text>
          <MappingEditor header={preview.header} mapping={mapping} onChange={setMapping} errors={fieldErrors} />
          <Button
            label={t('payments.import.refreshPreview')}
            variant="secondary"
            loading={busy === 'preview'}
            onPress={() => loadPreview(asset, accountId, mapping)}
            testID="import-refresh-preview"
          />
          <Text style={{ fontWeight: '600' }}>{t('payments.import.recognized', { count: preview.credits.length })}</Text>
          {preview.credits.slice(0, 10).map((c, i) => (
            <ListItem
              key={i}
              title={[c.payerName, c.reference].filter(Boolean).join(' · ') || c.message || '–'}
              subtitle={formatDate(c.bookingDate)}
              right={<Text>{formatAmount(c.amount)}</Text>}
            />
          ))}
        </Card>
      ) : null}

      <ErrorBanner error={error} />

      {format ? (
        <Button
          label={t('payments.import.submit')}
          onPress={submit}
          disabled={!canImport}
          loading={busy === 'import'}
          testID="import-submit"
        />
      ) : null}
    </Screen>
  );
}

export function ImportResultCard({ result }: { result: ImportResult }) {
  const { t } = useTranslation();
  return (
    <Card title={t('payments.import.resultTitle')} testID="import-result">
      <Notice
        tone={result.newCount > 0 ? 'success' : 'info'}
        text={t('payments.import.resultSummary', { added: result.newCount, duplicates: result.duplicateCount })}
      />
      <KeyValue label={t('payments.counts.new')} value={result.newCount} />
      <KeyValue label={t('payments.counts.duplicates')} value={result.duplicateCount} />
      <KeyValue label={t('payments.counts.assigned')} value={result.assignedCount} />
      <KeyValue label={t('payments.counts.review')} value={result.reviewCount} />
      <KeyValue label={t('payments.counts.payouts')} value={result.payoutCount} />
      {result.message ? <Text>{result.message}</Text> : null}
    </Card>
  );
}
