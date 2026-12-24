import { router, useLocalSearchParams } from 'expo-router';

import { groupsApi } from '@/features/groups/api';
import { NewMemberForm } from '@/features/groups/NewMemberForm';
import { membersApi } from '@/features/members/api';
import { useLoad } from '@/lib/useLoad';
import { ErrorBanner, Loading, Screen } from '@/ui';

/** Creates a new member in the group (admin and the group's trainers). */
export default function NewMemberScreen() {
  const { id } = useLocalSearchParams<{ id: string }>();
  const { data, error, loading, reload } = useLoad(async () => {
    const [fields, functions] = await Promise.all([membersApi.customFields(), groupsApi.functions()]);
    return { fields, functions };
  }, []);

  return (
    <Screen>
      <ErrorBanner error={error} onRetry={reload} />
      {loading && !data ? <Loading /> : null}
      {data ? (
        <NewMemberForm groupId={id} fields={data.fields} functions={data.functions} onSaved={() => router.back()} onCancel={() => router.back()} />
      ) : null}
    </Screen>
  );
}
