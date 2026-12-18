import { Stack, useLocalSearchParams } from 'expo-router';
import { useTranslation } from 'react-i18next';

import { BillingGuard } from '@/features/billing/common';
import { InvoiceDetail } from '@/features/billing/InvoiceDetail';

export default function InvoiceScreen() {
  const { t } = useTranslation();
  const { id } = useLocalSearchParams<{ id: string }>();
  return (
    <BillingGuard>
      <Stack.Screen options={{ title: t('billing.invoice.screenTitle') }} />
      <InvoiceDetail invoiceId={id} />
    </BillingGuard>
  );
}
