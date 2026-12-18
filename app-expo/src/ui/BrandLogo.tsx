import { Image, Platform, StyleSheet, Text } from 'react-native';
import { useTranslation } from 'react-i18next';

import { colors } from './theme';

const LOGO = require('../../assets/brand/clubnesh-logo.png');
// clubnesh-logo.png is 383 × 96 px (2x); shown at half size.
const HEIGHT = 48;
const WIDTH = Math.round((383 / 96) * HEIGHT);

/**
 * ClubNesh product logo above the pages without login and the club selection. Only the web version shows the image
 * for now; on phones the page keeps its text heading (`textFallback`) or shows nothing.
 */
export function BrandLogo({ textFallback = false }: { textFallback?: boolean }) {
  const { t } = useTranslation();
  if (Platform.OS === 'web') {
    return (
      <Image
        source={LOGO}
        accessibilityLabel="ClubNesh"
        accessibilityRole="image"
        resizeMode="contain"
        style={styles.image}
      />
    );
  }
  return textFallback ? <Text style={styles.text}>{t('appTitle')}</Text> : null;
}

const styles = StyleSheet.create({
  image: { width: WIDTH, height: HEIGHT, alignSelf: 'center' },
  text: { fontSize: 32, fontWeight: '800', color: colors.primary, textAlign: 'center' },
});
