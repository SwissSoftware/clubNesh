import { useLocalSearchParams } from 'expo-router';

import AccountFormScreen from '@/features/club/AccountFormScreen';

export default function EditAccountScreen() {
  const { id } = useLocalSearchParams<{ id: string }>();
  return <AccountFormScreen accountId={id} />;
}
