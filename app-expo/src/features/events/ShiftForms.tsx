import { useState } from 'react';
import { useTranslation } from 'react-i18next';

import { ApiError } from '@/api/client';
import { TimeField } from '@/features/groups/TimeField';
import { Button, Card, DateField, ErrorBanner, Notice, Row, SwitchRow, TextField } from '@/ui';

import type { AdminSignupInput, Shift, ShiftInput } from './api';
import { toZurich } from './time';
import { checkAdminSignup, checkShift, shiftServerFields, type Errors, type ShiftField, type ShiftFormValues } from './validation';

/** Applies the field errors of a 400 answer; returns true if there were any. */
function serverErrors<F extends string>(e: unknown, fields: Record<string, F>, set: (errors: Errors<F>) => void): boolean {
  if (!(e instanceof ApiError) || !Object.keys(e.fieldErrors).length) return false;
  const mapped: Errors<F> = {};
  for (const [field, text] of Object.entries(e.fieldErrors)) {
    const target = fields[field];
    if (target) mapped[target] = text;
  }
  set(mapped);
  return true;
}

type ShiftFormProps = {
  shift?: Shift;
  /** Suggested date for a new shift: the day of the event. */
  defaultDate: string;
  onSave: (input: ShiftInput) => Promise<unknown>;
  onCancel?: () => void;
};

/** Task, day, from–to (an end before the start lies on the next day), number of people (spec "Schichten verwalten"). */
export function ShiftForm({ shift, defaultDate, onSave, onCancel }: ShiftFormProps) {
  const { t } = useTranslation();
  const empty: ShiftFormValues = { task: '', description: '', date: defaultDate, from: null, to: null, needed: '1' };
  const [values, setValues] = useState<ShiftFormValues>(() =>
    shift
      ? {
          task: shift.task,
          description: shift.description ?? '',
          date: toZurich(shift.startsAt).date,
          from: toZurich(shift.startsAt).time,
          to: toZurich(shift.endsAt).time,
          needed: String(shift.needed),
        }
      : empty,
  );
  const [errors, setErrors] = useState<Errors<ShiftField>>({});
  const [error, setError] = useState<unknown>(null);
  const [busy, setBusy] = useState(false);
  // Date and time fields keep their own text; a new key after adding a shift empties them as well.
  const [round, setRound] = useState(0);
  const set = (patch: Partial<ShiftFormValues>) => setValues((v) => ({ ...v, ...patch }));
  const message = (field: ShiftField) => (errors[field] ? t(`events.errors.${errors[field]}`, { defaultValue: errors[field] }) : null);

  const save = async () => {
    const result = checkShift(values);
    if ('errors' in result) return setErrors(result.errors);
    setErrors({});
    setError(null);
    setBusy(true);
    try {
      await onSave(result.input);
      if (!shift) {
        setValues(empty);
        setRound((r) => r + 1);
      }
    } catch (e) {
      if (!serverErrors(e, shiftServerFields, setErrors)) setError(e);
    } finally {
      setBusy(false);
    }
  };

  return (
    <Card title={shift ? t('events.shift.editTitle') : t('events.shift.newTitle')} testID={shift ? `shift-form-${shift.id}` : 'shift-form'}>
      <TextField label={t('events.shift.task')} value={values.task} onChangeText={(task) => set({ task })} error={message('task')} placeholder={t('events.shift.taskPlaceholder')} />
      <TextField label={t('events.shift.description')} value={values.description} onChangeText={(description) => set({ description })} />
      <DateField key={`date-${round}`} label={t('events.shift.date')} value={values.date} onChange={(date) => set({ date })} error={message('date')} />
      <Row>
        <TimeField key={`from-${round}`} label={t('events.shift.from')} value={values.from} onChange={(from) => set({ from })} error={message('from')} />
        <TimeField key={`to-${round}`} label={t('events.shift.to')} value={values.to} onChange={(to) => set({ to })} error={message('to')} />
        <TextField
          label={t('events.shift.needed')}
          value={values.needed}
          onChangeText={(needed) => set({ needed })}
          keyboardType="number-pad"
          error={message('needed')}
        />
      </Row>
      {values.from && values.to && values.to <= values.from ? <Notice text={t('events.shift.overMidnight')} /> : null}
      <ErrorBanner error={error} />
      <Row justify="flex-end">
        {onCancel ? <Button label={t('common.cancel')} variant="secondary" onPress={onCancel} /> : null}
        <Button label={shift ? t('common.save') : t('events.shift.add')} onPress={save} loading={busy} testID={shift ? 'shift-save' : 'shift-add'} />
      </Row>
    </Card>
  );
}

type SignupFormProps = {
  onSave: (input: AdminSignupInput) => Promise<unknown>;
  onCancel: () => void;
};

/** Entry by the admin, e.g. a promise by phone (spec "Einträge von Hand bearbeiten"). */
export function AdminSignupForm({ onSave, onCancel }: SignupFormProps) {
  const { t } = useTranslation();
  const [firstName, setFirstName] = useState('');
  const [lastName, setLastName] = useState('');
  const [email, setEmail] = useState('');
  const [phone, setPhone] = useState('');
  const [comment, setComment] = useState('');
  const [sendMail, setSendMail] = useState(false);
  const [errors, setErrors] = useState<Errors<'name' | 'email'>>({});
  const [error, setError] = useState<unknown>(null);
  const [busy, setBusy] = useState(false);
  const message = (field: 'name' | 'email') => (errors[field] ? t(`events.errors.${errors[field]}`, { defaultValue: errors[field] }) : null);

  const save = async () => {
    const found = checkAdminSignup({ firstName, lastName, email, phone });
    setErrors(found);
    if (Object.keys(found).length) return;
    setError(null);
    setBusy(true);
    const orNull = (s: string) => (s.trim() ? s.trim() : null);
    try {
      await onSave({
        firstName: orNull(firstName),
        lastName: orNull(lastName),
        email: orNull(email),
        phone: orNull(phone),
        comment: orNull(comment),
        sendMail: sendMail && !!email.trim(),
      });
    } catch (e) {
      if (!serverErrors(e, { lastName: 'name', email: 'email' } as Record<string, 'name' | 'email'>, setErrors)) setError(e);
    } finally {
      setBusy(false);
    }
  };

  return (
    <Card title={t('events.manual.title')} testID="manual-signup">
      <Row>
        <TextField label={t('events.signupForm.firstName')} value={firstName} onChangeText={setFirstName} error={message('name')} />
        <TextField label={t('events.signupForm.lastName')} value={lastName} onChangeText={setLastName} />
      </Row>
      <Row>
        <TextField label={t('events.signupForm.email')} value={email} onChangeText={setEmail} keyboardType="email-address" autoCapitalize="none" error={message('email')} />
        <TextField label={t('events.signupForm.phone')} value={phone} onChangeText={setPhone} keyboardType="phone-pad" />
      </Row>
      <TextField label={t('events.signupForm.comment')} value={comment} onChangeText={setComment} />
      <SwitchRow label={t('events.manual.sendMail')} value={sendMail} onChange={setSendMail} />
      <ErrorBanner error={error} />
      <Row justify="flex-end">
        <Button label={t('common.cancel')} variant="secondary" onPress={onCancel} />
        <Button label={t('events.manual.save')} onPress={save} loading={busy} testID="manual-save" />
      </Row>
    </Card>
  );
}
