import { useLocalSearchParams } from 'expo-router';

import PersonalSignupScreen from '@/features/events/PersonalSignupScreen';

/** Personal link from the confirmation mail (`/e/signup/<token>`), without login. */
export default function PersonalSignupRoute() {
  const { token } = useLocalSearchParams<{ token: string }>();
  return <PersonalSignupScreen token={token} />;
}
