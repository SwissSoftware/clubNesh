import { useTranslation } from 'react-i18next';

import { formatDate } from '@/lib/format';
import { Card, KeyValue } from '@/ui';

import type { CustomField, MemberData } from './api';

/** Read-only member data (treasurer): the same sections as the form, without inputs. */
export function MemberView({ member, fields }: { member: MemberData; fields: CustomField[] }) {
  const { t } = useTranslation();
  const rows = (keys: (keyof MemberData)[]) =>
    keys.map((key) => {
      const value = member[key];
      if (value === null || value === '' || value === undefined) return null;
      const shown = key.endsWith('Date') ? formatDate(value as string) : String(value);
      return <KeyValue key={key} label={t(`members.fields.${key}`)} value={shown} />;
    });

  return (
    <>
      <Card title={t('members.sections.person')}>
        <KeyValue label={t('members.fields.number')} value={`#${member.number}`} />
        {rows(['externalId', 'salutation', 'title', 'firstName', 'lastName', 'company'])}
        {member.gender ? <KeyValue label={t('members.fields.gender')} value={t(`members.gender.${member.gender}`)} /> : null}
        {rows(['birthDate', 'civilStatus', 'nationality'])}
      </Card>
      <Card title={t('members.sections.address')}>{rows(['street', 'addressExtra', 'postalCode', 'city', 'country'])}</Card>
      <Card title={t('members.sections.contact')}>
        {rows(['email', 'emailAlt', 'phoneMobile', 'phonePrivate', 'phoneBusiness', 'fax', 'website'])}
      </Card>
      <Card title={t('members.sections.membership')}>
        <KeyValue label={t('members.fields.status')} value={t(`members.status.${member.status}`)} />
        {rows(['entryDate', 'exitDate'])}
      </Card>
      <Card title={t('members.sections.billing')}>
        <KeyValue label={t('members.fields.shipping')} value={t(`members.shipping.${member.shipping}`)} />
        <KeyValue label={t('members.fields.neverRemind')} value={member.neverRemind ? t('common.yes') : t('common.no')} />
        {rows(['iban', 'bic', 'accountHolder'])}
      </Card>
      {member.guardians.length ? (
        <Card title={t('members.guardians.title')}>
          {member.guardians.map((g, i) => (
            <KeyValue
              key={i}
              label={g.relation || t('members.guardians.title')}
              value={[g.name, g.email, g.phone, [g.street, [g.postalCode, g.city].filter(Boolean).join(' ')].filter(Boolean).join(', ')]
                .filter(Boolean)
                .join(' · ')}
            />
          ))}
        </Card>
      ) : null}
      {fields.length ? (
        <Card title={t('members.sections.custom')}>
          {fields.map((f) => (
            <KeyValue
              key={f.id}
              label={f.name}
              value={f.type === 'DATE' ? formatDate(member.customFields[f.name]) || '–' : member.customFields[f.name] ?? '–'}
            />
          ))}
        </Card>
      ) : null}
      {member.remarks ? (
        <Card title={t('members.sections.remarks')}>
          <KeyValue label={t('members.fields.remarks')} value={member.remarks} />
        </Card>
      ) : null}
    </>
  );
}
