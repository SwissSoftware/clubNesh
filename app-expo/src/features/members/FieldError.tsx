import { StyleSheet, Text } from 'react-native';

import { colors } from '@/ui';

/** Field error that has no input of its own (e.g. a list or a link). */
export function FieldError({ text }: { text?: string | null }) {
  return text ? <Text style={styles.error} accessibilityRole="alert">{text}</Text> : null;
}

const styles = StyleSheet.create({ error: { fontSize: 13, color: colors.danger } });
