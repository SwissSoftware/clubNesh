import { useTranslation } from 'react-i18next';

import { Card, ChoiceChips, DateField, TextField } from '@/ui';

import type { CustomField } from './api';

type Props = {
  fields: CustomField[];
  values: Record<string, string>;
  onChange: (values: Record<string, string>) => void;
  errors: Record<string, string>;
};

/** Inputs for the club's own fields (spec "Zusatzfelder"), one per field type. */
export function CustomFieldInputs({ fields, values, onChange, errors }: Props) {
  const { t } = useTranslation();
  if (fields.length === 0) return null;
  const set = (name: string, value: string | null) => {
    const next = { ...values };
    if (value) next[name] = value;
    else delete next[name];
    onChange(next);
  };

  return (
    <Card title={t('members.sections.custom')} testID="custom-fields">
      {fields.map((field) => {
        const value = values[field.name] ?? '';
        const error = errors[`customFields.${field.name}`];
        switch (field.type) {
          case 'DATE':
            return <DateField key={field.id} label={field.name} value={value || null} onChange={(v) => set(field.name, v)} error={error} />;
          case 'CHOICE':
            return (
              <ChoiceChips
                key={field.id}
                label={field.name}
                options={[{ value: '', label: t('common.none') }, ...field.options.map((o) => ({ value: o, label: o }))]}
                value={value}
                onChange={(v) => set(field.name, v)}
              />
            );
          default:
            return (
              <TextField
                key={field.id}
                label={field.name}
                value={value}
                onChangeText={(v) => set(field.name, v)}
                keyboardType={field.type === 'NUMBER' ? 'decimal-pad' : 'default'}
                error={error}
              />
            );
        }
      })}
    </Card>
  );
}
