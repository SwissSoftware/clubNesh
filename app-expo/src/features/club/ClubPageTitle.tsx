import { Image, StyleSheet, View, type ColorValue } from 'react-native';
import { HeaderTitle } from 'expo-router/react-navigation';
import { useTranslation } from 'react-i18next';

import { useSession } from '@/auth/session';
import { spacing, stackScreenOptions } from '@/ui';

import { useClubLogo } from './ClubLogoProvider';

const HEIGHT = 28;
const MAX_WIDTH = 96;

/**
 * Header title of the tabs other than the start page (web): the club's logo, if any, left of the page title. The
 * club's name is not repeated here; the start page shows it (`ClubHeaderTitle`).
 */
export function ClubPageTitle({ children, tintColor }: { children: string; tintColor?: ColorValue }) {
  const { t } = useTranslation();
  const { club } = useSession();
  const { uri, aspectRatio } = useClubLogo();
  const title = (
    <HeaderTitle tintColor={tintColor} style={stackScreenOptions.headerTitleStyle}>
      {children}
    </HeaderTitle>
  );
  if (!uri) return title;

  // Follows the logo's aspect ratio, at most MAX_WIDTH; `contain` keeps it undistorted while unknown.
  const width = aspectRatio ? Math.min(MAX_WIDTH, Math.round(aspectRatio * HEIGHT)) : MAX_WIDTH;
  return (
    <View style={styles.row}>
      <Image
        source={{ uri }}
        accessibilityLabel={t('club.logo.alt', { club: club?.name ?? t('appTitle') })}
        accessibilityRole="image"
        resizeMode="contain"
        style={{ height: HEIGHT, width }}
        testID="club-page-logo"
      />
      {title}
    </View>
  );
}

const styles = StyleSheet.create({
  row: { flexDirection: 'row', alignItems: 'center', gap: spacing.sm, flexShrink: 1 },
});
