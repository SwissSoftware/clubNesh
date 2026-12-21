import { Stack } from 'expo-router';

import { tabStackScreenOptions } from '@/features/club/tabStackScreenOptions';

export default function TrainingsLayout() {
  return <Stack screenOptions={tabStackScreenOptions} />;
}
