import { Stack } from 'expo-router';
import { useTranslation } from 'react-i18next';

import { BillingGuard } from '@/features/billing/common';
import { PreviewScreen } from '@/features/billing/PreviewScreen';

export default function PreviewRoute() {
  const { t } = useTranslation();
  return (
    <BillingGuard>
      <Stack.Screen options={{ title: t('finance.preview') }} />
      <PreviewScreen />
    </BillingGuard>
  );
}
