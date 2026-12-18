import { useState } from 'react';
import { useTranslation } from 'react-i18next';

import { api } from '@/api/client';
import { useSession } from '@/auth/session';
import { useSubmit } from '@/features/groups/util';
import { useLoad } from '@/lib/useLoad';
import { Button, Card, EmptyState, ErrorBanner, ListItem, Loading, Notice, Row, TextField } from '@/ui';

type PlatformClub = { id: string; code: string; name: string; createdAt: string };

/**
 * Platform operator (spec club-tenancy "Verein durch Plattformbetreiber anlegen"): lists all clubs and creates a club
 * with its first admin, who gets an invitation. The operator sees no club data here.
 */
export function PlatformClubs() {
  const { t } = useTranslation();
  const { me, reloadMe } = useSession();
  const clubs = useLoad(() => api.get<PlatformClub[]>('/api/platform/clubs'), []);
  const [name, setName] = useState('');
  const [code, setCode] = useState('');
  const [adminEmail, setAdminEmail] = useState(me?.email ?? '');
  const [created, setCreated] = useState<string | null>(null);
  const submit = useSubmit();

  const create = async () => {
    setCreated(null);
    const club = await submit.run(() =>
      api.post<PlatformClub>('/api/platform/clubs', { name: name.trim(), code: code.trim(), adminEmail: adminEmail.trim() }),
    );
    if (!club) return;
    setCreated(t('platform.created', { name: club.name, email: adminEmail.trim() }));
    setName('');
    setCode('');
    await clubs.reload();
    // If the operator named themselves as admin, the new club appears in the selection above.
    await reloadMe();
  };

  return (
    <>
      <Card title={t('platform.new')}>
        <ErrorBanner error={submit.error} />
        {created ? <Notice tone="success" text={created} /> : null}
        <TextField label={t('platform.name')} value={name} onChangeText={setName} error={submit.fieldErrors.name} />
        <TextField
          label={t('platform.code')}
          value={code}
          onChangeText={setCode}
          error={submit.fieldErrors.code}
          hint={t('platform.codeHint')}
          autoCapitalize="none"
        />
        <TextField
          label={t('platform.adminEmail')}
          value={adminEmail}
          onChangeText={setAdminEmail}
          error={submit.fieldErrors.adminEmail}
          hint={t('platform.adminEmailHint')}
          autoCapitalize="none"
          keyboardType="email-address"
        />
        <Row justify="flex-end">
          <Button label={t('common.create')} onPress={create} loading={submit.busy} testID="platform-club-create" />
        </Row>
      </Card>
      <Card title={t('platform.clubs')}>
        <ErrorBanner error={clubs.error} onRetry={clubs.reload} />
        {clubs.loading && !clubs.data ? <Loading /> : null}
        {clubs.data && !clubs.data.length ? <EmptyState text={t('platform.empty')} /> : null}
        {clubs.data?.map((club) => <ListItem key={club.id} title={club.name} subtitle={club.code} />)}
      </Card>
    </>
  );
}
