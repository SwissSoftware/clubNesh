import { formatRange, fromZurich, shiftTimes, toZurich } from '@/features/events/time';
import { checkAdminSignup, checkEvent, checkShift, checkSignup, isUnderstaffed } from '@/features/events/validation';

const event = {
  title: 'Sommerfest',
  description: '',
  location: ' Turnhalle ',
  startDate: '2027-06-19',
  startTime: '14:00',
  endDate: '2027-06-20',
  endTime: '00:00',
  deadlineDate: null,
  deadlineTime: null,
};

describe('Swiss time', () => {
  it('converts summer and winter time independent of the device', () => {
    expect(fromZurich('2027-06-19', '18:00')).toBe('2027-06-19T16:00:00.000Z');
    expect(fromZurich('2027-01-10', '18:00')).toBe('2027-01-10T17:00:00.000Z');
    expect(toZurich('2027-06-19T22:00:00Z')).toEqual({ date: '2027-06-20', time: '00:00' });
    expect(formatRange('2027-06-19T16:00:00Z', '2027-06-19T19:00:00Z')).toBe('Sa, 19.06.2027, 18:00–21:00');
    expect(formatRange('2027-06-19T21:00:00Z', '2027-06-19T22:30:00Z')).toBe('Sa, 19.06.2027, 23:00 – So, 20.06.2027, 00:30');
  });

  it('puts the end of a shift over midnight on the next day', () => {
    expect(shiftTimes('2027-06-19', '23:00', '01:00')).toEqual({
      startsAt: '2027-06-19T21:00:00.000Z',
      endsAt: '2027-06-19T23:00:00.000Z',
    });
  });
});

describe('event form', () => {
  it('builds the input with Swiss times', () => {
    expect(checkEvent(event)).toEqual({
      input: {
        title: 'Sommerfest',
        description: null,
        location: 'Turnhalle',
        startsAt: '2027-06-19T12:00:00.000Z',
        endsAt: '2027-06-19T22:00:00.000Z',
        signupDeadline: null,
      },
    });
  });

  it('rejects a missing title and an end before the start at the end field', () => {
    expect(checkEvent({ ...event, title: ' ', endDate: '2027-06-19', endTime: '13:00' })).toEqual({
      errors: { title: 'required', end: 'endBeforeStart' },
    });
    expect(checkEvent({ ...event, startTime: null, deadlineDate: '2027-06-01' })).toEqual({
      errors: { start: 'required', deadline: 'dateAndTime' },
    });
  });

  it('checks shifts and entries', () => {
    expect(checkShift({ task: '', description: '', date: '2027-06-19', from: '18:00', to: null, needed: '0' })).toEqual({
      errors: { task: 'required', to: 'required', needed: 'neededMin' },
    });
    expect(checkSignup({ firstName: 'Lea', lastName: '', email: 'kein-mail', phone: '', comment: '', consent: false, shiftIds: [] })).toEqual({
      lastName: 'required',
      email: 'email',
      phone: 'required',
      consent: 'consent',
      shiftIds: 'noShift',
    });
    expect(checkAdminSignup({ firstName: 'Tom', lastName: '', email: '', phone: '079' })).toEqual({});
    expect(checkAdminSignup({ firstName: '', lastName: '', email: '', phone: '' })).toEqual({ name: 'required', email: 'emailOrPhone' });
    expect(isUnderstaffed({ taken: 1, needed: 3 })).toBe(true);
    expect(isUnderstaffed({ taken: 3, needed: 3 })).toBe(false);
  });
});
