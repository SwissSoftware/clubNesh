import { Stack } from 'expo-router';
import { useTranslation } from 'react-i18next';

import { colors } from '@/ui';

export default function MembersLayout() {
  const { t } = useTranslation();
  return (
    <Stack screenOptions={{ headerTintColor: colors.primary, contentStyle: { backgroundColor: colors.background } }}>
      <Stack.Screen name="index" options={{ title: t('nav.members') }} />
      <Stack.Screen name="new" options={{ title: t('members.detail.newTitle') }} />
      <Stack.Screen name="[id]" options={{ title: t('members.detail.title') }} />
      <Stack.Screen name="households" options={{ title: t('members.households.title') }} />
      <Stack.Screen name="import" options={{ title: t('members.import.title') }} />
      <Stack.Screen name="fields" options={{ title: t('members.customFields.title') }} />
    </Stack>
  );
}
