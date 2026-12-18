import { Image, StyleSheet, Text, View } from 'react-native';
import { useTranslation } from 'react-i18next';

import { useSession } from '@/auth/session';
import { colors, spacing } from '@/ui';

import { useClubLogo } from './ClubLogoProvider';

const MARK = require('../../../assets/brand/clubnesh-mark-96.png');
const HEIGHT = 32;
const MAX_WIDTH = 120;

/** Header of the start page: the ClubNesh mark, then the club's logo (if any) and its name. */
export function ClubHeaderTitle() {
  const { t } = useTranslation();
  const { club } = useSession();
  const { uri, aspectRatio } = useClubLogo();
  const name = club?.name ?? t('appTitle');
  // Follows the logo's aspect ratio, at most MAX_WIDTH; `contain` keeps it undistorted while unknown.
  const width = aspectRatio ? Math.min(MAX_WIDTH, Math.round(aspectRatio * HEIGHT)) : MAX_WIDTH;

  return (
    <View style={styles.row}>
      <Image source={MARK} accessibilityLabel="ClubNesh" accessibilityRole="image" style={styles.mark} testID="clubnesh-mark" />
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
  mark: { width: HEIGHT, height: HEIGHT },
  name: { fontSize: 17, fontWeight: '600', color: colors.text },
});
