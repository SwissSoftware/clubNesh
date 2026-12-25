import { Image, Platform, StyleSheet } from 'react-native';

import { spacing } from './theme';
import { useCompactLayout } from './useCompactLayout';

const LOGO = require('../../assets/brand/clubnesh-logo.png');
const MARK = require('../../assets/brand/clubnesh-mark-96.png');
const HEIGHT = 28;
// clubnesh-logo.png is 383 × 96 px; keep its aspect ratio at the header height.
const LOGO_WIDTH = Math.round((383 / 96) * HEIGHT);

/** Lettering only on large screens of the web version; `Platform.OS` is read on render, not when this file loads. */
function useLettering(): boolean {
  const compact = useCompactLayout();
  return Platform.OS === 'web' && !compact;
}

/** Width that `HeaderBrand` takes up in the header, including its margin, so titles can leave room for it. */
export function useHeaderBrandWidth(): number {
  return (useLettering() ? LOGO_WIDTH : HEIGHT) + spacing.md;
}

/**
 * ClubNesh logo on the right of every header after login. Large screens of the web version show the logo with
 * lettering; small screens and the Android and iOS apps show only the mark.
 */
export function HeaderBrand() {
  const lettering = useLettering();
  return (
    <Image
      source={lettering ? LOGO : MARK}
      accessibilityLabel="ClubNesh"
      accessibilityRole="image"
      resizeMode="contain"
      style={lettering ? styles.logo : styles.mark}
      testID="header-brand"
    />
  );
}

const styles = StyleSheet.create({
  logo: { width: LOGO_WIDTH, height: HEIGHT, marginRight: spacing.md },
  mark: { width: HEIGHT, height: HEIGHT, marginRight: spacing.md },
});
