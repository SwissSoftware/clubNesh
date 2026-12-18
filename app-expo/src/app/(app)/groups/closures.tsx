import { useState } from 'react';
import { useTranslation } from 'react-i18next';

import { useSession } from '@/auth/session';
import { trainingsApi, type Closure } from '@/features/groups/api';
import { useSubmit } from '@/features/groups/util';
import { formatDate } from '@/lib/format';
import { useLoad } from '@/lib/useLoad';
import { Button, Card, DateField, EmptyState, ErrorBanner, ListItem, Loading, Notice, Row, Screen, TextField, useConfirm } from '@/ui';

/** Holidays and hall closures of the whole club; trainings in them are left out or cancelled. Admin edits. */
export default function ClosuresScreen() {
  const { t } = useTranslation();
  const admin = useSession().hasRole('ADMIN');
  const confirm = useConfirm();
  const { data, error, loading, reload } = useLoad(() => trainingsApi.closures(), []);
  const [label, setLabel] = useState('');
  const [from, setFrom] = useState<string | null>(null);
  const [to, setTo] = useState<string | null>(null);
  const submit = useSubmit();
  const removal = useSubmit();

  const create = async () => {
    if (await submit.run(() => trainingsApi.createClosure(label.trim(), from, to))) {
      setLabel('');
      setFrom(null);
      setTo(null);
      await reload();
    }
  };

  const remove = async (c: Closure) => {
    if (!(await confirm(t('groups.closures.deleteConfirm', { label: c.label }), { danger: true }))) return;
    await removal.run(() => trainingsApi.deleteClosure(c.id));
    await reload();
  };

  return (
    <Screen title={t('groups.closures.title')}>
      {admin ? (
        <Card title={t('groups.closures.new')}>
          <ErrorBanner error={submit.error} />
          <TextField label={t('groups.closures.label')} value={label} onChangeText={setLabel} error={submit.fieldErrors.label} placeholder={t('groups.closures.labelPlaceholder')} />
          <DateField label={t('groups.closures.from')} value={from} onChange={setFrom} error={submit.fieldErrors.fromDate} />
          <DateField label={t('groups.closures.to')} value={to} onChange={setTo} error={submit.fieldErrors.toDate} />
          <Notice text={t('groups.closures.hint')} />
          <Row justify="flex-end">
            <Button label={t('common.create')} onPress={create} loading={submit.busy} testID="closure-create" />
          </Row>
        </Card>
      ) : null}
      <ErrorBanner error={error ?? removal.error} onRetry={error ? reload : undefined} />
      {loading && !data ? <Loading /> : null}
      {data && !data.length ? <EmptyState text={t('groups.closures.empty')} /> : null}
      {data?.length ? (
        <Card>
          {data.map((c) => (
            <ListItem
              key={c.id}
              title={c.label}
              subtitle={`${formatDate(c.fromDate)} – ${formatDate(c.toDate)}`}
              right={
                admin ? (
                  <Button
                    label={t('common.delete')}
                    variant="ghost"
                    compact
                    accessibilityLabel={t('groups.closures.deleteLabel', { label: c.label })}
                    onPress={() => remove(c)}
                  />
                ) : null
              }
            />
          ))}
        </Card>
      ) : null}
    </Screen>
  );
}
