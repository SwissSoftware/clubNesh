import { Stack, useLocalSearchParams } from 'expo-router';
import { useTranslation } from 'react-i18next';

import { BillingGuard } from '@/features/billing/common';
import { RunDetail } from '@/features/billing/RunDetail';

export default function RunScreen() {
  const { t } = useTranslation();
  const { id, created, skipped } = useLocalSearchParams<{ id: string; created?: string; skipped?: string }>();
  return (
    <BillingGuard>
      <Stack.Screen options={{ title: t('billing.run.title') }} />
      <RunDetail runId={id} created={created ? Number(created) : undefined} skipped={skipped ? Number(skipped) : undefined} />
    </BillingGuard>
  );
}
