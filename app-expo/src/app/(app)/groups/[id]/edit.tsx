import { router, useLocalSearchParams } from 'expo-router';

import { groupsApi } from '@/features/groups/api';
import { GroupForm } from '@/features/groups/GroupForm';
import { useLoad } from '@/lib/useLoad';
import { ErrorBanner, Loading, Screen } from '@/ui';

export default function EditGroupScreen() {
  const { id } = useLocalSearchParams<{ id: string }>();
  const { data, error, reload } = useLoad(() => groupsApi.get(id), [id]);
  return (
    <Screen>
      <ErrorBanner error={error} onRetry={reload} />
      {data ? (
        <GroupForm
          group={data.group}
          onCancel={() => router.back()}
          onSave={async (input) => {
            await groupsApi.update(id, input);
            router.back();
          }}
        />
      ) : !error ? (
        <Loading />
      ) : null}
    </Screen>
  );
}
