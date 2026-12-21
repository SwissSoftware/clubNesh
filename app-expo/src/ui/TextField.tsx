import type { ReactNode } from 'react';
import { StyleSheet, Text, TextInput, View, type TextInputProps } from 'react-native';

import { colors, spacing } from './theme';

type Props = Omit<TextInputProps, 'style'> & {
  label: string;
  /** Field error, e.g. from `ApiError.fieldErrors`. */
  error?: string | null;
  hint?: string;
  /** Rendered at the right inside the input frame, e.g. an icon button. */
  trailing?: ReactNode;
};

/** Labelled input; the label is also the accessibility label, so tests can find it with `getByLabelText`. */
export function TextField({ label, error, hint, multiline, trailing, ...input }: Props) {
  const textInput = (
    <TextInput
      accessibilityLabel={label}
      placeholderTextColor={colors.muted}
      multiline={multiline}
      style={
        trailing
          ? [styles.inputText, styles.inputInFrame, multiline && styles.multiline]
          : [styles.inputText, styles.frame, multiline && styles.multiline, !!error && styles.inputError]
      }
      {...input}
    />
  );
  return (
    <View style={styles.field}>
      <Text style={styles.label}>{label}</Text>
      {trailing ? (
        <View style={[styles.frame, styles.row, !!error && styles.inputError]}>
          {textInput}
          {trailing}
        </View>
      ) : (
        textInput
      )}
      {error ? <Text style={styles.error}>{error}</Text> : hint ? <Text style={styles.hint}>{hint}</Text> : null}
    </View>
  );
}

const styles = StyleSheet.create({
  field: { gap: spacing.xs },
  label: { fontSize: 13, fontWeight: '600', color: colors.muted },
  frame: {
    minHeight: 44,
    borderWidth: 1,
    borderColor: colors.border,
    borderRadius: 8,
    backgroundColor: colors.surface,
  },
  inputText: {
    paddingHorizontal: spacing.md,
    paddingVertical: spacing.sm,
    fontSize: 16,
    color: colors.text,
  },
  row: { flexDirection: 'row', alignItems: 'center' },
  // flex-basis 0 and minWidth 0 let the input shrink in narrow rows (web inputs have an intrinsic width).
  inputInFrame: { flex: 1, minWidth: 0, minHeight: 42 },
  multiline: { minHeight: 88, textAlignVertical: 'top' },
  inputError: { borderColor: colors.danger },
  error: { fontSize: 13, color: colors.danger },
  hint: { fontSize: 13, color: colors.muted },
});
