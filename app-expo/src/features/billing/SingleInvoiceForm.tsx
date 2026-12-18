import { useState } from 'react';
import { StyleSheet, View } from 'react-native';
import { router } from 'expo-router';
import { useTranslation } from 'react-i18next';

import { addDays, today } from '@/lib/format';
import { useLoad } from '@/lib/useLoad';
import { Button, Card, ChoiceChips, DateField, EmptyState, ErrorBanner, ListItem, Notice, Row, Screen, TextField, spacing } from '@/ui';

import { invoicesApi, recipientsApi } from './api';
import { fieldError, useAction } from './common';
import { LinesEditor, emptyLine, parseLines, type LineDraft } from './LinesEditor';

type Picked = { kind: 'member' | 'household'; id: string; label: string };

/** "Einzelrechnung": a draft outside a run to a member (also a company/sponsor) or a household, with free lines. */
export function SingleInvoiceForm() {
  const { t } = useTranslation();
  const [kind, setKind] = useState<'member' | 'household'>('member');
  const [query, setQuery] = useState('');
  const [picked, setPicked] = useState<Picked | null>(null);
  const [title, setTitle] = useState('');
  const [invoiceDate, setInvoiceDate] = useState<string | null>(today());
  const [dueDate, setDueDate] = useState<string | null>(addDays(today(), 30));
  const [lines, setLines] = useState<LineDraft[]>([emptyLine()]);
  const [showErrors, setShowErrors] = useState(false);
  const action = useAction();

  const q = query.trim();
  const members = useLoad(() => (kind === 'member' && q.length >= 2 ? recipientsApi.members(q) : Promise.resolve([])), [kind, q]);
  const households = useLoad(() => (kind === 'household' ? recipientsApi.households() : Promise.resolve([])), [kind]);

  const candidates: Picked[] =
    kind === 'member'
      ? (members.data ?? []).slice(0, 20).map((m) => ({ kind, id: m.id, label: [m.displayName, m.city].filter(Boolean).join(' · ') }))
      : (households.data ?? [])
          .map((h) => ({ kind, id: h.id, label: [h.members.map((m) => m.displayName).join(', '), h.city].filter(Boolean).join(' · ') }))
          .filter((h) => !q || h.label.toLowerCase().includes(q.toLowerCase()))
          .slice(0, 20);

  const create = async () => {
    const parsed = parseLines(lines);
    setShowErrors(!parsed);
    if (!parsed) return;
    const result = await action.run('create', () =>
      invoicesApi.createSingle({
        memberId: picked?.kind === 'member' ? picked.id : null,
        householdId: picked?.kind === 'household' ? picked.id : null,
        title: title.trim(),
        invoiceDate,
        dueDate,
        lines: parsed,
      }),
    );
    if (result) router.replace(`/finance/invoices/${result.id}`);
  };

  const err = (field: string) => fieldError(action.error, field);
  return (
    <Screen>
      <Card title={t('billing.single.recipient')}>
        {picked ? (
          <>
            <ListItem title={picked.label} subtitle={t(`billing.single.${picked.kind}`)} />
            <Row>
              <Button label={t('billing.single.change')} variant="secondary" compact onPress={() => setPicked(null)} />
            </Row>
          </>
        ) : (
          <>
            <ChoiceChips
              options={[
                { value: 'member', label: t('billing.single.member') },
                { value: 'household', label: t('billing.single.household') },
              ]}
              value={kind}
              onChange={(k) => {
                setKind(k);
                setQuery('');
              }}
            />
            <TextField
              label={t('common.search')}
              hint={kind === 'member' ? t('billing.single.memberHint') : undefined}
              value={query}
              onChangeText={setQuery}
              autoCapitalize="none"
            />
            <ErrorBanner error={kind === 'member' ? members.error : households.error} />
            {candidates.map((c) => (
              <ListItem key={c.id} title={c.label} onPress={() => setPicked(c)} />
            ))}
            {(kind === 'household' || q.length >= 2) && !candidates.length && !(members.loading || households.loading) ? <EmptyState text={t('billing.single.noMatch')} /> : null}
          </>
        )}
        {err('memberId') || err('householdId') ? <Notice tone="warning" text={(err('memberId') ?? err('householdId')) as string} /> : null}
      </Card>

      <Card title={t('billing.single.details')}>
        <TextField label={t('billing.invoice.title')} hint={t('billing.single.titleHint')} value={title} onChangeText={setTitle} error={err('title')} />
        <View style={styles.dates}>
          <View style={styles.date}>
            <DateField label={t('billing.invoice.invoiceDate')} value={invoiceDate} onChange={setInvoiceDate} error={err('invoiceDate')} />
          </View>
          <View style={styles.date}>
            <DateField label={t('billing.invoice.dueDate')} value={dueDate} onChange={setDueDate} error={err('dueDate')} />
          </View>
        </View>
        <LinesEditor lines={lines} onChange={setLines} showErrors={showErrors} error={err('lines')} />
      </Card>

      <ErrorBanner error={action.error} />
      <Notice text={t('billing.single.draftHint')} />
      <Row justify="flex-end">
        <Button label={t('billing.single.create')} onPress={create} disabled={!picked} loading={action.busy === 'create'} testID="single-create" />
      </Row>
    </Screen>
  );
}

const styles = StyleSheet.create({
  dates: { flexDirection: 'row', flexWrap: 'wrap', gap: spacing.md },
  date: { flexBasis: 160, flexGrow: 1 },
});
