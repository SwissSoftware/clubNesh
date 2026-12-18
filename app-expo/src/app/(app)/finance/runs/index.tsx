import { Stack } from 'expo-router';
import { useTranslation } from 'react-i18next';

import { BillingGuard } from '@/features/billing/common';
import { RunListScreen } from '@/features/billing/RunsScreens';

export default function RunsRoute() {
  const { t } = useTranslation();
  return (
    <BillingGuard>
      <Stack.Screen options={{ title: t('finance.runs') }} />
      <RunListScreen />
    </BillingGuard>
  );
}
