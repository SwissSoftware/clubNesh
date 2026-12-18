import { Pressable, StyleSheet, Text, View } from 'react-native';

import { colors, spacing } from './theme';

export type Option<T extends string> = { value: T; label: string };

type SingleProps<T extends string> = {
  label?: string;
  options: Option<T>[];
  value: T | null;
  onChange: (value: T) => void;
  testID?: string;
};

/** Row of chips with exactly one selected, e.g. for status or format. */
export function ChoiceChips<T extends string>({ label, options, value, onChange, testID }: SingleProps<T>) {
  return (
    <View style={styles.field} testID={testID}>
      {label ? <Text style={styles.label}>{label}</Text> : null}
      <View style={styles.chips} accessibilityRole="radiogroup" accessibilityLabel={label}>
        {options.map((option) => (
          <Chip key={option.value} label={option.label} selected={option.value === value} onPress={() => onChange(option.value)} role="radio" />
        ))}
      </View>
    </View>
  );
}

type MultiProps<T extends string> = {
  label?: string;
  options: Option<T>[];
  values: T[];
  onChange: (values: T[]) => void;
  testID?: string;
};

/** Chips with any number selected, e.g. group selection or roles. */
export function MultiChips<T extends string>({ label, options, values, onChange, testID }: MultiProps<T>) {
  const toggle = (value: T) => onChange(values.includes(value) ? values.filter((v) => v !== value) : [...values, value]);
  return (
    <View style={styles.field} testID={testID}>
      {label ? <Text style={styles.label}>{label}</Text> : null}
      <View style={styles.chips}>
        {options.map((option) => (
          <Chip key={option.value} label={option.label} selected={values.includes(option.value)} onPress={() => toggle(option.value)} role="checkbox" />
        ))}
      </View>
    </View>
  );
}

export function Chip({ label, selected, onPress, role = 'button' }: { label: string; selected: boolean; onPress: () => void; role?: 'radio' | 'checkbox' | 'button' }) {
  return (
    <Pressable
      accessibilityRole={role}
      accessibilityLabel={label}
      // ARIA props: react-native-web ignores `accessibilityState`, so the state would be invisible to screen readers.
      aria-selected={role === 'button' ? selected : undefined}
      aria-checked={role === 'button' ? undefined : selected}
      onPress={onPress}
      style={[styles.chip, selected && styles.chipSelected]}
    >
      <Text style={[styles.chipText, selected && styles.chipTextSelected]}>{label}</Text>
    </Pressable>
  );
}

const styles = StyleSheet.create({
  field: { gap: spacing.xs },
  label: { fontSize: 13, fontWeight: '600', color: colors.muted },
  chips: { flexDirection: 'row', flexWrap: 'wrap', gap: spacing.sm },
  chip: {
    minHeight: 36,
    justifyContent: 'center',
    paddingHorizontal: spacing.md,
    borderRadius: 18,
    borderWidth: 1,
    borderColor: colors.border,
    backgroundColor: colors.surface,
  },
  chipSelected: { backgroundColor: colors.primary, borderColor: colors.primary },
  chipText: { fontSize: 14, color: colors.text },
  chipTextSelected: { color: colors.primaryText, fontWeight: '600' },
});
