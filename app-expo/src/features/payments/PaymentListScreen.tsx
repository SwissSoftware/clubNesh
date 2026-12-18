import { useState } from 'react';
import { router, Stack, useLocalSearchParams } from 'expo-router';
import { useTranslation } from 'react-i18next';

import { formatChf } from '@/lib/format';
import { useLoad } from '@/lib/useLoad';
import { Card, ChoiceChips, EmptyState, ErrorBanner, Loading, Notice, Screen } from '@/ui';

import { paymentsApi } from './api';
import { PaymentRow } from './PaymentRow';
import { RequireFinance } from './RequireFinance';

/** `/finance/payments/list`: all payments or, with `?review=1`, the list "zu prüfen"; `?importId=` limits to one import. */
export default function PaymentListScreen() {
  const { t } = useTranslation();
  const params = useLocalSearchParams<{ review?: string; importId?: string }>();
  const [review, setReview] = useState(params.review === '1');
  return (
    <>
      <Stack.Screen options={{ title: review ? t('payments.list.reviewTitle') : t('payments.list.allTitle') }} />
      <RequireFinance>
        <List review={review} setReview={setReview} importId={params.importId ?? null} />
      </RequireFinance>
    </>
  );
}

function List({ review, setReview, importId }: { review: boolean; setReview: (v: boolean) => void; importId: string | null }) {
  const { t } = useTranslation();
  const { data, error, loading, reload } = useLoad(() => paymentsApi.list({ review, importId }), [review, importId]);

  return (
    <Screen onRefresh={reload} refreshing={loading}>
      <ChoiceChips
        options={[
          { value: 'review', label: t('payments.list.filterReview') },
          { value: 'all', label: t('payments.list.filterAll') },
        ]}
        value={review ? 'review' : 'all'}
        onChange={(v) => setReview(v === 'review')}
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
