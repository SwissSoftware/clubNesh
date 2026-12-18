import { useState } from 'react';
import { useTranslation } from 'react-i18next';

import { ApiError } from '@/api/client';
import { useSession } from '@/auth/session';
import { useLoad } from '@/lib/useLoad';
import { Button, Card, ChoiceChips, EmptyState, ErrorBanner, ListItem, Loading, Notice, Screen, TextField, useConfirm } from '@/ui';

import { membersApi, type CustomFieldType } from './api';

const TYPES: CustomFieldType[] = ['TEXT', 'NUMBER', 'DATE', 'CHOICE'];

/** Define the club's own member fields (admin); values are entered on the member form. */
export function CustomFieldsScreen() {
  const { t } = useTranslation();
  const { hasRole } = useSession();
  const isAdmin = hasRole('ADMIN');
  const confirm = useConfirm();
  const fields = useLoad(() => membersApi.customFields(), []);
  const [name, setName] = useState('');
  const [type, setType] = useState<CustomFieldType>('TEXT');
  const [options, setOptions] = useState('');
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [error, setError] = useState<unknown>(null);
  const [busy, setBusy] = useState(false);

  const create = async () => {
    setError(null);
    setErrors({});
    if (!name.trim()) {
      setErrors({ name: t('common.errors.required') });
      return;
    }
    setBusy(true);
    try {
      const list = type === 'CHOICE' ? options.split(',').map((o) => o.trim()).filter(Boolean) : [];
      await membersApi.createCustomField(name.trim(), type, list);
      setName('');
      setOptions('');
      await fields.reload();
    } catch (e) {
      if (e instanceof ApiError) setErrors(e.fieldErrors);
      setError(e);
    } finally {
      setBusy(false);
    }
  };

  const remove = async (id: string, fieldName: string) => {
    if (!(await confirm(t('members.customFields.deleteConfirm', { name: fieldName }), { danger: true, confirmLabel: t('common.delete') }))) return;
    try {
      await membersApi.deleteCustomField(id);
      await fields.reload();
    } catch (e) {
      setError(e);
    }
  };

  return (
    <Screen title={t('members.customFields.title')}>
      <Notice text={t('members.customFields.intro')} />
      <ErrorBanner error={fields.error} onRetry={() => void fields.reload()} />
      {fields.loading && !fields.data ? <Loading /> : null}
      {fields.data?.length === 0 ? <EmptyState text={t('members.customFields.empty')} /> : null}
      {fields.data?.map((f) => (
        <ListItem
          key={f.id}
          title={f.name}
          subtitle={[t(`members.customFields.type.${f.type}`), f.options.join(', ')].filter(Boolean).join(' · ')}
          right={isAdmin ? <Button label={t('common.delete')} variant="ghost" compact onPress={() => remove(f.id, f.name)} /> : undefined}
        />
      ))}
      {isAdmin ? (
        <Card title={t('members.customFields.new')}>
          <TextField label={t('members.customFields.name')} value={name} onChangeText={setName} error={errors.name} placeholder={t('members.customFields.nameHint')} />
          <ChoiceChips
            label={t('members.customFields.typeLabel')}
            options={TYPES.map((v) => ({ value: v, label: t(`members.customFields.type.${v}`) }))}
            value={type}
            onChange={setType}
          />
          {type === 'CHOICE' ? (
            <TextField label={t('members.customFields.options')} value={options} onChangeText={setOptions} hint={t('members.customFields.optionsHint')} />
          ) : null}
          <ErrorBanner error={error} />
          <Button label={t('common.create')} onPress={create} loading={busy} />
        </Card>
      ) : null}
    </Screen>
  );
}
