import { Stack } from 'expo-router';
import { useTranslation } from 'react-i18next';

import { BillingGuard } from '@/features/billing/common';
import { RunWizard } from '@/features/billing/RunsScreens';

export default function NewRunRoute() {
  const { t } = useTranslation();
  return (
    <BillingGuard>
      <Stack.Screen options={{ title: t('billing.wizard.title') }} />
      <RunWizard />
    </BillingGuard>
  );
}
