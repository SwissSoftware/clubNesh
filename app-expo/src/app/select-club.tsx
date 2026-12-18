import { StyleSheet, Text, View } from 'react-native';
import { useTranslation } from 'react-i18next';

import { useSession } from '@/auth/session';
import { PlatformClubs } from '@/features/platform/PlatformClubs';
import { BrandLogo, Button, Card, ListItem, Notice, Screen, SectionTitle } from '@/ui';

/**
 * Shown after login when the user has several clubs (or none) and on "switch club". The platform operator also creates
 * clubs here.
 */
export default function SelectClubScreen() {
  const { t } = useTranslation();
  const { me, selectClub, logout } = useSession();
  const clubs = me?.clubs ?? [];

  return (
    <Screen>
      <View style={styles.center}>
        <BrandLogo />
        <Text style={styles.title} accessibilityRole="header">{t('auth.club.title')}</Text>
        <Text>{t('auth.club.intro', { email: me?.email ?? '' })}</Text>
        {clubs.length === 0 ? (
          <Notice tone="warning" text={t(me?.platformOperator ? 'auth.club.noneOperator' : 'auth.club.none')} />
        ) : (
          <Card>
            {clubs.map((club) => (
              <ListItem
                key={club.id}
                title={club.name}
                subtitle={club.roles.map((role) => t(`roles.${role}`)).join(', ')}
                onPress={() => void selectClub(club.id)}
                testID={`club-${club.code}`}
              />
            ))}
          </Card>
        )}
        {me?.platformOperator ? (
          <>
            <SectionTitle>{t('platform.title')}</SectionTitle>
            <PlatformClubs />
          </>
        ) : null}
        <Button label={t('auth.club.logout')} variant="secondary" onPress={logout} />
      </View>
    </Screen>
  );
}

const styles = StyleSheet.create({
  center: { width: '100%', maxWidth: 520, alignSelf: 'center', marginTop: 48, gap: 16 },
  title: { fontSize: 24, fontWeight: '700' },
});
