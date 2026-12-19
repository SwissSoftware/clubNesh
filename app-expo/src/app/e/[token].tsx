import { useLocalSearchParams } from 'expo-router';

import PublicEventScreen from '@/features/events/PublicEventScreen';

/** Public page of an event (`/e/<token>`), without login. */
export default function PublicEventRoute() {
  const { token } = useLocalSearchParams<{ token: string }>();
  return <PublicEventScreen token={token} />;
}
