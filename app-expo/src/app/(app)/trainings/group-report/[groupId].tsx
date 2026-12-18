import { useLocalSearchParams } from 'expo-router';

import { GroupReportScreen } from '@/features/attendance/ReportScreens';

export default function GroupReportRoute() {
  const { groupId } = useLocalSearchParams<{ groupId: string }>();
  return <GroupReportScreen key={groupId} groupId={groupId} />;
}
