import { useTranslation } from 'react-i18next';

import { Button, Card, KeyValue, Notice, TextField } from '@/ui';

import type { Guardian } from './api';
import { FieldError } from './FieldError';
import { MemberPicker } from './MemberPicker';

const MAX_GUARDIANS = 2;

export function emptyGuardian(): Guardian {
  return { relation: null, linkedMemberId: null, name: null, email: null, phone: null, street: null, postalCode: null, city: null };
}

type Props = {
  guardians: Guardian[];
  onChange: (guardians: Guardian[]) => void;
  /** Id of the edited member, so it cannot be its own guardian. */
  memberId: string | null;
  errors: Record<string, string>;
  /** Only relation, name, e-mail and phone: no address and no link to a member (trainers cannot search members). */
  simple?: boolean;
};

/**
 * One or two guardians (spec "Erziehungsberechtigte"). A guardian who is a member is linked instead of copied; the
 * server then shows that member's current contact data.
 */
export function GuardiansEditor({ guardians, onChange, memberId, errors, simple = false }: Props) {
  const { t } = useTranslation();
  const update = (index: number, patch: Partial<Guardian>) =>
    onChange(guardians.map((g, i) => (i === index ? { ...g, ...patch } : g)));
  const text = (value: string) => (value === '' ? null : value);

  return (
    <Card title={t('members.guardians.title')} testID="guardians">
      {guardians.length === 0 ? <Notice text={t('members.guardians.none')} /> : null}
      <FieldError text={errors.guardians} />
      {guardians.map((g, i) => {
        const err = (field: string) => errors[`guardians[${i}].${field}`];
        const n = i + 1;
        return (
          <Card key={i} testID={`guardian-${i}`}>
            <TextField
              label={t('members.guardians.relation', { n })}
              value={g.relation ?? ''}
              onChangeText={(v) => update(i, { relation: text(v) })}
              placeholder={t('members.guardians.relationHint')}
            />
            {g.linkedMemberId ? (
              <>
                <KeyValue label={t('members.guardians.linked')} value={g.name ?? '–'} />
                {g.email ? <KeyValue label={t('members.fields.email')} value={g.email} /> : null}
                {g.phone ? <KeyValue label={t('members.guardians.phone', { n })} value={g.phone} /> : null}
                <Notice text={t('members.guardians.linkedHint')} />
                <FieldError text={err('linkedMemberId')} />
                <Button label={t('members.guardians.unlink')} variant="secondary" compact onPress={() => update(i, { linkedMemberId: null })} />
              </>
            ) : (
              <>
                {simple ? null : (
                  <MemberPicker
                    label={t('members.guardians.link', { n })}
                    exclude={memberId ? [memberId] : []}
                    onPick={(m) => update(i, { linkedMemberId: m.id, name: m.displayName, email: m.email, phone: m.phoneMobile })}
                  />
                )}
                <TextField label={t('members.guardians.name', { n })} value={g.name ?? ''} onChangeText={(v) => update(i, { name: text(v) })} error={err('name')} />
                <TextField label={t('members.guardians.email', { n })} value={g.email ?? ''} onChangeText={(v) => update(i, { email: text(v) })} keyboardType="email-address" autoCapitalize="none" />
                <TextField label={t('members.guardians.phone', { n })} value={g.phone ?? ''} onChangeText={(v) => update(i, { phone: text(v) })} keyboardType="phone-pad" />
                {simple ? null : (
                  <>
                    <TextField label={t('members.guardians.street', { n })} value={g.street ?? ''} onChangeText={(v) => update(i, { street: text(v) })} />
                    <TextField label={t('members.guardians.postalCode', { n })} value={g.postalCode ?? ''} onChangeText={(v) => update(i, { postalCode: text(v) })} />
                    <TextField label={t('members.guardians.city', { n })} value={g.city ?? ''} onChangeText={(v) => update(i, { city: text(v) })} />
                  </>
                )}
              </>
            )}
            <Button
              label={t('members.guardians.remove', { n })}
              variant="danger"
              compact
              onPress={() => onChange(guardians.filter((_, k) => k !== i))}
            />
          </Card>
        );
      })}
      {guardians.length < MAX_GUARDIANS ? (
        <Button label={t('members.guardians.add')} variant="secondary" onPress={() => onChange([...guardians, emptyGuardian()])} testID="guardian-add" />
      ) : null}
    </Card>
  );
}
