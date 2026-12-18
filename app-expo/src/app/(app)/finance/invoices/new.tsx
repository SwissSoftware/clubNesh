import { Stack } from 'expo-router';
import { useTranslation } from 'react-i18next';

import { BillingGuard } from '@/features/billing/common';
import { SingleInvoiceForm } from '@/features/billing/SingleInvoiceForm';

export default function NewInvoiceRoute() {
  const { t } = useTranslation();
  return (
    <BillingGuard>
      <Stack.Screen options={{ title: t('billing.single.title') }} />
      <SingleInvoiceForm />
    </BillingGuard>
  );
}
