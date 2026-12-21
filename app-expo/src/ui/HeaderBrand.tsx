import { Image, Platform, StyleSheet } from 'react-native';

import { spacing } from './theme';

const LOGO = require('../../assets/brand/clubnesh-logo.png');
const MARK = require('../../assets/brand/clubnesh-mark-96.png');
const HEIGHT = 28;
// clubnesh-logo.png is 383 × 96 px; keep its aspect ratio at the header height.
const LOGO_WIDTH = Math.round((383 / 96) * HEIGHT);

/**
 * ClubNesh logo on the right of every header after login. The web version shows the logo with lettering; the
 * Android and iOS apps show only the mark.
 */
export function HeaderBrand() {
  const web = Platform.OS === 'web';
  return (
    <Image
      source={web ? LOGO : MARK}
      accessibilityLabel="ClubNesh"
      accessibilityRole="image"
      resizeMode="contain"
      style={web ? styles.logo : styles.mark}
      testID="header-brand"
    />
  );
}

const styles = StyleSheet.create({
  logo: { width: LOGO_WIDTH, height: HEIGHT, marginRight: spacing.md },
  mark: { width: HEIGHT, height: HEIGHT, marginRight: spacing.md },
});
