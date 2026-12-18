import type { ReactNode } from 'react';
import { Pressable, StyleSheet, Switch, Text, View } from 'react-native';

import { colors, spacing } from './theme';

/** White box around a group of fields or rows. */
export function Card({ children, title, testID }: { children: ReactNode; title?: string; testID?: string }) {
  return (
    <View style={styles.card} testID={testID}>
      {title ? <Text style={styles.cardTitle}>{title}</Text> : null}
      {children}
    </View>
  );
}

export function SectionTitle({ children }: { children: string }) {
  return <Text style={styles.section} accessibilityRole="header">{children}</Text>;
}

/** Horizontal arrangement, wraps on small screens. */
export function Row({ children, justify = 'flex-start' }: { children: ReactNode; justify?: 'flex-start' | 'space-between' | 'flex-end' }) {
  return <View style={[styles.row, { justifyContent: justify }]}>{children}</View>;
}

type ListItemProps = {
  title: string;
  subtitle?: string | null;
  /** Content on the right, e.g. an amount or a badge. */
  right?: ReactNode;
  onPress?: () => void;
  testID?: string;
};

export function ListItem({ title, subtitle, right, onPress, testID }: ListItemProps) {
  const content = (
    <>
      <View style={styles.itemText}>
        <Text style={styles.itemTitle}>{title}</Text>
        {subtitle ? <Text style={styles.itemSubtitle}>{subtitle}</Text> : null}
      </View>
      {right}
    </>
  );
  if (!onPress) {
    return <View style={styles.item} testID={testID}>{content}</View>;
  }
  return (
    <Pressable
      accessibilityRole="button"
      accessibilityLabel={title}
      onPress={onPress}
      testID={testID}
      style={({ pressed }) => [styles.item, pressed && styles.pressed]}
    >
      {content}
    </Pressable>
  );
}

type BadgeTone = 'neutral' | 'info' | 'success' | 'warning' | 'danger';

export function Badge({ label, tone = 'neutral' }: { label: string; tone?: BadgeTone }) {
  return (
    <View style={[styles.badge, badgeTones[tone]]}>
      <Text style={[styles.badgeText, { color: badgeText[tone] }]}>{label}</Text>
    </View>
  );
}

export function SwitchRow({ label, value, onChange, testID }: { label: string; value: boolean; onChange: (value: boolean) => void; testID?: string }) {
  return (
    <View style={styles.switchRow}>
      <Text style={styles.switchLabel}>{label}</Text>
      <Switch
        accessibilityLabel={label}
        value={value}
        onValueChange={onChange}
        trackColor={{ true: colors.accent, false: colors.border }}
        thumbColor={colors.surface}
        testID={testID}
      />
    </View>
  );
}

export function KeyValue({ label, value }: { label: string; value: ReactNode }) {
  return (
    <View style={styles.kv}>
      <Text style={styles.kvLabel}>{label}</Text>
      {typeof value === 'string' || typeof value === 'number' ? <Text style={styles.kvValue}>{value}</Text> : value}
    </View>
  );
}

const badgeTones = StyleSheet.create({
  neutral: { backgroundColor: '#ECF0EF' },
  info: { backgroundColor: colors.selected },
  success: { backgroundColor: colors.accentSoft },
  warning: { backgroundColor: '#FEF3E0' },
  danger: { backgroundColor: '#FCE8E6' },
});

const badgeText: Record<BadgeTone, string> = {
  neutral: colors.muted,
  info: colors.primary,
  success: colors.success,
  warning: colors.warning,
  danger: colors.danger,
};

const styles = StyleSheet.create({
  card: {
    backgroundColor: colors.surface,
    borderRadius: 10,
    borderWidth: 1,
    borderColor: colors.border,
    borderTopWidth: 3,
    borderTopColor: colors.accent,
    padding: spacing.lg,
    gap: spacing.md,
  },
  cardTitle: { fontSize: 17, fontWeight: '700', color: colors.text },
  section: {
    fontSize: 17,
    fontWeight: '700',
    color: colors.text,
    marginTop: spacing.sm,
    borderLeftWidth: 3,
    borderLeftColor: colors.accent,
    paddingLeft: spacing.sm,
  },
  row: { flexDirection: 'row', flexWrap: 'wrap', alignItems: 'center', gap: spacing.sm },
  item: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.md,
    minHeight: 52,
    paddingVertical: spacing.sm,
    paddingHorizontal: spacing.md,
    backgroundColor: colors.surface,
    borderBottomWidth: StyleSheet.hairlineWidth,
    borderBottomColor: colors.border,
  },
  pressed: { backgroundColor: colors.accentSoft },
  itemText: { flex: 1, gap: 2 },
  itemTitle: { fontSize: 16, color: colors.text },
  itemSubtitle: { fontSize: 13, color: colors.muted },
  badge: { borderRadius: 12, paddingHorizontal: spacing.sm, paddingVertical: 2, alignSelf: 'flex-start' },
  badgeText: { fontSize: 12, fontWeight: '600' },
  switchRow: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', gap: spacing.md, minHeight: 44 },
  switchLabel: { flex: 1, fontSize: 15, color: colors.text },
  kv: { flexDirection: 'row', justifyContent: 'space-between', gap: spacing.md, paddingVertical: 2 },
  kvLabel: { color: colors.muted, fontSize: 14 },
  kvValue: { color: colors.text, fontSize: 14, fontWeight: '500', flexShrink: 1, textAlign: 'right' },
});
