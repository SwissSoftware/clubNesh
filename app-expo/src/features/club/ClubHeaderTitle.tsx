import { Image, StyleSheet, Text, View } from 'react-native';
import { useTranslation } from 'react-i18next';

import { useSession } from '@/auth/session';
import { colors, spacing } from '@/ui';

import { useClubLogo } from './ClubLogoProvider';

const HEIGHT = 32;
const MAX_WIDTH = 120;

/** Title of the start page header: the club's logo (if any) and its name. The ClubNesh logo is on the right (`HeaderBrand`). */
export function ClubHeaderTitle() {
  const { t } = useTranslation();
  const { club } = useSession();
  const { uri, aspectRatio } = useClubLogo();
  const name = club?.name ?? t('appTitle');
  // Follows the logo's aspect ratio, at most MAX_WIDTH; `contain` keeps it undistorted while unknown.
  const width = aspectRatio ? Math.min(MAX_WIDTH, Math.round(aspectRatio * HEIGHT)) : MAX_WIDTH;

  return (
    <View style={styles.row}>
      {uri ? (
        <Image
          source={{ uri }}
          accessibilityLabel={t('club.logo.alt', { club: name })}
          accessibilityRole="image"
          resizeMode="contain"
          style={{ height: HEIGHT, width }}
          testID="club-header-logo"
        />
      ) : null}
      <Text style={styles.name} numberOfLines={1}>
        {name}
      </Text>
    </View>
  );
}

const styles = StyleSheet.create({
  row: { flexDirection: 'row', alignItems: 'center', gap: spacing.sm },
  name: { fontSize: 17, fontWeight: '600', color: colors.text },
});
