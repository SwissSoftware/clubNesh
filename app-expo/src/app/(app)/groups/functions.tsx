import { useState } from 'react';
import { useTranslation } from 'react-i18next';

import { useSession } from '@/auth/session';
import { groupsApi, type GroupFunction } from '@/features/groups/api';
import { useSubmit } from '@/features/groups/util';
import { useLoad } from '@/lib/useLoad';
import { Badge, Button, Card, EmptyState, ErrorBanner, ListItem, Loading, Row, Screen, SwitchRow, TextField, useConfirm } from '@/ui';

/** Functions in groups ("Leiter", "Kassier(in)" …); a leader function moves the member out of the attendance list. */
export default function FunctionsScreen() {
  const { t } = useTranslation();
  const admin = useSession().hasRole('ADMIN');
  const confirm = useConfirm();
  const { data, error, loading, reload } = useLoad(() => groupsApi.functions(), []);
  const [editing, setEditing] = useState<GroupFunction | 'new' | null>(null);
  const remove = useSubmit();

  const del = async (f: GroupFunction) => {
    if (!(await confirm(t('groups.functions.deleteConfirm', { name: f.name }), { danger: true }))) return;
    await remove.run(() => groupsApi.deleteFunction(f.id));
    await reload();
  };

  return (
    <Screen
      title={t('groups.functions.title')}
      actions={admin && editing === null ? <Button label={t('groups.functions.new')} onPress={() => setEditing('new')} /> : null}
    >
      <ErrorBanner error={error ?? remove.error} onRetry={error ? reload : undefined} />
      {editing !== null ? (
        <FunctionForm
          fn={editing === 'new' ? undefined : editing}
          onDone={async () => {
            setEditing(null);
            await reload();
          }}
          onCancel={() => setEditing(null)}
        />
      ) : null}
      {loading && !data ? <Loading /> : null}
      {data && !data.length ? <EmptyState text={t('groups.functions.empty')} /> : null}
      {data?.length ? (
        <Card>
          {data.map((f) => (
            <ListItem
              key={f.id}
              title={f.name}
              subtitle={t('groups.functions.usage', { count: f.usage })}
              onPress={admin ? () => setEditing(f) : undefined}
              right={
                <Row>
                  {f.leader ? <Badge label={t('groups.functions.leader')} tone="info" /> : null}
                  {admin ? (
                    <Button
                      label={t('common.delete')}
                      variant="ghost"
                      compact
                      accessibilityLabel={t('groups.functions.deleteLabel', { name: f.name })}
                      onPress={() => del(f)}
                    />
                  ) : null}
                </Row>
              }
            />
          ))}
        </Card>
      ) : null}
    </Screen>
  );
}

function FunctionForm({ fn, onDone, onCancel }: { fn?: GroupFunction; onDone: () => void; onCancel: () => void }) {
  const { t } = useTranslation();
  const [name, setName] = useState(fn?.name ?? '');
  const [leader, setLeader] = useState(fn?.leader ?? false);
  const submit = useSubmit();
  const save = async () => {
    const saved = await submit.run(() => (fn ? groupsApi.updateFunction(fn.id, name.trim(), leader) : groupsApi.createFunction(name.trim(), leader)));
    if (saved) onDone();
  };
  return (
    <Card title={fn ? t('groups.functions.edit') : t('groups.functions.new')}>
      <ErrorBanner error={submit.error} />
      <TextField label={t('groups.functions.name')} value={name} onChangeText={setName} error={submit.fieldErrors.name} />
      <SwitchRow label={t('groups.functions.leaderSwitch')} value={leader} onChange={setLeader} />
      <Row justify="flex-end">
        <Button label={t('common.cancel')} variant="secondary" onPress={onCancel} />
        <Button label={t('common.save')} onPress={save} loading={submit.busy} />
      </Row>
    </Card>
  );
}
