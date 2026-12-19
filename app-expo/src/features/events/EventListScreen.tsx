import { router } from 'expo-router';
import { useTranslation } from 'react-i18next';

import { useSession } from '@/auth/session';
import { Badge, Button, Card, EmptyState, ErrorBanner, ListItem, Loading, Row, Screen } from '@/ui';

import { useEvents } from './api';
import { STATUS_TONE } from './labels';
import { formatRange } from './time';

/** Events of the club with status, date and total occupancy (admins only). */
export default function EventListScreen() {
  const { t, i18n } = useTranslation();
  const { hasRole } = useSession();
  const admin = hasRole('ADMIN');
  const { data, error, loading, reload } = useEvents();

  if (!admin) return <Screen><EmptyState text={t('events.adminOnly')} /></Screen>;

  return (
    <Screen
      title={t('events.list.title')}
      actions={<Button label={t('events.list.new')} onPress={() => router.push('/events/new')} testID="event-new" />}
      refreshing={loading}
      onRefresh={() => void reload()}
    >
      <ErrorBanner error={error} onRetry={() => void reload()} />
      {loading && !data ? <Loading /> : null}
      {data && !data.length ? <EmptyState text={t('events.list.empty')} /> : null}
      {data?.length ? (
        <Card>
          {data.map((e) => (
            <ListItem
              key={e.id}
              testID={`event-${e.id}`}
              title={e.title}
              subtitle={[formatRange(e.startsAt, e.endsAt, i18n.language), e.location].filter(Boolean).join(' · ')}
              onPress={() => router.push(`/events/${e.id}`)}
              right={
                <Row>
                  <Badge label={t('events.occupancy', { taken: e.taken, needed: e.needed })} tone={e.taken < e.needed ? 'warning' : 'success'} />
                  <Badge label={t(`events.status.${e.status}`)} tone={STATUS_TONE[e.status]} />
                </Row>
              }
            />
          ))}
        </Card>
      ) : null}
    </Screen>
  );
}
