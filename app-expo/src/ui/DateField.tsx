import Ionicons from '@expo/vector-icons/Ionicons';
import { useState } from 'react';
import { Pressable, StyleSheet } from 'react-native';
import { useTranslation } from 'react-i18next';

import { formatDate, parseDate } from '@/lib/format';

import { DatePickerModal } from './DatePickerModal';
import { TextField } from './TextField';
import { colors } from './theme';

type Props = {
  label: string;
  /** ISO date (`2026-12-18`) or null. */
  value: string | null;
  onChange: (iso: string | null) => void;
  error?: string | null;
  testID?: string;
};

/**
 * Date input in Swiss format (`18.12.2026`) with a calendar button; reports ISO dates, or null while empty or invalid.
 * A date chosen in the calendar takes the same path as a typed one.
 */
export function DateField({ label, value, onChange, error, testID }: Props) {
  const { t } = useTranslation();
  const [text, setText] = useState(formatDate(value));
  const [invalid, setInvalid] = useState(false);
  const [calendarOpen, setCalendarOpen] = useState(false);

  // Follow outside changes of the value (e.g. a form reset) without losing what the user is typing.
  const [shown, setShown] = useState(value);
  if (value !== shown) {
    setShown(value);
    if (parseDate(text) !== value) setText(formatDate(value));
  }

  const update = (next: string) => {
    setText(next);
    const parsed = next.trim() ? parseDate(next) : null;
    setInvalid(!!next.trim() && !parsed);
    onChange(parsed);
  };

  return (
    <TextField
      label={label}
      value={text}
      placeholder="TT.MM.JJJJ"
      keyboardType="numbers-and-punctuation"
      testID={testID}
      error={error ?? (invalid ? t('common.errors.invalidDate') : null)}
      onChangeText={update}
      trailing={
        <>
          <Pressable
            accessibilityRole="button"
            accessibilityLabel={t('common.datePicker.open', { label })}
            onPress={() => setCalendarOpen(true)}
            hitSlop={4}
            style={({ pressed }) => [styles.button, pressed && styles.pressed]}
          >
            <Ionicons name="calendar-outline" size={20} color={colors.primary} />
          </Pressable>
          {/* Inside the field, so the DateField stays a single child in `Row` layouts. */}
          <DatePickerModal
            visible={calendarOpen}
            value={parseDate(text)}
            onSelect={(iso) => {
              setCalendarOpen(false);
              update(formatDate(iso));
            }}
            onClose={() => setCalendarOpen(false)}
          />
        </>
      }
    />
  );
}

const styles = StyleSheet.create({
  button: { width: 40, alignSelf: 'stretch', alignItems: 'center', justifyContent: 'center' },
  pressed: { opacity: 0.6 },
});
