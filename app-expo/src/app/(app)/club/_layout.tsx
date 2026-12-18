import { Stack } from 'expo-router';
import { useTranslation } from 'react-i18next';

import { stackScreenOptions } from '@/ui';

export default function ClubLayout() {
  const { t } = useTranslation();
  return (
    <Stack screenOptions={stackScreenOptions}>
      <Stack.Screen name="index" options={{ title: t('club.title') }} />
      <Stack.Screen name="audit" options={{ title: t('club.audit') }} />
    </Stack>
  );
}
