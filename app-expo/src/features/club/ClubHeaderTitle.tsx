import { useContext } from 'react';
import { Image, Platform, StyleSheet, Text, useWindowDimensions, View } from 'react-native';
import { SafeAreaInsetsContext } from 'react-native-safe-area-context';
import { useTranslation } from 'react-i18next';

import { useSession } from '@/auth/session';
import { colors, spacing, useHeaderBrandWidth } from '@/ui';

import { useClubLogo } from './ClubLogoProvider';
import { clubNameFontSize, MIN_CLUB_NAME_FONT_SIZE } from './clubNameFontSize';

const HEIGHT = 32;
const MAX_WIDTH = 120;
/** Margin the navigation header puts on both sides of the title. */
const TITLE_MARGIN = 16;
/** Extra margin of the navigation header on both sides on wider iPhones and iPads. */
const IOS_HEADER_MARGIN = 5;

/** Width available to the start page title next to the ClubNesh logo. */
export function useClubHeaderTitleWidth(): number {
  const { width } = useWindowDimensions();
  const insets = useContext(SafeAreaInsetsContext);
  const brand = useHeaderBrandWidth();
  const left = insets?.left ?? 0;
  const right = insets?.right ?? 0;
  // iOS centres the title, so the room for the ClubNesh logo is needed on both sides.
  const reserved =
    Platform.OS === 'ios'
      ? 2 * (Math.max(left, right) + brand + TITLE_MARGIN + IOS_HEADER_MARGIN)
      : left + right + brand + 2 * TITLE_MARGIN;
  return Math.max(0, width - reserved);
}

/**
 * Title of the start page header: the club's logo (if any, web only) and its name. A long name gets a smaller font,
 * then a second line. The ClubNesh logo is on the right (`HeaderBrand`).
 */
export function ClubHeaderTitle() {
  const { t } = useTranslation();
  const { club } = useSession();
  const { uri, aspectRatio } = useClubLogo();
  const titleWidth = useClubHeaderTitleWidth();
  const name = club?.name ?? t('appTitle');
  // Follows the logo's aspect ratio, at most MAX_WIDTH; `contain` keeps it undistorted while unknown.
  const width = aspectRatio ? Math.min(MAX_WIDTH, Math.round(aspectRatio * HEIGHT)) : MAX_WIDTH;
  const nameWidth = titleWidth - (uri ? width + spacing.sm : 0);
  // Same size as the library's own titles in the apps.
  const fontSize = clubNameFontSize(name, nameWidth, Platform.OS === 'android' ? 20 : 17);

  return (
    <View style={styles.row}>
      {uri ? (
        <Image
          source={{ uri }}
          accessibilityLabel={t('club.logo.alt', { club: name })}
          accessibilityRole="image"
          resizeMode="contain"
          style={{ height: HEIGHT, width, flexShrink: 0 }}
          testID="club-header-logo"
        />
      ) : null}
      <Text role="heading" style={[styles.name, { fontSize }]} numberOfLines={fontSize > MIN_CLUB_NAME_FONT_SIZE ? 1 : 2}>
        {name}
      </Text>
    </View>
  );
}

const styles = StyleSheet.create({
  row: { flexDirection: 'row', alignItems: 'center', gap: spacing.sm, flexShrink: 1 },
  name: { fontWeight: '600', color: colors.text, flexShrink: 1 },
});
