import { useLocalSearchParams } from 'expo-router';

import { AttendanceScreen } from '@/features/attendance/AttendanceScreen';

export default function AttendanceRoute() {
  const { id } = useLocalSearchParams<{ id: string }>();
  return <AttendanceScreen key={id} trainingId={id} />;
}
