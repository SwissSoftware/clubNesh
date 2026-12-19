/**
 * Checks of the event forms before they go to the server (the server checks again). Errors are translation keys
 * under `events.errors`.
 */
import { fromZurich, shiftTimes } from './time';
import type { EventInput, Shift, ShiftInput } from './api';

export type Errors<K extends string> = Partial<Record<K, string>>;

export type EventFormValues = {
  title: string;
  description: string;
  location: string;
  startDate: string | null;
  startTime: string | null;
  endDate: string | null;
  endTime: string | null;
  deadlineDate: string | null;
  deadlineTime: string | null;
};

export type EventField = 'title' | 'start' | 'end' | 'deadline';

const blank = (s: string | null | undefined) => !s || !s.trim();
const orNull = (s: string) => (s.trim() ? s.trim() : null);

/** The input for the API, or the field errors. */
export function checkEvent(v: EventFormValues): { input: EventInput } | { errors: Errors<EventField> } {
  const errors: Errors<EventField> = {};
  if (blank(v.title)) errors.title = 'required';
  if (!v.startDate || !v.startTime) errors.start = 'required';
  if (!v.endDate || !v.endTime) errors.end = 'required';
  if ((v.deadlineDate && !v.deadlineTime) || (!v.deadlineDate && v.deadlineTime)) errors.deadline = 'dateAndTime';
  const startsAt = v.startDate && v.startTime ? fromZurich(v.startDate, v.startTime) : null;
  const endsAt = v.endDate && v.endTime ? fromZurich(v.endDate, v.endTime) : null;
  if (startsAt && endsAt && endsAt <= startsAt) errors.end = 'endBeforeStart';
  if (Object.keys(errors).length || !startsAt || !endsAt) return { errors };
  return {
    input: {
      title: v.title.trim(),
      description: orNull(v.description),
      location: orNull(v.location),
      startsAt,
      endsAt,
      signupDeadline: v.deadlineDate && v.deadlineTime ? fromZurich(v.deadlineDate, v.deadlineTime) : null,
    },
  };
}

/** Server field → form field. */
export const eventServerFields: Record<string, EventField> = {
  title: 'title',
  startsAt: 'start',
  endsAt: 'end',
  signupDeadline: 'deadline',
};

export type ShiftFormValues = {
  task: string;
  description: string;
  date: string | null;
  from: string | null;
  to: string | null;
  needed: string;
};

export type ShiftField = 'task' | 'date' | 'from' | 'to' | 'needed';

export function checkShift(v: ShiftFormValues): { input: ShiftInput } | { errors: Errors<ShiftField> } {
  const errors: Errors<ShiftField> = {};
  if (blank(v.task)) errors.task = 'required';
  if (!v.date) errors.date = 'required';
  if (!v.from) errors.from = 'required';
  if (!v.to) errors.to = 'required';
  const needed = /^\d+$/.test(v.needed.trim()) ? Number(v.needed.trim()) : NaN;
  if (!(needed >= 1)) errors.needed = 'neededMin';
  if (Object.keys(errors).length || !v.date || !v.from || !v.to) return { errors };
  return { input: { task: v.task.trim(), description: orNull(v.description), ...shiftTimes(v.date, v.from, v.to), needed } };
}

export const shiftServerFields: Record<string, ShiftField> = {
  task: 'task',
  startsAt: 'from',
  endsAt: 'to',
  needed: 'needed',
};

export type SignupFormValues = {
  firstName: string;
  lastName: string;
  email: string;
  phone: string;
  comment: string;
  consent: boolean;
  shiftIds: string[];
};

export type SignupField = 'firstName' | 'lastName' | 'email' | 'phone' | 'consent' | 'shiftIds';

const EMAIL = /^[^@\s]+@[^@\s]+\.[^@\s]+$/;

export const MAX_SHIFTS = 10;

/** The public form: all fields except the comment are required, and the privacy notice must be accepted. */
export function checkSignup(v: SignupFormValues): Errors<SignupField> {
  const errors: Errors<SignupField> = {};
  if (blank(v.firstName)) errors.firstName = 'required';
  if (blank(v.lastName)) errors.lastName = 'required';
  if (blank(v.email)) errors.email = 'required';
  else if (!EMAIL.test(v.email.trim())) errors.email = 'email';
  if (blank(v.phone)) errors.phone = 'required';
  if (!v.consent) errors.consent = 'consent';
  if (!v.shiftIds.length) errors.shiftIds = 'noShift';
  else if (v.shiftIds.length > MAX_SHIFTS) errors.shiftIds = 'tooManyShifts';
  return errors;
}

/** Entry by the admin: a name and e-mail or phone. */
export function checkAdminSignup(v: { firstName: string; lastName: string; email: string; phone: string }): Errors<'name' | 'email'> {
  const errors: Errors<'name' | 'email'> = {};
  if (blank(v.firstName) && blank(v.lastName)) errors.name = 'required';
  if (blank(v.email) && blank(v.phone)) errors.email = 'emailOrPhone';
  else if (!blank(v.email) && !EMAIL.test(v.email.trim())) errors.email = 'email';
  return errors;
}

/** A shift with fewer helpers than needed (spec "Unterbesetzte Schicht erkennen"). */
export function isUnderstaffed(shift: Pick<Shift, 'taken' | 'needed'>): boolean {
  return shift.taken < shift.needed;
}
