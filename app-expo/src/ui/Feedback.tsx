import { ActivityIndicator, StyleSheet, Text, View } from 'react-native';
import { useTranslation } from 'react-i18next';

import { ApiError } from '@/api/client';

import { Button } from './Button';
import { colors, spacing } from './theme';

/** Text for any error: the server's translated `detail`, or a generic network or error message. */
export function useErrorText(): (error: unknown) => string {
  const { t } = useTranslation();
  return (error) => {
    if (error instanceof ApiError) {
      if (error.isNetworkError) return t('common.errors.network');
      if (error.detail) return error.detail;
      if (error.status === 403) return t('common.errors.forbidden');
      if (error.status === 404) return t('common.errors.notFound');
    }
    return t('common.errors.generic');
  };
}

/** Red box with the error text and an optional retry button. Renders nothing without an error. */
export function ErrorBanner({ error, onRetry }: { error: unknown; onRetry?: () => void }) {
  const { t } = useTranslation();
  const text = useErrorText();
  if (!error) return null;
  return (
    <View style={styles.error} accessibilityRole="alert">
      <Text style={styles.errorText}>{text(error)}</Text>
      {onRetry ? <Button label={t('common.retry')} variant="secondary" compact onPress={onRetry} /> : null}
    </View>
  );
}

export function Notice({ text, tone = 'info' }: { text: string; tone?: 'info' | 'success' | 'warning' }) {
  return (
    <View style={[styles.notice, styles[tone]]}>
      <Text style={styles.noticeText}>{text}</Text>
    </View>
  );
}

export function Loading() {
  return (
    <View style={styles.loading}>
      <ActivityIndicator size="large" color={colors.accent} />
    </View>
  );
}

export function EmptyState({ text }: { text: string }) {
  return <Text style={styles.empty}>{text}</Text>;
}

const styles = StyleSheet.create({
  error: {
    backgroundColor: '#FCE8E6',
    borderColor: colors.danger,
    borderWidth: 1,
    borderRadius: 8,
    padding: spacing.md,
    gap: spacing.sm,
  },
  errorText: { color: colors.danger, fontSize: 14 },
  notice: { borderRadius: 8, padding: spacing.md, borderWidth: 1 },
  info: { backgroundColor: colors.selected, borderColor: colors.primary },
  success: { backgroundColor: colors.accentSoft, borderColor: colors.accent },
  warning: { backgroundColor: '#FEF3E0', borderColor: colors.warning },
  noticeText: { fontSize: 14, color: colors.text },
  loading: { padding: spacing.xl, alignItems: 'center' },
  empty: { padding: spacing.xl, textAlign: 'center', color: colors.muted },
});
