import { Text, View } from 'react-native';
import { useTranslation } from 'react-i18next';

import { ChoiceChips, TextField, colors, spacing } from '@/ui';

import type { Mapping } from './api';

type ColumnKey = 'dateColumn' | 'amountColumn' | 'creditColumn' | 'textColumn' | 'payerColumn' | 'referenceColumn';

/** Date is required; either amount (signed) or credit (credits only) must be set; the rest is optional. */
const COLUMNS: { key: ColumnKey; required?: boolean }[] = [
  { key: 'dateColumn', required: true },
  { key: 'creditColumn' },
  { key: 'amountColumn' },
  { key: 'textColumn' },
  { key: 'payerColumn' },
  { key: 'referenceColumn' },
];

type Props = {
  header: string[];
  mapping: Mapping;
  onChange: (mapping: Mapping) => void;
  errors: Record<string, string>;
};

/** Column mapping of a bank CSV; saved per account by the backend on the first import. */
export function MappingEditor({ header, mapping, onChange, errors }: Props) {
  const { t } = useTranslation();
  const set = (patch: Partial<Mapping>) => onChange({ ...mapping, ...patch });
  return (
    <View style={{ gap: spacing.md }}>
      {COLUMNS.map(({ key, required }) => (
        <View key={key} style={{ gap: spacing.xs }}>
          <ChoiceChips
            label={t(`payments.mapping.${key}`)}
            options={[...(required ? [] : [{ value: '', label: t('payments.mapping.unused') }]), ...header.map((h) => ({ value: h, label: h }))]}
            value={mapping[key] ?? ''}
            onChange={(value) => set({ [key]: value === '' ? null : value })}
            testID={`mapping-${key}`}
          />
          {errors[key] ? <Text style={{ color: colors.danger }}>{errors[key]}</Text> : null}
        </View>
      ))}
      <TextField
        label={t('payments.mapping.dateFormat')}
        hint={t('payments.mapping.dateFormatHint')}
        value={mapping.dateFormat ?? ''}
        onChangeText={(dateFormat) => set({ dateFormat })}
        error={errors.dateFormat}
        autoCapitalize="none"
      />
      <TextField
        label={t('payments.mapping.decimalSeparator')}
        value={mapping.decimalSeparator ?? ''}
        onChangeText={(decimalSeparator) => set({ decimalSeparator })}
        error={errors.decimalSeparator}
        maxLength={1}
      />
      <TextField
        label={t('payments.mapping.thousandsSeparator')}
        hint={t('payments.mapping.thousandsSeparatorHint')}
        value={mapping.thousandsSeparator ?? ''}
        onChangeText={(thousandsSeparator) => set({ thousandsSeparator })}
        error={errors.thousandsSeparator}
        maxLength={1}
      />
    </View>
  );
}
