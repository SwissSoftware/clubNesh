import { useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { router } from 'expo-router';
import { useTranslation } from 'react-i18next';

import { addDays, formatChf, formatDate, today } from '@/lib/format';
import { useLoad } from '@/lib/useLoad';
import { Button, Card, DateField, EmptyState, ErrorBanner, ListItem, Loading, Notice, Row, Screen, TextField, colors, spacing } from '@/ui';

import { feesApi, runsApi, type FeePreview, type RunInput } from './api';
import { RunStatusBadge, fieldError, useAction } from './common';
import { FeePreviewResult, PreviewParamsForm, defaultReferenceDate } from './FeePreview';

/** List of invoice runs with status (task 8.10). */
export function RunListScreen() {
  const { t } = useTranslation();
  const { data, error, loading, reload } = useLoad(() => runsApi.list(), []);
  return (
    <Screen
      title={t('billing.runs.title')}
      actions={<Button label={t('billing.runs.new')} onPress={() => router.push('/finance/runs/new')} testID="runs-new" />}
      onRefresh={reload}
    >
      <ErrorBanner error={error} onRetry={reload} />
      {loading && !data ? <Loading /> : null}
      {data && data.length === 0 ? <EmptyState text={t('billing.runs.empty')} /> : null}
      {data && data.length ? (
        <Card>
          {data.map((run) => (
            <ListItem
              key={run.id}
              title={run.title}
              subtitle={t('billing.runs.summary', {
                date: formatDate(run.referenceDate),
                count: run.drafts + run.issued,
                total: formatChf(run.total),
              })}
              right={<RunStatusBadge status={run.status} />}
              onPress={() => router.push(`/finance/runs/${run.id}`)}
            />
          ))}
        </Card>
      ) : null}
    </Screen>
  );
}

/** Wizard: parameters → preview (task 7.5) → create the drafts. */
export function RunWizard() {
  const { t } = useTranslation();
  const rules = useLoad(() => feesApi.rules(), []);
  const [input, setInput] = useState<RunInput>(() => ({
    title: '',
    referenceDate: defaultReferenceDate(),
    invoiceDate: today(),
    dueDate: addDays(today(), 30),
    groupIds: [],
  }));
  const [preview, setPreview] = useState<FeePreview | null>(null);
  const action = useAction();

  // Any change of the parameters invalidates the preview, so the run is always created from what was shown.
  const change = (patch: Partial<RunInput>) => {
    setInput((i) => ({ ...i, ...patch }));
    setPreview(null);
  };

  const showPreview = async () => {
    const result = await action.run('preview', () => feesApi.preview(input.referenceDate, input.groupIds));
    if (result) setPreview(result);
  };

  const create = async () => {
    const result = await action.run('create', () => runsApi.create({ ...input, title: input.title.trim() }));
    if (result) {
      router.replace(`/finance/runs/${result.run.id}?created=${result.created}&skipped=${result.skippedMembers}&missing=${result.missingEmail ?? 0}`);
    }
  };

  if (!rules.data) {
    return <Screen>{rules.loading ? <Loading /> : <ErrorBanner error={rules.error} onRetry={rules.reload} />}</Screen>;
  }
  const err = (field: string) => fieldError(action.error, field);
  // No recipients because none of the chosen groups has a fee: point to the fee rules instead of a dead end.
  const noFees =
    preview !== null &&
    preview.recipients.length === 0 &&
    !rules.data.groups.some((g) => input.groupIds.includes(g.id) && g.annualFee !== null && g.annualFee > 0);
  return (
    <Screen>
      <Card title={t('billing.wizard.step1')}>
        <TextField label={t('billing.wizard.runTitle')} hint={t('billing.wizard.runTitleHint')} value={input.title} onChangeText={(title) => change({ title })} error={err('title')} />
        <PreviewParamsForm
          groups={rules.data.groups}
          value={{ referenceDate: input.referenceDate, groupIds: input.groupIds }}
          onChange={(p) => change(p)}
          error={action.error}
        />
        <View style={styles.dates}>
          <View style={styles.date}>
            <DateField label={t('billing.invoice.invoiceDate')} value={input.invoiceDate} onChange={(invoiceDate) => change({ invoiceDate })} error={err('invoiceDate')} />
          </View>
          <View style={styles.date}>
            <DateField label={t('billing.invoice.dueDate')} value={input.dueDate} onChange={(dueDate) => change({ dueDate })} error={err('dueDate')} />
          </View>
        </View>
        {!preview ? <ErrorBanner error={action.error} /> : null}
        <Row justify="flex-end">
          <Button
            label={t('billing.wizard.showPreview')}
            variant={preview ? 'secondary' : 'primary'}
            onPress={showPreview}
            disabled={!input.referenceDate || !input.groupIds.length}
            loading={action.busy === 'preview'}
            testID="wizard-preview"
          />
        </Row>
      </Card>

      {preview ? (
        <>
          <Text style={styles.step}>{t('billing.wizard.step2')}</Text>
          <FeePreviewResult preview={preview} />
          <Card title={t('billing.wizard.step3')}>
            {preview.reviews.length ? <Notice tone="warning" text={t('billing.wizard.reviewWarning', { count: preview.reviews.length })} /> : null}
            {preview.missingEmail?.length ? <Notice text={t('billing.wizard.missingEmailWarning', { count: preview.missingEmail.length })} /> : null}
            {noFees ? (
              <View style={styles.noFees} testID="wizard-no-fees">
                <Notice tone="warning" text={t('billing.wizard.noFees')} />
                <Row>
                  <Button label={t('billing.wizard.toFees')} variant="secondary" compact onPress={() => router.push('/finance/fees')} />
                </Row>
              </View>
            ) : null}
            <Text style={styles.text}>{t('billing.wizard.createHint', { count: preview.recipients.length, total: formatChf(preview.totals.total) })}</Text>
            <ErrorBanner error={action.error} />
            <Row justify="flex-end">
              <Button label={t('billing.wizard.create')} onPress={create} disabled={!input.title.trim() || !preview.recipients.length} loading={action.busy === 'create'} testID="wizard-create" />
            </Row>
          </Card>
        </>
      ) : null}
    </Screen>
  );
}

const styles = StyleSheet.create({
  dates: { flexDirection: 'row', flexWrap: 'wrap', gap: spacing.md },
  date: { flexBasis: 200, flexGrow: 1 },
  step: { fontSize: 17, fontWeight: '700', color: colors.text },
  text: { fontSize: 14, color: colors.text },
  noFees: { gap: spacing.sm },
});
