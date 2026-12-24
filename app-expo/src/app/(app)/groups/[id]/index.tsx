import { router, Stack, useLocalSearchParams } from 'expo-router';
import { useTranslation } from 'react-i18next';

import { useSession } from '@/auth/session';
import { groupsApi, type GroupMember } from '@/features/groups/api';
import { useReloadOnFocus, useSubmit } from '@/features/groups/util';
import { useLoad } from '@/lib/useLoad';
import {
  Badge,
  Button,
  Card,
  Chip,
  EmptyState,
  ErrorBanner,
  KeyValue,
  ListItem,
  Loading,
  Notice,
  Row,
  Screen,
  SectionTitle,
  useConfirm,
} from '@/ui';

/** Group with leaders, participants and trainers; links to the training plan and the attendance report. */
export default function GroupDetailScreen() {
  const { t } = useTranslation();
  const { id } = useLocalSearchParams<{ id: string }>();
  const { hasRole } = useSession();
  const admin = hasRole('ADMIN');
  const confirm = useConfirm();
  const { data, error, loading, reload } = useLoad(() => groupsApi.get(id), [id]);
  const users = useLoad(() => (admin ? groupsApi.users() : Promise.resolve([])), [admin]);
  const action = useSubmit();
  useReloadOnFocus(reload);

  if (!data) {
    return (
      <Screen>
        <ErrorBanner error={error} onRetry={reload} />
        {loading ? <Loading /> : null}
      </Screen>
    );
  }
  const { group } = data;
  const archived = !!group.archivedAt;
  const training = group.type === 'TRAINING';
  const assigned = new Set(group.trainers.map((tr) => tr.userId));
  const candidates = (users.data ?? []).filter((u) => u.roles.includes('TRAINER') && !assigned.has(u.id));

  const run = async (fn: () => Promise<unknown>) => {
    if ((await action.run(fn)) !== undefined) await reload();
  };

  const toggleArchive = async () => {
    const message = archived ? t('groups.detail.unarchiveConfirm', { name: group.name }) : t('groups.detail.archiveConfirm', { name: group.name });
    if (!(await confirm(message, { danger: !archived }))) return;
    await run(() => groupsApi.archive(id, !archived));
  };

  const removeTrainer = async (userId: string, name: string) => {
    if (!(await confirm(t('groups.detail.removeTrainerConfirm', { name }), { danger: true }))) return;
    await run(() => groupsApi.removeTrainer(id, userId));
  };

  const memberItem = (m: GroupMember) => (
    <ListItem
      key={m.membershipId}
      testID={`member-${m.membershipId}`}
      title={m.displayName}
      subtitle={[m.function, m.birthYear ? t('groups.member.birthYear', { year: m.birthYear }) : null, m.guardians.length ? t('groups.member.guardianCount', { count: m.guardians.length }) : null]
        .filter(Boolean)
        .join(' · ')}
      onPress={() => router.push(`/groups/${id}/members/${m.membershipId}`)}
    />
  );

  return (
    <Screen refreshing={loading} onRefresh={reload}>
      <Stack.Screen options={{ title: group.name }} />
      <ErrorBanner error={error ?? action.error} onRetry={error ? reload : undefined} />
      <Card>
        <Row>
          <Badge label={t(`groups.type.${group.type}`)} tone="info" />
          {archived ? <Badge label={t('groups.archived')} tone="warning" /> : null}
        </Row>
        {group.description ? <KeyValue label={t('groups.form.description')} value={group.description} /> : null}
        {group.season ? <KeyValue label={t('groups.form.season')} value={group.season} /> : null}
        {group.location ? <KeyValue label={t('groups.form.location')} value={group.location} /> : null}
        <Row>
          {training ? <Button label={t('groups.detail.plan')} onPress={() => router.push(`/groups/${id}/plan`)} testID="group-plan" /> : null}
          {training ? (
            <Button label={t('groups.detail.report')} variant="secondary" onPress={() => router.push(`/trainings/group-report/${id}`)} />
          ) : null}
          {admin ? <Button label={t('common.edit')} variant="secondary" onPress={() => router.push(`/groups/${id}/edit`)} /> : null}
          {admin ? (
            <Button
              label={archived ? t('groups.detail.unarchive') : t('groups.detail.archive')}
              variant={archived ? 'secondary' : 'danger'}
              loading={action.busy}
              onPress={toggleArchive}
            />
          ) : null}
        </Row>
      </Card>

      <SectionTitle>{t('groups.detail.trainers')}</SectionTitle>
      <Card>
        {group.trainers.length === 0 ? <EmptyState text={t('groups.detail.noTrainers')} /> : null}
        {group.trainers.map((tr) => (
          <ListItem
            key={tr.userId}
            title={tr.displayName ?? tr.email}
            subtitle={tr.displayName ? tr.email : null}
            right={
              admin ? (
                <Button
                  label={t('groups.detail.removeTrainer')}
                  variant="ghost"
                  compact
                  accessibilityLabel={t('groups.detail.removeTrainerLabel', { name: tr.displayName ?? tr.email })}
                  onPress={() => removeTrainer(tr.userId, tr.displayName ?? tr.email)}
                />
              ) : null
            }
          />
        ))}
        {admin && candidates.length ? (
          <>
            <SectionTitle>{t('groups.detail.addTrainer')}</SectionTitle>
            <Row>
              {candidates.map((u) => (
                <Chip key={u.id} label={`+ ${u.displayName ?? u.email}`} selected={false} onPress={() => run(() => groupsApi.addTrainer(id, u.id))} />
              ))}
            </Row>
          </>
        ) : null}
        {admin && users.data && !candidates.length ? <Notice text={t('groups.detail.noTrainerCandidates')} /> : null}
      </Card>

      <SectionTitle>{t('groups.detail.leaders')}</SectionTitle>
      <Card>
        {data.leaders.length ? data.leaders.map(memberItem) : <EmptyState text={t('groups.detail.noLeaders')} />}
      </Card>

      <Row justify="space-between">
        <SectionTitle>{t('groups.detail.participants', { count: data.participants.length })}</SectionTitle>
        {!archived ? (
          <Row>
            <Button label={t('groups.detail.newMember')} compact onPress={() => router.push(`/groups/${id}/new-member`)} testID="group-new-member" />
            {admin ? (
              <Button
                label={t('groups.detail.addMember')}
                variant="secondary"
                compact
                onPress={() => router.push(`/groups/${id}/add-member`)}
                testID="group-add-member"
              />
            ) : null}
          </Row>
        ) : null}
      </Row>
      <Card>
        {data.participants.length ? data.participants.map(memberItem) : <EmptyState text={t('groups.detail.noParticipants')} />}
      </Card>
    </Screen>
  );
}
