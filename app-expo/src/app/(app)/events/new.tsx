import { router } from 'expo-router';

import { eventsApi } from '@/features/events/api';
import { EventForm } from '@/features/events/EventForm';
import { Screen } from '@/ui';

export default function NewEventScreen() {
  return (
    <Screen>
      <EventForm
        onCancel={() => router.back()}
        onSave={async (input) => {
          const event = await eventsApi.create(input);
          router.replace(`/events/${event.id}`);
        }}
      />
    </Screen>
  );
}
