import { Stack, useLocalSearchParams } from 'expo-router';
import { useState } from 'react';
import { useTranslation } from 'react-i18next';

import { groupsApi } from '@/features/groups/api';
import { SeriesSection } from '@/features/groups/SeriesSection';
import { TrainingsSection } from '@/features/groups/TrainingsSection';
import { useLoad } from '@/lib/useLoad';
import { ErrorBanner, Loading, Notice, Screen } from '@/ui';

/** Training plan of a group: series and single trainings (admin and the group's trainers). */
export default function PlanScreen() {
  const { t } = useTranslation();
  const { id } = useLocalSearchParams<{ id: string }>();
  const { data, error, reload } = useLoad(() => groupsApi.get(id), [id]);
  // Changing a series changes the trainings; bumping the version reloads them.
  const [version, setVersion] = useState(0);

  if (!data) {
    return (
      <Screen>
        <ErrorBanner error={error} onRetry={reload} />
        {!error ? <Loading /> : null}
      </Screen>
    );
  }
  const { group } = data;
  const editable = !group.archivedAt && group.type === 'TRAINING';
  return (
    <Screen>
      <Stack.Screen options={{ title: t('groups.plan.titleOf', { name: group.name }) }} />
      {group.type !== 'TRAINING' ? <Notice text={t('groups.plan.organization')} tone="warning" /> : null}
      {group.archivedAt ? <Notice text={t('groups.plan.archived')} tone="warning" /> : null}
      {group.type === 'TRAINING' ? (
        <>
          <SeriesSection groupId={id} editable={editable} onChanged={() => setVersion((v) => v + 1)} />
          <TrainingsSection groupId={id} editable={editable} version={version} />
        </>
      ) : null}
    </Screen>
  );
}
