import { Stack } from 'expo-router';
import { useTranslation } from 'react-i18next';

import { BillingGuard } from '@/features/billing/common';
import { InvoiceList } from '@/features/billing/InvoiceList';

export default function InvoicesRoute() {
  const { t } = useTranslation();
  return (
    <BillingGuard>
      <Stack.Screen options={{ title: t('finance.invoices') }} />
      <InvoiceList />
    </BillingGuard>
  );
}
