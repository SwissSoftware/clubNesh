import type { ReactNode } from 'react';
import { useTranslation } from 'react-i18next';

import { useSession } from '@/auth/session';
import { Notice, Screen } from '@/ui';

/** The payment API is for admins and treasurers only (`@PreAuthorize` on PaymentController). */
export function RequireFinance({ children }: { children: ReactNode }) {
  const { t } = useTranslation();
  const { hasRole } = useSession();
  if (!hasRole('ADMIN', 'TREASURER')) {
    return (
      <Screen>
        <Notice tone="warning" text={t('common.errors.forbidden')} />
      </Screen>
    );
  }
  return <>{children}</>;
}
