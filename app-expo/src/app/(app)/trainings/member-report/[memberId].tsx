import { useLocalSearchParams } from 'expo-router';
import { useTranslation } from 'react-i18next';

import { useSession } from '@/auth/session';
import { MemberReportScreen } from '@/features/attendance/ReportScreens';
import { EmptyState, Screen } from '@/ui';

export default function MemberReportRoute() {
  const { memberId } = useLocalSearchParams<{ memberId: string }>();
  const { hasRole } = useSession();
  const { t } = useTranslation();
  if (!hasRole('ADMIN')) {
    return (
      <Screen>
        <EmptyState text={t('common.errors.forbidden')} />
      </Screen>
    );
  }
  return <MemberReportScreen key={memberId} memberId={memberId} />;
}
