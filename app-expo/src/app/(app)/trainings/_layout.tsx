import { Stack } from 'expo-router';

import { colors } from '@/ui';

export default function TrainingsLayout() {
  return <Stack screenOptions={{ headerTintColor: colors.primary, contentStyle: { backgroundColor: colors.background } }} />;
}
