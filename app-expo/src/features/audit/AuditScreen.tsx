import { useState } from 'react';
import { Text } from 'react-native';
import { useTranslation } from 'react-i18next';

import { useSession } from '@/auth/session';
import { formatDateTime } from '@/lib/format';
import { useLoad } from '@/lib/useLoad';
import { Badge, Button, Card, ChoiceChips, EmptyState, ErrorBanner, Loading, Notice, Row, Screen, colors } from '@/ui';

import { AUDIT_ACTIONS, auditApi, detailPairs } from './api';

const PAGE = 50;
const ALL = 'all';

/** `/club/audit`: the club's audit log for admins, newest first. */
export default function AuditScreen() {
  const { t } = useTranslation();
  const { hasRole } = useSession();
  if (!hasRole('ADMIN')) {
    return (
      <Screen>
        <Notice tone="warning" text={t('audit.adminOnly')} />
      </Screen>
    );
  }
  return <AuditLog />;
}

function AuditLog() {
  const { t } = useTranslation();
  const [action, setAction] = useState<string>(ALL);
  const [limit, setLimit] = useState(PAGE);
  const { data, error, loading, reload } = useLoad(() => auditApi.list(limit, action === ALL ? null : action), [limit, action]);

  return (
    <Screen onRefresh={reload} refreshing={loading}>
      <ChoiceChips
        label={t('audit.filter')}
        options={[{ value: ALL, label: t('common.all') }, ...AUDIT_ACTIONS.map((a) => ({ value: a, label: t(`audit.action.${a}`) }))]}
        value={action}
        onChange={(a) => {
          setAction(a);
          setLimit(PAGE);
        }}
        testID="audit-filter"
      />
      <ErrorBanner error={error} onRetry={reload} />
      {loading && !data ? <Loading /> : null}
      {data && data.length === 0 ? <EmptyState text={t('audit.empty')} /> : null}
      {data?.map((entry) => (
        <Card key={entry.id} testID={`audit-${entry.id}`}>
          <Row justify="space-between">
            <Badge tone="info" label={t(`audit.action.${entry.action}`, { defaultValue: entry.action })} />
            <Text style={{ color: colors.muted }}>{formatDateTime(entry.createdAt)}</Text>
          </Row>
          {entry.target ? <Text style={{ fontWeight: '600' }}>{entry.target}</Text> : null}
          <Text style={{ color: colors.muted }}>{entry.userEmail ?? t('audit.system')}</Text>
          {detailPairs(entry.details).map(([key, value]) => (
            <Text key={key || value} style={{ fontSize: 13 }}>
              {key ? `${t(`audit.detail.${key}`, { defaultValue: key })}: ${value}` : value}
            </Text>
          ))}
        </Card>
      ))}
      {data && data.length >= limit && limit < 1000 ? (
        <Button
          variant="secondary"
          label={t('audit.loadMore')}
          loading={loading}
          onPress={() => setLimit(Math.min(limit + PAGE, 1000))}
          testID="audit-more"
        />
      ) : null}
    </Screen>
  );
}
