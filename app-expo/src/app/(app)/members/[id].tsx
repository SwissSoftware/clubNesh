import { useLocalSearchParams } from 'expo-router';

import { MemberDetailScreen } from '@/features/members/MemberDetailScreen';

export default function MemberRoute() {
  const { id } = useLocalSearchParams<{ id: string }>();
  return <MemberDetailScreen key={id} id={id} />;
}
