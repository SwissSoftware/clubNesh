import { useState, type ComponentProps } from 'react';
import { useTranslation } from 'react-i18next';

import { ApiError } from '@/api/client';
import { Button, Card, ChoiceChips, DateField, ErrorBanner, KeyValue, Notice, SwitchRow, TextField } from '@/ui';

import { membersApi, type CustomField, type Gender, type MemberData, type MemberStatus, type Shipping } from './api';
import { CustomFieldInputs } from './CustomFieldInputs';
import { GuardiansEditor } from './GuardiansEditor';

type TextKey = {
  [K in keyof MemberData]: MemberData[K] extends string | null ? (K extends 'gender' | 'status' | 'shipping' ? never : K) : never;
}[keyof MemberData];

type Props = {
  initial: MemberData;
  fields: CustomField[];
  onSaved: (member: MemberData) => void;
};

/** Client checks that mirror the server's (`MemberService.validate`), so the admin sees them without a round trip. */
export function validateMember(m: MemberData, t: (key: string) => string): Record<string, string> {
  const errors: Record<string, string> = {};
  if (!m.lastName?.trim() && !m.company?.trim()) {
    errors.lastName = t('members.errors.nameOrCompany');
    errors.company = t('members.errors.nameOrCompany');
  }
  if (m.status === 'LEFT' && !m.exitDate) errors.exitDate = t('members.errors.exitDate');
  m.guardians.forEach((g, i) => {
    if (!g.linkedMemberId && !g.name?.trim()) errors[`guardians[${i}].name`] = t('members.errors.guardianName');
  });
  return errors;
}

/** Request body: empty texts become null, a linked guardian carries no contact data of its own. */
export function toBody(m: MemberData): MemberData {
  const body = { ...m } as Record<string, unknown>;
  for (const [key, value] of Object.entries(body)) {
    if (typeof value === 'string' && value.trim() === '') body[key] = null;
  }
  return {
    ...(body as MemberData),
    guardians: m.guardians.map((g) =>
      g.linkedMemberId
        ? { relation: g.relation?.trim() || null, linkedMemberId: g.linkedMemberId, name: null, email: null, phone: null, street: null, postalCode: null, city: null }
        : g,
    ),
    customFields: Object.fromEntries(Object.entries(m.customFields).filter(([, v]) => v.trim() !== '')),
  };
}

/** Create or edit a member (spec "Mitglied erfassen und bearbeiten"). */
export function MemberForm({ initial, fields, onSaved }: Props) {
  const { t } = useTranslation();
  const [member, setMember] = useState<MemberData>(initial);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [error, setError] = useState<unknown>(null);
  const [saving, setSaving] = useState(false);
  const [saved, setSaved] = useState(false);

  const set = <K extends keyof MemberData>(key: K, value: MemberData[K]) => {
    setMember((m) => ({ ...m, [key]: value }));
    setSaved(false);
  };
  const text = (key: TextKey, options: Partial<ComponentProps<typeof TextField>> = {}) => (
    <TextField
      label={t(`members.fields.${key}`)}
      value={member[key] ?? ''}
      onChangeText={(v) => set(key, v)}
      error={errors[key]}
      {...options}
    />
  );
  const date = (key: 'birthDate' | 'entryDate' | 'exitDate') => (
    <DateField label={t(`members.fields.${key}`)} value={member[key]} onChange={(v) => set(key, v)} error={errors[key]} />
  );

  const save = async () => {
    const local = validateMember(member, t);
    setErrors(local);
    setError(null);
    if (Object.keys(local).length) return;
    setSaving(true);
    try {
      const body = toBody(member);
      const result = member.id ? await membersApi.update(member.id, body) : await membersApi.create(body);
      setMember(result);
      setSaved(true);
      onSaved(result);
    } catch (e) {
      if (e instanceof ApiError) setErrors(e.fieldErrors);
      setError(e);
    } finally {
      setSaving(false);
    }
  };

  const hasErrors = Object.keys(errors).length > 0;
  return (
    <>
      <Card title={t('members.sections.person')}>
        {member.number ? <KeyValue label={t('members.fields.number')} value={`#${member.number}`} /> : null}
        {member.externalId ? <KeyValue label={t('members.fields.externalId')} value={member.externalId} /> : null}
        {text('salutation')}
        {text('title')}
        {text('firstName')}
        {text('lastName', { testID: 'field-lastName' })}
        {text('company', { hint: t('members.fields.companyHint') })}
        <ChoiceChips<'' | Gender>
          label={t('members.fields.gender')}
          options={[
            { value: '', label: t('common.none') },
            { value: 'FEMALE', label: t('members.gender.FEMALE') },
            { value: 'MALE', label: t('members.gender.MALE') },
            { value: 'OTHER', label: t('members.gender.OTHER') },
          ]}
          value={member.gender ?? ''}
          onChange={(v) => set('gender', v || null)}
        />
        {date('birthDate')}
        {text('civilStatus')}
        {text('nationality')}
      </Card>

      <Card title={t('members.sections.address')}>
        {text('street')}
        {text('addressExtra')}
        {text('postalCode', { keyboardType: 'number-pad' })}
        {text('city')}
        {text('country')}
      </Card>

      <Card title={t('members.sections.contact')}>
        {text('email', { keyboardType: 'email-address', autoCapitalize: 'none', testID: 'field-email' })}
        {text('emailAlt', { keyboardType: 'email-address', autoCapitalize: 'none' })}
        {text('phoneMobile', { keyboardType: 'phone-pad' })}
        {text('phonePrivate', { keyboardType: 'phone-pad' })}
        {text('phoneBusiness', { keyboardType: 'phone-pad' })}
        {text('fax', { keyboardType: 'phone-pad' })}
        {text('website', { autoCapitalize: 'none' })}
      </Card>

      <Card title={t('members.sections.membership')}>
        <ChoiceChips<MemberStatus>
          label={t('members.fields.status')}
          options={(['ACTIVE', 'PASSIVE', 'LEFT'] as const).map((s) => ({ value: s, label: t(`members.status.${s}`) }))}
          value={member.status}
          onChange={(v) => set('status', v)}
        />
        {date('entryDate')}
        {date('exitDate')}
        {member.status === 'LEFT' ? <Notice text={t('members.form.leftHint')} tone="warning" /> : null}
      </Card>

      <Card title={t('members.sections.billing')}>
        <ChoiceChips<Shipping>
          label={t('members.fields.shipping')}
          options={(['EMAIL', 'POST'] as const).map((s) => ({ value: s, label: t(`members.shipping.${s}`) }))}
          value={member.shipping}
          onChange={(v) => set('shipping', v)}
        />
        <SwitchRow label={t('members.fields.neverRemind')} value={member.neverRemind} onChange={(v) => set('neverRemind', v)} testID="field-neverRemind" />
        {text('iban', { autoCapitalize: 'characters' })}
        {text('bic', { autoCapitalize: 'characters' })}
        {text('accountHolder')}
      </Card>

      <GuardiansEditor guardians={member.guardians} onChange={(g) => set('guardians', g)} memberId={member.id} errors={errors} />

      <CustomFieldInputs fields={fields} values={member.customFields} onChange={(v) => set('customFields', v)} errors={errors} />

      <Card title={t('members.sections.remarks')}>{text('remarks', { multiline: true })}</Card>

      {hasErrors && !error ? <Notice text={t('members.form.fixErrors')} tone="warning" /> : null}
      <ErrorBanner error={error} />
      {saved ? <Notice text={t('common.saved')} tone="success" /> : null}
      <Button label={t('common.save')} onPress={save} loading={saving} testID="member-save" />
    </>
  );
}
