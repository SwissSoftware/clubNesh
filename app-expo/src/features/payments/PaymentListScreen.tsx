import { useState } from 'react';
import { router, Stack, useLocalSearchParams } from 'expo-router';
import { useTranslation } from 'react-i18next';

import { formatChf } from '@/lib/format';
import { useLoad } from '@/lib/useLoad';
import { Card, ChoiceChips, EmptyState, ErrorBanner, Loading, Notice, Screen } from '@/ui';

import { paymentsApi } from './api';
import { PaymentRow } from './PaymentRow';
import { RequireFinance } from './RequireFinance';

type Filter = 'review' | 'all' | 'clubdesk';

/**
 * `/finance/payments/list`: all payments or, with `?review=1`, the list "zu prüfen"; `?importId=` limits to one import.
 * The filter "aus Clubdesk" shows the amounts already paid in Clubdesk, which the other lists leave out.
 */
export default function PaymentListScreen() {
  const { t } = useTranslation();
  const params = useLocalSearchParams<{ review?: string; importId?: string }>();
  const [filter, setFilter] = useState<Filter>(params.review === '1' ? 'review' : 'all');
  return (
    <>
      <Stack.Screen options={{ title: filter === 'review' ? t('payments.list.reviewTitle') : t('payments.list.allTitle') }} />
      <RequireFinance>
        <List filter={filter} setFilter={setFilter} importId={params.importId ?? null} />
      </RequireFinance>
    </>
  );
}

function List({ filter, setFilter, importId }: { filter: Filter; setFilter: (v: Filter) => void; importId: string | null }) {
  const { t } = useTranslation();
  const review = filter === 'review';
  const { data, error, loading, reload } = useLoad(
    () => paymentsApi.list({ review, importId, clubdesk: filter === 'clubdesk' || undefined }),
    [filter, importId],
  );

  return (
    <Screen onRefresh={reload} refreshing={loading}>
      <ChoiceChips
        options={[
          { value: 'review', label: t('payments.list.filterReview') },
          { value: 'all', label: t('payments.list.filterAll') },
          { value: 'clubdesk', label: t('payments.list.filterClubdesk') },
        ]}
        value={filter}
        onChange={setFilter}
      />
      {importId ? <Notice text={t('payments.list.onlyImport')} /> : null}
      <ErrorBanner error={error} onRetry={reload} />
      {loading && !data ? <Loading /> : null}
      {data && data.length === 0 ? <EmptyState text={review ? t('payments.list.reviewEmpty') : t('payments.list.empty')} /> : null}
      {data && data.length > 0 ? (
        <Card>
          {data.map((p) => (
            <PaymentRow key={p.id} payment={p} onPress={() => router.push(`/finance/payments/${p.id}`)} />
          ))}
        </Card>
      ) : null}
      {data && data.length > 0 ? (
        <Notice
          text={t('payments.list.summary', {
            count: data.length,
            total: formatChf(data.reduce((sum, p) => sum + Number(p.amount), 0)),
          })}
        />
      ) : null}
    </Screen>
  );
}
