import { Stack, router } from 'expo-router';
import { useState } from 'react';
import { useTranslation } from 'react-i18next';

import { useSession } from '@/auth/session';
import { useLoad } from '@/lib/useLoad';
import { Badge, Button, Card, ErrorBanner, ListItem, Loading, Notice, Row, Screen, TextField, useConfirm } from '@/ui';

import { emptyMember, membersApi, type CustomField, type MemberData } from './api';
import { MemberForm } from './MemberForm';
import { MemberView } from './MemberView';

type Outcome = { kind: 'deleted' } | { kind: 'anonymized' } | null;

/** Member detail: edit form for admins, read-only view for the treasurer; `id` "new" creates a member. */
export function MemberDetailScreen({ id }: { id: string }) {
  const { t } = useTranslation();
  const { hasRole } = useSession();
  const isAdmin = hasRole('ADMIN');
  const isNew = id === 'new';

  const member = useLoad<MemberData>(() => (isNew ? Promise.resolve(emptyMember()) : membersApi.get(id)), [id]);
  const fields = useLoad<CustomField[]>(() => membersApi.customFields(), []);
  const [outcome, setOutcome] = useState<Outcome>(null);
  const [formKey, setFormKey] = useState(0);

  const title = isNew ? t('members.detail.newTitle') : member.data?.displayName || t('members.detail.title');

  if (outcome?.kind === 'deleted') {
    return (
      <Screen>
        <Stack.Screen options={{ title: t('members.detail.title') }} />
        <Notice text={t('members.delete.deleted')} tone="success" />
        <Button label={t('members.detail.backToList')} onPress={() => router.replace('/members')} />
      </Screen>
    );
  }

  return (
    <Screen title={title}>
      <Stack.Screen options={{ title }} />
      <ErrorBanner error={member.error ?? fields.error} onRetry={() => void (member.reload(), fields.reload())} />
      {member.loading || fields.loading ? <Loading /> : null}
      {outcome?.kind === 'anonymized' ? <Notice text={t('members.delete.anonymized')} tone="warning" /> : null}
      {member.data && fields.data ? (
        <>
          {!isNew ? <Memberships member={member.data} /> : null}
          {isAdmin ? (
            <MemberForm
              key={formKey}
              initial={member.data}
              fields={fields.data}
              onSaved={(saved) => {
                if (isNew && saved.id) router.replace(`/members/${saved.id}`);
                else member.setData(saved);
              }}
            />
          ) : (
            <MemberView member={member.data} fields={fields.data} />
          )}
          {isAdmin && !isNew ? (
            <AdminActions
              member={member.data}
              onDeleted={(result) => {
                if (result.deleted) setOutcome({ kind: 'deleted' });
                else {
                  setOutcome({ kind: 'anonymized' });
                  void member.reload().then(() => setFormKey((k) => k + 1));
                }
              }}
            />
          ) : null}
        </>
      ) : null}
    </Screen>
  );
}

/** Current groups with function and the household; links to the group and the household. */
function Memberships({ member }: { member: MemberData }) {
  const { t } = useTranslation();
  return (
    <Card title={t('members.detail.groups')}>
      {member.groups.length === 0 ? <Notice text={t('members.detail.noGroups')} /> : null}
      {member.groups.map((g) => (
        <ListItem
          key={`${g.groupId}-${g.function ?? ''}`}
          title={g.function ? `${g.group} (${g.function})` : g.group}
          right={g.leader ? <Badge label={t('members.detail.leader')} tone="info" /> : undefined}
          onPress={() => router.push(`/groups/${g.groupId}`)}
        />
      ))}
      {member.householdId ? (
        <Row>
          <Button label={t('members.detail.household')} variant="secondary" compact onPress={() => router.push(`/members?householdId=${member.householdId}`)} />
          <Button label={t('members.households.title')} variant="ghost" compact onPress={() => router.push('/members/households')} />
        </Row>
      ) : null}
    </Card>
  );
}

function AdminActions({ member, onDeleted }: { member: MemberData; onDeleted: (r: { deleted: boolean; anonymized: boolean }) => void }) {
  const { t } = useTranslation();
  const confirm = useConfirm();
  const [email, setEmail] = useState(member.email ?? '');
  const [busy, setBusy] = useState<'invite' | 'delete' | null>(null);
  const [error, setError] = useState<unknown>(null);
  const [invited, setInvited] = useState<string | null>(null);
  const leads = member.groups.some((g) => g.leader);

  const invite = async () => {
    setBusy('invite');
    setError(null);
    try {
      const groups = await membersApi.inviteTrainer(member.id!, email.trim() || null);
      setInvited(t('members.invite.done', { groups: groups.map((g) => g.name).join(', ') }));
    } catch (e) {
      setError(e);
    } finally {
      setBusy(null);
    }
  };

  const remove = async () => {
    const ok = await confirm(t('members.delete.confirm', { name: member.displayName }), {
      title: t('members.delete.title'),
      confirmLabel: t('common.delete'),
      danger: true,
    });
    if (!ok) return;
    setBusy('delete');
    setError(null);
    try {
      onDeleted(await membersApi.remove(member.id!));
    } catch (e) {
      setError(e);
    } finally {
      setBusy(null);
    }
  };

  return (
    <Card title={t('members.detail.actions')}>
      {leads && member.status !== 'LEFT' ? (
        <>
          <Notice text={t('members.invite.hint')} />
          <TextField label={t('members.invite.email')} value={email} onChangeText={setEmail} keyboardType="email-address" autoCapitalize="none" />
          <Button label={t('members.invite.button')} variant="secondary" onPress={invite} loading={busy === 'invite'} testID="member-invite" />
          {invited ? <Notice text={invited} tone="success" /> : null}
        </>
      ) : null}
      <ErrorBanner error={error} />
      <Button label={t('members.delete.button')} variant="danger" onPress={remove} loading={busy === 'delete'} testID="member-delete" />
    </Card>
  );
}
