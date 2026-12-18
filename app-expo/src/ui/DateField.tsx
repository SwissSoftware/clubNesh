import { useState } from 'react';
import { useTranslation } from 'react-i18next';

import { formatDate, parseDate } from '@/lib/format';

import { TextField } from './TextField';

type Props = {
  label: string;
  /** ISO date (`2026-12-18`) or null. */
  value: string | null;
  onChange: (iso: string | null) => void;
  error?: string | null;
  testID?: string;
};

/** Date input in Swiss format (`18.12.2026`); reports ISO dates, or null while empty or invalid. */
export function DateField({ label, value, onChange, error, testID }: Props) {
  const { t } = useTranslation();
  const [text, setText] = useState(formatDate(value));
  const [invalid, setInvalid] = useState(false);

  // Follow outside changes of the value (e.g. a form reset) without losing what the user is typing.
  const [shown, setShown] = useState(value);
  if (value !== shown) {
    setShown(value);
    if (parseDate(text) !== value) setText(formatDate(value));
  }

  return (
    <TextField
      label={label}
      value={text}
      placeholder="TT.MM.JJJJ"
      keyboardType="numbers-and-punctuation"
      testID={testID}
      error={error ?? (invalid ? t('common.errors.invalidDate') : null)}
      onChangeText={(next) => {
        setText(next);
        const parsed = next.trim() ? parseDate(next) : null;
        setInvalid(!!next.trim() && !parsed);
        onChange(parsed);
      }}
    />
  );
}
