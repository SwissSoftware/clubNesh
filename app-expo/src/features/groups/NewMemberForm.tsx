import { useState, type ComponentProps } from 'react';
import { useTranslation } from 'react-i18next';

import { ApiError } from '@/api/client';
import type { CustomField, Gender, Guardian } from '@/features/members/api';
import { CustomFieldInputs } from '@/features/members/CustomFieldInputs';
import { FieldError } from '@/features/members/FieldError';
import { GuardiansEditor } from '@/features/members/GuardiansEditor';
import { today } from '@/lib/format';
import { Button, Card, ChoiceChips, DateField, ErrorBanner, Notice, Row, TextField } from '@/ui';

import { groupsApi, type Duplicate, type GroupFunction, type NewGroupMember } from './api';
import { blankToNull, useSubmit } from './util';

const NONE = '-';

const TEXTS = ['firstName', 'lastName', 'street', 'addressExtra', 'postalCode', 'city', 'phoneMobile', 'phonePrivate', 'email', 'remarks'] as const;
type TextKey = (typeof TEXTS)[number];

type Props = {
  groupId: string;
  fields: CustomField[];
  functions: GroupFunction[];
  /** The member is in the group now, newly created or an existing one. */
  onSaved: () => void;
  onCancel: () => void;
};

/** The possible duplicate of a 409 answer, or null for every other error. */
function duplicateOf(error: unknown): Duplicate | null {
  const duplicate = error instanceof ApiError && error.status === 409 ? error.properties.duplicate : null;
  return duplicate ? (duplicate as Duplicate) : null;
}

