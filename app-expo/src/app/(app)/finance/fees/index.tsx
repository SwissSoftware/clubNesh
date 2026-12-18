import { Stack } from 'expo-router';
import { useTranslation } from 'react-i18next';

import { BillingGuard } from '@/features/billing/common';
import { FeesEditor } from '@/features/billing/FeesEditor';

export default function FeesScreen() {
  const { t } = useTranslation();
  return (
    <BillingGuard>
      <Stack.Screen options={{ title: t('finance.fees') }} />
      <FeesEditor />
    </BillingGuard>
  );
}
