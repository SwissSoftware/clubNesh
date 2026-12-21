import { Stack } from 'expo-router';
import { useTranslation } from 'react-i18next';

import { tabStackScreenOptions } from '@/features/club/tabStackScreenOptions';

export default function FinanceLayout() {
  const { t } = useTranslation();
  return (
    <Stack screenOptions={tabStackScreenOptions}>
      <Stack.Screen name="index" options={{ title: t('finance.title') }} />
    </Stack>
  );
}