/** Short form for a new member of the group (spec training-groups, "Neues Mitglied in der Gruppe erfassen"). */
export function NewMemberForm({ groupId, fields, functions, onSaved, onCancel }: Props) {
  const { t } = useTranslation();
  const [texts, setTexts] = useState(() => Object.fromEntries(TEXTS.map((k) => [k, ''])) as Record<TextKey, string>);
  const [gender, setGender] = useState<'' | Gender>('');
  const [birthDate, setBirthDate] = useState<string | null>(null);
  const [guardians, setGuardians] = useState<Guardian[]>([]);
  const [customFields, setCustomFields] = useState<Record<string, string>>({});
  const [functionId, setFunctionId] = useState(NONE);
  const [validFrom, setValidFrom] = useState<string | null>(today());
  const [localErrors, setLocalErrors] = useState<Record<string, string>>({});
  const submit = useSubmit();
  const duplicate = duplicateOf(submit.error);
  const errors = { ...submit.fieldErrors, ...localErrors };

  /** The warning belongs to the data that was checked; after a change the server has to check again. */
  const edit = <T,>(set: (value: T) => void) => (value: T) => {
    set(value);
    if (duplicate) submit.reset();
  };

  const text = (key: TextKey, options: Partial<ComponentProps<typeof TextField>> = {}) => (
    <TextField
      label={t(`members.fields.${key}`)}
      value={texts[key]}
      onChangeText={edit((v: string) => setTexts((all) => ({ ...all, [key]: v })))}
      error={errors[key]}
      {...options}
    />
  );

  const validate = () => {
    const found: Record<string, string> = {};
    if (!texts.firstName.trim()) found.firstName = t('groups.newMember.firstNameMissing');
    if (!texts.lastName.trim()) found.lastName = t('groups.newMember.lastNameMissing');
    guardians.forEach((g, i) => {
      if (!g.name?.trim()) found[`guardians[${i}].name`] = t('groups.newMember.guardianNameMissing');
    });
    setLocalErrors(found);
    return Object.keys(found).length === 0;
  };

  const save = async (allowDuplicate: boolean) => {
    if (!validate()) return;
    const input: NewGroupMember = {
      ...(Object.fromEntries(TEXTS.map((k) => [k, blankToNull(texts[k])])) as Record<TextKey, string | null>),
      gender: gender || null,
      birthDate,
      guardians: guardians.map(({ relation, name, email, phone }) => ({ relation, name, email, phone })),
      customFields: Object.fromEntries(Object.entries(customFields).filter(([, v]) => v.trim())),
      functionId: functionId === NONE ? null : functionId,
      validFrom,
      allowDuplicate,
    };
    if (await submit.run(() => groupsApi.createMember(groupId, input))) onSaved();
  };

  const addExisting = async (memberId: string) => {
    const added = await submit.run(() => groupsApi.addMember(groupId, memberId, functionId === NONE ? null : functionId, validFrom));
    if (added) onSaved();
  };

  return (
    <>
      <Notice text={t('groups.newMember.hint')} />
      <Card title={t('groups.newMember.person')}>
        {text('firstName')}
        {text('lastName')}
        <DateField label={t('members.fields.birthDate')} value={birthDate} onChange={edit(setBirthDate)} error={errors.birthDate} />
        <ChoiceChips<'' | Gender>
          label={t('members.fields.gender')}
          options={[
            { value: '', label: t('common.none') },
            { value: 'FEMALE', label: t('members.gender.FEMALE') },
            { value: 'MALE', label: t('members.gender.MALE') },
            { value: 'OTHER', label: t('members.gender.OTHER') },
          ]}
          value={gender}
          onChange={edit(setGender)}
        />
      </Card>

      <Card title={t('groups.newMember.membership')}>
        <ChoiceChips
          label={t('groups.member.function')}
          value={functionId}
          onChange={edit(setFunctionId)}
          options={[{ value: NONE, label: t('common.none') }, ...functions.map((f) => ({ value: f.id, label: f.name }))]}
        />
        <FieldError text={errors.functionId} />
        <DateField label={t('groups.addMember.validFrom')} value={validFrom} onChange={edit(setValidFrom)} error={errors.validFrom} />
      </Card>

      <Card title={t('members.sections.contact')}>
        {text('phoneMobile', { keyboardType: 'phone-pad' })}
        {text('phonePrivate', { keyboardType: 'phone-pad' })}
        {text('email', { keyboardType: 'email-address', autoCapitalize: 'none' })}
      </Card>

      <GuardiansEditor simple guardians={guardians} onChange={edit(setGuardians)} memberId={null} errors={errors} />

      <Card title={t('members.sections.address')}>
        {text('street')}
        {text('addressExtra')}
        {text('postalCode', { keyboardType: 'number-pad' })}
        {text('city')}
      </Card>

      <CustomFieldInputs fields={fields} values={customFields} onChange={edit(setCustomFields)} errors={errors} />

      <Card title={t('members.sections.remarks')}>{text('remarks', { multiline: true })}</Card>

      {duplicate ? (
        <Card title={t('groups.newMember.duplicate.title')} testID="duplicate-warning">
          <Notice
            tone="warning"
            text={t(`groups.newMember.duplicate.${duplicate.state}`, { name: duplicate.displayName, number: duplicate.number })}
          />
          <Row>
            {duplicate.state === 'ASSIGNABLE' ? (
              <Button
                label={t('groups.newMember.duplicate.addExisting')}
                onPress={() => addExisting(duplicate.memberId)}
                testID="duplicate-add-existing"
              />
            ) : null}
            <Button label={t('groups.newMember.duplicate.createAnyway')} variant="secondary" onPress={() => save(true)} testID="duplicate-create" />
            <Button label={t('common.cancel')} variant="ghost" onPress={onCancel} testID="duplicate-cancel" />
          </Row>
        </Card>
      ) : (
        <>
          {Object.keys(localErrors).length ? <Notice text={t('members.form.fixErrors')} tone="warning" /> : null}
          <ErrorBanner error={submit.error} />
          <Button label={t('common.save')} onPress={() => save(false)} loading={submit.busy} testID="new-member-save" />
        </>
      )}
    </>
  );
}
