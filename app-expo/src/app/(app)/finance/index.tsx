import { router, type Href } from 'expo-router';
import { useTranslation } from 'react-i18next';

import { Card, ListItem, Screen } from '@/ui';

/** Entry to the treasurer's areas. Each link leads to the stack screens of the fees, billing and payment features. */
const LINKS: { href: Href; title: string; hint: string }[] = [
  { href: '/finance/fees', title: 'finance.fees', hint: 'finance.feesHint' },
  { href: '/finance/preview', title: 'finance.preview', hint: 'finance.previewHint' },
  { href: '/finance/runs', title: 'finance.runs', hint: 'finance.runsHint' },
  { href: '/finance/invoices', title: 'finance.invoices', hint: 'finance.invoicesHint' },
  { href: '/finance/payments', title: 'finance.payments', hint: 'finance.paymentsHint' },
];

export default function FinanceScreen() {
  const { t } = useTranslation();
  return (
    <Screen>
      <Card>
        {LINKS.map((link) => (
          <ListItem key={link.title} title={t(link.title)} subtitle={t(link.hint)} onPress={() => router.push(link.href)} />
        ))}
      </Card>
    </Screen>
  );
}
