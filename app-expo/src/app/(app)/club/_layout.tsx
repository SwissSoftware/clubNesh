import { Stack } from 'expo-router';
import { useTranslation } from 'react-i18next';

import { tabStackScreenOptions } from '@/features/club/tabStackScreenOptions';

export default function ClubLayout() {
  const { t } = useTranslation();
  return (
    <Stack screenOptions={tabStackScreenOptions}>
      <Stack.Screen name="index" options={{ title: t('club.title') }} />
      <Stack.Screen name="audit" options={{ title: t('club.audit') }} />
      <Stack.Screen name="accounts/index" options={{ title: t('club.accounts.title') }} />
      <Stack.Screen name="accounts/new" options={{ title: t('club.accounts.newTitle') }} />
      <Stack.Screen name="accounts/[id]" options={{ title: t('club.accounts.editTitle') }} />
    </Stack>
  );
}
