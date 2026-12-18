import { useState } from 'react';
import { useTranslation } from 'react-i18next';

import { formatTime } from '@/lib/format';
import { TextField } from '@/ui';

import { parseTime } from './util';

type Props = {
  label: string;
  /** `HH:mm` or null. */
  value: string | null;
  onChange: (time: string | null) => void;
  error?: string | null;
};

/** Time input (`18:00`, also `18.00` or `1800`); reports `HH:mm`, or null while empty or invalid. */
export function TimeField({ label, value, onChange, error }: Props) {
  const { t } = useTranslation();
  const [text, setText] = useState(formatTime(value));
  const [invalid, setInvalid] = useState(false);
  return (
    <TextField
      label={label}
      value={text}
      placeholder="HH:MM"
      keyboardType="numbers-and-punctuation"
      error={error ?? (invalid ? t('groups.invalidTime') : null)}
      onChangeText={(next) => {
        setText(next);
        const parsed = next.trim() ? parseTime(next) : null;
        setInvalid(!!next.trim() && !parsed);
        onChange(parsed);
      }}
    />
  );
}
