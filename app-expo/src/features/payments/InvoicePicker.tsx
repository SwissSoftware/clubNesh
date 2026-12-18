import { useMemo, useState } from 'react';
import { Text } from 'react-native';
import { useTranslation } from 'react-i18next';

import { formatAmount, formatDate } from '@/lib/format';
import { useLoad } from '@/lib/useLoad';
import { ErrorBanner, ListItem, Loading, TextField } from '@/ui';

import { invoiceLabel, paymentsApi, type OpenItem } from './api';

/** Search among the open invoices (open items) by number, recipient or title. */
export function InvoicePicker({ onSelect, exclude = [] }: { onSelect: (item: OpenItem) => void; exclude?: string[] }) {
  const { t } = useTranslation();
  const { data, error, loading, reload } = useLoad(() => paymentsApi.openItems(), []);
  const [query, setQuery] = useState('');

  const matches = useMemo(() => {
    const q = query.trim().toLowerCase();
    if (!q || !data) return [];
    return data.items
      .filter((i) => !exclude.includes(i.invoiceId))
      .filter((i) => [String(i.number ?? ''), i.recipientName ?? '', i.title ?? ''].some((s) => s.toLowerCase().includes(q)))
      .slice(0, 8);
  }, [data, query, exclude]);

  return (
    <>
      <TextField
        label={t('payments.picker.search')}
        hint={t('payments.picker.hint')}
        value={query}
        onChangeText={setQuery}
        autoCapitalize="none"
        testID="invoice-search"
      />
      <ErrorBanner error={error} onRetry={reload} />
      {loading && !data && query ? <Loading /> : null}
      {query.trim() && data && matches.length === 0 ? <Text>{t('payments.picker.none')}</Text> : null}
      {matches.map((item) => (
        <ListItem
          key={item.invoiceId}
          testID={`pick-${item.invoiceId}`}
          title={invoiceLabel(t, item)}
          subtitle={[item.title, item.dueDate ? t('payments.picker.due', { date: formatDate(item.dueDate) }) : null].filter(Boolean).join(' · ')}
          right={<Text>{formatAmount(item.openAmount)}</Text>}
          onPress={() => {
            onSelect(item);
            setQuery('');
          }}
        />
      ))}
    </>
  );
}
