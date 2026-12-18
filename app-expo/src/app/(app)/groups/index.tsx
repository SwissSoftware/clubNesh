import { router } from 'expo-router';
import { useState } from 'react';
import { useTranslation } from 'react-i18next';

import { useSession } from '@/auth/session';
import { groupsApi, type Group } from '@/features/groups/api';
import { useLoad } from '@/lib/useLoad';
import { Badge, Button, Card, EmptyState, ErrorBanner, ListItem, Loading, Row, Screen, SectionTitle, SwitchRow } from '@/ui';

/** Training and organisation groups; a trainer gets only his own groups from the server. */
export default function GroupsScreen() {
  const { t } = useTranslation();
  const { hasRole } = useSession();
  const admin = hasRole('ADMIN');
  const [archived, setArchived] = useState(false);
  const { data, error, loading, reload } = useLoad(() => groupsApi.list(archived), [archived]);

  const section = (type: Group['type'], title: string) => {
    const groups = (data ?? []).filter((g) => g.type === type);
    if (!groups.length) return null;
    return (
      <>
        <SectionTitle>{title}</SectionTitle>
        <Card>
          {groups.map((g) => (
            <ListItem
              key={g.id}
              testID={`group-${g.id}`}
              title={g.name}
              subtitle={[
                t('groups.list.members', { count: g.memberCount }),
                g.leaders.length ? g.leaders.join(', ') : null,
                g.season,
                g.location,
              ]
                .filter(Boolean)
                .join(' · ')}
              right={g.archivedAt ? <Badge label={t('groups.archived')} /> : null}
              onPress={() => router.push(`/groups/${g.id}`)}
            />
          ))}
        </Card>
      </>
    );
  };

  return (
    <Screen
      refreshing={loading && !!data}
      onRefresh={reload}
      actions={
        <Row>
          {admin ? <Button label={t('groups.list.new')} onPress={() => router.push('/groups/new')} testID="group-new" /> : null}
          {admin ? <Button label={t('groups.functions.title')} variant="secondary" onPress={() => router.push('/groups/functions')} /> : null}
          <Button label={t('groups.closures.title')} variant="secondary" onPress={() => router.push('/groups/closures')} />
        </Row>
      }
    >
      {admin ? <SwitchRow label={t('groups.list.showArchived')} value={archived} onChange={setArchived} /> : null}
      <ErrorBanner error={error} onRetry={reload} />
      {loading && !data ? <Loading /> : null}
      {data && !data.length ? <EmptyState text={t(admin ? 'groups.list.empty' : 'groups.list.emptyTrainer')} /> : null}
      {section('TRAINING', t('groups.list.training'))}
      {section('ORGANIZATION', t('groups.list.organization'))}
    </Screen>
  );
}
