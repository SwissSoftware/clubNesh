import { Stack } from 'expo-router';
import { useTranslation } from 'react-i18next';

import { colors } from '@/ui';

export default function ClubLayout() {
  const { t } = useTranslation();
  return (
    <Stack screenOptions={{ headerTintColor: colors.primary, contentStyle: { backgroundColor: colors.background } }}>
      <Stack.Screen name="index" options={{ title: t('club.title') }} />
      <Stack.Screen name="audit" options={{ title: t('club.audit') }} />
    </Stack>
  );
}
