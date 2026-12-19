import { useState } from 'react';
import { useTranslation } from 'react-i18next';

import { ApiError } from '@/api/client';
import { TimeField } from '@/features/groups/TimeField';
import { Button, Card, DateField, ErrorBanner, Row, TextField } from '@/ui';

import type { EventDetail, EventInput } from './api';
import { toZurich } from './time';
import { checkEvent, eventServerFields, type Errors, type EventField, type EventFormValues } from './validation';

function initial(event?: EventDetail): EventFormValues {
  const start = event ? toZurich(event.startsAt) : null;
  const end = event ? toZurich(event.endsAt) : null;
  const deadline = event?.signupDeadline ? toZurich(event.signupDeadline) : null;
  return {
    title: event?.title ?? '',
    description: event?.description ?? '',
    location: event?.location ?? '',
    startDate: start?.date ?? null,
    startTime: start?.time ?? null,
    endDate: end?.date ?? null,
    endTime: end?.time ?? null,
    deadlineDate: deadline?.date ?? null,
    deadlineTime: deadline?.time ?? null,
  };
}

type Props = {
  event?: EventDetail;
  onSave: (input: EventInput) => Promise<unknown>;
  onCancel: () => void;
};

/** Title, description, place, start and end in Swiss time, optional signup deadline (spec "Anlässe verwalten"). */
export function EventForm({ event, onSave, onCancel }: Props) {
  const { t } = useTranslation();
  const [values, setValues] = useState(() => initial(event));
  const [errors, setErrors] = useState<Errors<EventField>>({});
  const [error, setError] = useState<unknown>(null);
  const [busy, setBusy] = useState(false);
  const set = (patch: Partial<EventFormValues>) => setValues((v) => ({ ...v, ...patch }));
  const message = (field: EventField) => (errors[field] ? t(`events.errors.${errors[field]}`, { defaultValue: errors[field] }) : null);

  const save = async () => {
    const result = checkEvent(values);
    if ('errors' in result) return setErrors(result.errors);
    setErrors({});
    setError(null);
    setBusy(true);
    try {
      await onSave(result.input);
    } catch (e) {
      if (e instanceof ApiError && Object.keys(e.fieldErrors).length) {
        const mapped: Errors<EventField> = {};
        for (const [field, text] of Object.entries(e.fieldErrors)) {
          const target = eventServerFields[field];
          if (target) mapped[target] = text;
        }
        setErrors(mapped);
      }
      setError(e);
    } finally {
      setBusy(false);
    }
  };

  return (
    <Card title={event ? t('events.form.editTitle') : t('events.form.newTitle')} testID="event-form">
      <TextField label={t('events.form.title')} value={values.title} onChangeText={(title) => set({ title })} error={message('title')} />
      <TextField label={t('events.form.location')} value={values.location} onChangeText={(location) => set({ location })} />
      <TextField
        label={t('events.form.description')}
        value={values.description}
        onChangeText={(description) => set({ description })}
        multiline
      />
      <Row>
        <DateField label={t('events.form.startDate')} value={values.startDate} onChange={(startDate) =>
            // The end date follows the start date until it is set separately (also while the year is still typed).
            set({ startDate, endDate: !values.endDate || values.endDate === values.startDate ? startDate : values.endDate })
          } error={message('start')} />
        <TimeField label={t('events.form.startTime')} value={values.startTime} onChange={(startTime) => set({ startTime })} />
      </Row>
      <Row>
        <DateField label={t('events.form.endDate')} value={values.endDate} onChange={(endDate) => set({ endDate })} error={message('end')} />
        <TimeField label={t('events.form.endTime')} value={values.endTime} onChange={(endTime) => set({ endTime })} />
      </Row>
      <Row>
        <DateField label={t('events.form.deadlineDate')} value={values.deadlineDate} onChange={(deadlineDate) => set({ deadlineDate })} error={message('deadline')} />
        <TimeField label={t('events.form.deadlineTime')} value={values.deadlineTime} onChange={(deadlineTime) => set({ deadlineTime })} />
      </Row>
      <ErrorBanner error={Object.keys(errors).length ? null : error} />
      <Row justify="flex-end">
        <Button label={t('common.cancel')} variant="secondary" onPress={onCancel} />
        <Button label={t('common.save')} onPress={save} loading={busy} testID="event-save" />
      </Row>
    </Card>
  );
}
