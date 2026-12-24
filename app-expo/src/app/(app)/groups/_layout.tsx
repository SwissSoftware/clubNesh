import { Stack } from 'expo-router';
import { useTranslation } from 'react-i18next';

import { tabStackScreenOptions } from '@/features/club/tabStackScreenOptions';

export default function GroupsLayout() {
  const { t } = useTranslation();
  return (
    <Stack screenOptions={tabStackScreenOptions}>
      <Stack.Screen name="index" options={{ title: t('nav.groups') }} />
      <Stack.Screen name="new" options={{ title: t('groups.form.newTitle') }} />
      <Stack.Screen name="functions" options={{ title: t('groups.functions.title') }} />
      <Stack.Screen name="closures" options={{ title: t('groups.closures.title') }} />
      <Stack.Screen name="[id]/index" options={{ title: t('groups.detail.title') }} />
      <Stack.Screen name="[id]/edit" options={{ title: t('groups.form.editTitle') }} />
      <Stack.Screen name="[id]/plan" options={{ title: t('groups.plan.title') }} />
      <Stack.Screen name="[id]/add-member" options={{ title: t('groups.addMember.title') }} />
      <Stack.Screen name="[id]/new-member" options={{ title: t('groups.newMember.title') }} />
      <Stack.Screen name="[id]/members/[membershipId]" options={{ title: t('groups.member.title') }} />
    </Stack>
  );
}
