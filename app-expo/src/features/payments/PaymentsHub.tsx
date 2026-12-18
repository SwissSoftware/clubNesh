import { router, Stack, type Href } from 'expo-router';
import { useTranslation } from 'react-i18next';

import { formatChf } from '@/lib/format';
import { useLoad } from '@/lib/useLoad';
import { Badge, Card, ErrorBanner, ListItem, Screen } from '@/ui';

import { paymentsApi } from './api';
import { RequireFinance } from './RequireFinance';

/** `/finance/payments`: entry to import, review, open items and reminders, with the current counts. */
export default function PaymentsHub() {
  const { t } = useTranslation();
  return (
    <>
      <Stack.Screen options={{ title: t('payments.title') }} />
      <RequireFinance>
        <Hub />
      </RequireFinance>
    </>
  );
}

function Hub() {
  const { t } = useTranslation();
  const { data, error, loading, reload } = useLoad(
    async () => {
      const [review, open] = await Promise.all([paymentsApi.list({ review: true }), paymentsApi.openItems()]);
      return { review: review.length, openCount: open.count, totalOpen: open.totalOpen };
    },
    [],
  );

  const links: { href: Href; title: string; hint: string; right?: string; tone?: 'warning' | 'info'; testID: string }[] = [
    { href: '/finance/payments/import', title: t('payments.hub.import'), hint: t('payments.hub.importHint'), testID: 'hub-import' },
    {
      href: '/finance/payments/list?review=1',
      title: t('payments.hub.review'),
      hint: t('payments.hub.reviewHint'),
      right: data ? String(data.review) : undefined,
      tone: data?.review ? 'warning' : 'info',
      testID: 'hub-review',
    },
    { href: '/finance/payments/list', title: t('payments.hub.all'), hint: t('payments.hub.allHint'), testID: 'hub-all' },
    { href: '/finance/payments/imports', title: t('payments.hub.imports'), hint: t('payments.hub.importsHint'), testID: 'hub-imports' },
    {
      href: '/finance/payments/open-items',
      title: t('payments.hub.openItems'),
      hint: data ? t('payments.hub.openItemsSummary', { count: data.openCount, total: formatChf(data.totalOpen) }) : t('payments.hub.openItemsHint'),
      testID: 'hub-open-items',
    },
    { href: '/finance/payments/reminders', title: t('payments.hub.reminders'), hint: t('payments.hub.remindersHint'), testID: 'hub-reminders' },
    { href: '/finance/payments/manual', title: t('payments.hub.manual'), hint: t('payments.hub.manualHint'), testID: 'hub-manual' },
  ];

  return (
    <Screen onRefresh={reload} refreshing={loading}>
      <ErrorBanner error={error} onRetry={reload} />
      <Card>
        {links.map((link) => (
          <ListItem
            key={link.testID}
            testID={link.testID}
            title={link.title}
            subtitle={link.hint}
            right={link.right !== undefined ? <Badge label={link.right} tone={link.tone} /> : undefined}
            onPress={() => router.push(link.href)}
          />
        ))}
      </Card>
    </Screen>
  );
}
