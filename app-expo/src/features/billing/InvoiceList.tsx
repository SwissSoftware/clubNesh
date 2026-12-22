import { useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { router } from 'expo-router';
import { useTranslation } from 'react-i18next';

import { downloadFile } from '@/api/files';
import { useSession } from '@/auth/session';
import { formatChf, formatDate, today } from '@/lib/format';
import { useLoad } from '@/lib/useLoad';
import { Button, Card, ChoiceChips, DateField, EmptyState, ErrorBanner, ListItem, Loading, Screen, TextField, spacing } from '@/ui';

import { invoicesApi, filterQuery, runsApi, type InvoiceFilter, type InvoiceState } from './api';
import { DeliveryBadge, ImportBadges, StateBadge, useAction } from './common';

const STATES: InvoiceState[] = ['DRAFT', 'OPEN', 'PARTIAL', 'PAID', 'OVERDUE', 'CANCELLED'];

/** Invoice overview with filters and CSV export (spec "Rechnungsübersicht"). */
export function InvoiceList() {
  const { t } = useTranslation();
  const [filter, setFilter] = useState<InvoiceFilter>({ state: null, runId: null, from: null, to: null, q: '' });
  const [search, setSearch] = useState('');
  const runs = useLoad(() => runsApi.list(), []);
  const list = useLoad(() => invoicesApi.list(filter), [filter]);
  const action = useAction();
  const { hasRole } = useSession();
  const canImport = hasRole('ADMIN', 'TREASURER');
  const set = (patch: Partial<InvoiceFilter>) => setFilter((f) => ({ ...f, ...patch }));

  const stateOptions = [{ value: 'ALL', label: t('common.all') }, ...STATES.map((s) => ({ value: s, label: t(`billing.state.${s}`) }))];
  const runOptions = [{ value: 'ALL', label: t('common.all') }, ...(runs.data ?? []).map((r) => ({ value: r.id, label: r.title }))];
  const rows = list.data ?? [];

  return (
    <Screen
      title={t('billing.invoices.title')}
      actions={
        <>
          <Button label={t('billing.invoices.csv')} variant="secondary" onPress={() => action.run('csv', () => downloadFile(invoicesApi.exportPath, `rechnungen-${today()}.csv`, filterQuery(filter)))} loading={action.busy === 'csv'} />
          {canImport ? (
            <Button label={t('billing.import.action')} variant="secondary" onPress={() => router.push('/finance/invoices/import')} testID="invoices-import" />
          ) : null}
          <Button label={t('billing.invoices.newSingle')} onPress={() => router.push('/finance/invoices/new')} testID="invoices-new" />
        </>
      }
      onRefresh={list.reload}
    >
      <Card>
        <TextField
          label={t('common.search')}
          placeholder={t('billing.invoices.searchHint')}
          value={search}
          onChangeText={setSearch}
          onSubmitEditing={() => set({ q: search })}
          onBlur={() => set({ q: search })}
          returnKeyType="search"
        />
        <ChoiceChips label={t('billing.invoices.state')} options={stateOptions} value={filter.state ?? 'ALL'} onChange={(v) => set({ state: v === 'ALL' ? null : (v as InvoiceState) })} />
        <ChoiceChips
          label={t('billing.invoices.run')}
          options={runOptions}
          value={filter.runId ?? 'ALL'}
          onChange={(v) => set({ runId: v === 'ALL' ? null : v })}
        />
        <View style={styles.dates}>
          <View style={styles.date}>
            <DateField label={t('billing.invoices.from')} value={filter.from ?? null} onChange={(from) => set({ from })} />
          </View>
          <View style={styles.date}>
            <DateField label={t('billing.invoices.to')} value={filter.to ?? null} onChange={(to) => set({ to })} />
          </View>
        </View>
      </Card>
      <ErrorBanner error={action.error} />
      <ErrorBanner error={list.error} onRetry={list.reload} />
      {list.loading && !list.data ? <Loading /> : null}
      {list.data && rows.length === 0 ? <EmptyState text={t('billing.invoices.empty')} /> : null}
      {rows.length ? (
        <Card>
          <Text>{t('billing.invoices.count', { count: rows.length, total: formatChf(rows.reduce((s, r) => s + (r.state === 'CANCELLED' ? 0 : r.total), 0)) })}</Text>
          {rows.map((r) => (
            <ListItem
              key={r.id}
              title={`${r.number ?? t('billing.state.DRAFT')} · ${r.recipientName}`}
              subtitle={`${r.title} · ${t('billing.invoices.due', { date: formatDate(r.dueDate) })} · ${formatChf(r.total)}${r.openAmount > 0 && r.state !== 'DRAFT' && r.state !== 'CANCELLED' ? ` · ${t('billing.invoices.open', { amount: formatChf(r.openAmount) })}` : ''}`}
              right={
                <View style={styles.badges}>
                  <StateBadge state={r.state} />
                  <DeliveryBadge status={r.deliveryStatus} expectedSendDate={r.expectedSendDate} />
                  <ImportBadges source={r.source} noMember={r.noMember} />
                </View>
              }
              onPress={() => router.push(`/finance/invoices/${r.id}`)}
            />
          ))}
        </Card>
      ) : null}
    </Screen>
  );
}

const styles = StyleSheet.create({
  dates: { flexDirection: 'row', flexWrap: 'wrap', gap: spacing.md },
  date: { flexBasis: 160, flexGrow: 1 },
  badges: { gap: spacing.xs, alignItems: 'flex-end' },
});
