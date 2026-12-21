import { Stack } from 'expo-router';
import { useTranslation } from 'react-i18next';

import { tabStackScreenOptions } from '@/features/club/tabStackScreenOptions';

export default function EventsLayout() {
  const { t } = useTranslation();
  return (
    <Stack screenOptions={tabStackScreenOptions}>
      <Stack.Screen name="index" options={{ title: t('nav.events') }} />
      <Stack.Screen name="new" options={{ title: t('events.form.newTitle') }} />
      <Stack.Screen name="[id]" options={{ title: t('events.detail.title') }} />
    </Stack>
  );
}
