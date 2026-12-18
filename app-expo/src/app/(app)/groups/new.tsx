import { router } from 'expo-router';

import { groupsApi } from '@/features/groups/api';
import { GroupForm } from '@/features/groups/GroupForm';
import { Screen } from '@/ui';

export default function NewGroupScreen() {
  return (
    <Screen>
      <GroupForm
        onCancel={() => router.back()}
        onSave={async (input) => {
          const group = await groupsApi.create(input);
          router.replace(`/groups/${group.id}`);
        }}
      />
    </Screen>
  );
}
