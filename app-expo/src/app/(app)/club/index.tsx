import { router } from 'expo-router';
import { Text } from 'react-native';
import { useTranslation } from 'react-i18next';

import { useSession } from '@/auth/session';
import { ClubLogoCard } from '@/features/club/ClubLogoCard';
import { LanguageCard } from '@/features/club/LanguageCard';
import { Button, Card, ListItem, Screen, useConfirm } from '@/ui';

/** Club tab: the club logo, who is signed in, payment accounts, the admin's audit log, language, switch club, logout. */
export default function ClubScreen() {
  const { t } = useTranslation();
  const confirm = useConfirm();
  const { me, club, roles, hasRole, switchClub, logout } = useSession();

  const signOut = async () => {
    if (await confirm(t('club.logoutConfirm'), { confirmLabel: t('club.logout') })) await logout();
  };

  return (
    <Screen title={club?.name}>
      <ClubLogoCard />
      <Card>
        <Text>{t('club.signedInAs', { email: me?.email ?? '' })}</Text>
        <Text>{t('club.roles', { roles: roles.map((role) => t(`roles.${role}`)).join(', ') })}</Text>
      </Card>
      {hasRole('ADMIN', 'TREASURER') ? (
        <Card>
          <ListItem title={t('club.accounts.title')} onPress={() => router.push('/club/accounts')} testID="club-accounts" />
          {hasRole('ADMIN') ? <ListItem title={t('club.audit')} onPress={() => router.push('/club/audit')} /> : null}
        </Card>
      ) : null}
      <LanguageCard />
      {(me?.clubs.length ?? 0) > 1 ? <Button label={t('club.switch')} variant="secondary" onPress={switchClub} /> : null}
      <Button label={t('club.logout')} variant="secondary" onPress={signOut} testID="logout" />
    </Screen>
  );
}
