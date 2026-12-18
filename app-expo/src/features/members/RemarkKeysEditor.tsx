import { useState } from 'react';
import { useTranslation } from 'react-i18next';

import { ApiError } from '@/api/client';
import { Button, Card, ChoiceChips, ErrorBanner, Loading, Notice, Row, TextField } from '@/ui';

import { membersApi, type RemarkKey, type RemarkTarget } from './api';
import { FieldError } from './FieldError';

const TARGETS: RemarkTarget[] = ['GUARDIAN', 'CUSTOM_FIELD', 'REMARK'];

/** Which "Schlüssel: Wert" lines in Clubdesk remarks become guardians or custom fields. */
export function RemarkKeysEditor() {
  const { t } = useTranslation();
  const [keys, setKeys] = useState<RemarkKey[] | null>(null);
  const [open, setOpen] = useState(false);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [error, setError] = useState<unknown>(null);
  const [busy, setBusy] = useState(false);
  const [saved, setSaved] = useState(false);

  const load = async () => {
    setOpen(true);
    setError(null);
    try {
      setKeys(await membersApi.remarkKeys());
    } catch (e) {
      setError(e);
    }
  };

  const update = (i: number, patch: Partial<RemarkKey>) => {
    setSaved(false);
    setKeys((list) => list!.map((k, n) => (n === i ? { ...k, ...patch } : k)));
  };

  const save = async () => {
    if (!keys) return;
    setBusy(true);
    setErrors({});
    setError(null);
    try {
      setKeys(await membersApi.saveRemarkKeys(keys.map((k) => ({ ...k, value: k.target === 'REMARK' ? null : k.value }))));
      setSaved(true);
    } catch (e) {
      if (e instanceof ApiError) setErrors(e.fieldErrors);
      setError(e);
    } finally {
      setBusy(false);
    }
  };

  if (!open) {
    return (
      <Card title={t('members.remarkKeys.title')}>
        <Notice text={t('members.remarkKeys.intro')} />
        <Button label={t('members.remarkKeys.open')} variant="secondary" onPress={load} />
      </Card>
    );
  }

  return (
    <Card title={t('members.remarkKeys.title')} testID="remark-keys">
      <Notice text={t('members.remarkKeys.intro')} />
      {!keys && !error ? <Loading /> : null}
      {keys?.map((k, i) => (
        <Card key={i}>
          <TextField label={t('members.remarkKeys.key')} value={k.key} onChangeText={(v) => update(i, { key: v })} error={errors[`keys[${i}].key`]} />
          <ChoiceChips
            label={t('members.remarkKeys.target')}
            options={TARGETS.map((v) => ({ value: v, label: t(`members.remarkKeys.targets.${v}`) }))}
            value={k.target}
            onChange={(target) => update(i, { target })}
          />
          <FieldError text={errors[`keys[${i}].target`]} />
          {k.target !== 'REMARK' ? (
            <TextField
              label={k.target === 'GUARDIAN' ? t('members.remarkKeys.relation') : t('members.remarkKeys.field')}
              value={k.value ?? ''}
              onChangeText={(v) => update(i, { value: v })}
              error={errors[`keys[${i}].value`]}
            />
          ) : null}
          <Button label={t('common.delete')} variant="ghost" compact onPress={() => setKeys((list) => list!.filter((_, n) => n !== i))} />
        </Card>
      ))}
      <FieldError text={errors.keys} />
      <ErrorBanner error={error} />
      {saved ? <Notice text={t('common.saved')} tone="success" /> : null}
      {keys ? (
        <Row>
          <Button label={t('common.add')} variant="secondary" onPress={() => setKeys((list) => [...(list ?? []), { key: '', target: 'GUARDIAN', value: '' }])} />
          <Button label={t('common.save')} onPress={save} loading={busy} />
        </Row>
      ) : null}
    </Card>
  );
}
