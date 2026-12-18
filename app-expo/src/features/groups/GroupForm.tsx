import { useState } from 'react';
import { useTranslation } from 'react-i18next';

import { Button, Card, ChoiceChips, ErrorBanner, Row, TextField } from '@/ui';

import type { Group, GroupInput, GroupType } from './api';
import { blankToNull, useSubmit } from './util';

type Props = {
  group?: Group;
  /** Saves and resolves with the saved group; errors are shown in the form. */
  onSave: (input: GroupInput) => Promise<unknown>;
  onCancel: () => void;
};

/** Name, type, description, season and place of a group (admin). */
export function GroupForm({ group, onSave, onCancel }: Props) {
  const { t } = useTranslation();
  const [name, setName] = useState(group?.name ?? '');
  const [type, setType] = useState<GroupType>(group?.type ?? 'TRAINING');
  const [description, setDescription] = useState(group?.description ?? '');
  const [season, setSeason] = useState(group?.season ?? '');
  const [location, setLocation] = useState(group?.location ?? '');
  const submit = useSubmit();

  const save = () =>
    submit.run(() =>
      onSave({ name: name.trim(), type, description: blankToNull(description), season: blankToNull(season), location: blankToNull(location) }),
    );

  return (
    <Card>
      <ErrorBanner error={submit.error} />
      <TextField label={t('groups.form.name')} value={name} onChangeText={setName} error={submit.fieldErrors.name} />
      <ChoiceChips
        label={t('groups.form.type')}
        value={type}
        onChange={setType}
        options={[
          { value: 'TRAINING', label: t('groups.type.TRAINING') },
          { value: 'ORGANIZATION', label: t('groups.type.ORGANIZATION') },
        ]}
      />
      <TextField label={t('groups.form.description')} value={description} onChangeText={setDescription} multiline />
      <TextField label={t('groups.form.season')} value={season} onChangeText={setSeason} hint={t('groups.form.seasonHint')} />
      <TextField label={t('groups.form.location')} value={location} onChangeText={setLocation} />
      <Row justify="flex-end">
        <Button label={t('common.cancel')} variant="secondary" onPress={onCancel} />
        <Button label={t('common.save')} onPress={save} loading={submit.busy} testID="group-save" />
      </Row>
    </Card>
  );
}
