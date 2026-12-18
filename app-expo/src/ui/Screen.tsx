import type { ReactNode } from 'react';
import { RefreshControl, ScrollView, StyleSheet, Text, View } from 'react-native';

import { colors, maxContentWidth, spacing } from './theme';

type Props = {
  /** Heading inside the page (the navigation header shows the screen title separately). */
  title?: string;
  /** Buttons next to the heading. */
  actions?: ReactNode;
  children: ReactNode;
  /** Set false for screens that bring their own FlatList. */
  scroll?: boolean;
  refreshing?: boolean;
  onRefresh?: () => void;
  testID?: string;
};

/** Page frame: scrollable, centred with a maximum width on large screens. */
export function Screen({ title, actions, children, scroll = true, refreshing, onRefresh, testID }: Props) {
  const header =
    title || actions ? (
      <View style={styles.header}>
        {title ? <Text style={styles.title} accessibilityRole="header">{title}</Text> : <View />}
        {actions ? <View style={styles.actions}>{actions}</View> : null}
      </View>
    ) : null;
  if (!scroll) {
    return (
      <View style={styles.root} testID={testID}>
        <View style={[styles.content, styles.fill]}>
          {header}
          {children}
        </View>
      </View>
    );
  }
  return (
    <ScrollView
      style={styles.root}
      contentContainerStyle={styles.scrollContent}
      keyboardShouldPersistTaps="handled"
      testID={testID}
      refreshControl={onRefresh ? <RefreshControl refreshing={!!refreshing} onRefresh={onRefresh} /> : undefined}
    >
      <View style={styles.content}>
        {header}
        {children}
      </View>
    </ScrollView>
  );
}

const styles = StyleSheet.create({
  root: { flex: 1, backgroundColor: colors.background },
  scrollContent: { flexGrow: 1 },
  fill: { flex: 1 },
  content: { width: '100%', maxWidth: maxContentWidth, alignSelf: 'center', padding: spacing.lg, gap: spacing.md },
  header: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', flexWrap: 'wrap', gap: spacing.sm },
  title: {
    fontSize: 22,
    fontWeight: '700',
    color: colors.text,
    borderLeftWidth: 4,
    borderLeftColor: colors.accent,
    paddingLeft: spacing.sm,
  },
  actions: { flexDirection: 'row', gap: spacing.sm, flexWrap: 'wrap' },
});
