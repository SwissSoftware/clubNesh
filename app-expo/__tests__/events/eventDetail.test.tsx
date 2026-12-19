import { fireEvent, render, screen, waitFor, within } from '@testing-library/react-native';

import EventDetailScreen from '@/features/events/EventDetailScreen';
import type { EventDetail } from '@/features/events/api';

import { mockFetch } from '../support/fetch';
import { testSession, withSession } from '../support/session';

const signup = (id: string, first: string, extra: object = {}) => ({
  id,
  firstName: first,
  lastName: 'Helfer',
  email: `${first.toLowerCase()}@example.ch`,
  phone: '079 123 45 67',
  comment: null,
  source: 'PUBLIC',
  createdAt: '2027-05-01T08:00:00Z',
  memberId: null,
  memberName: null,
  memberMatch: null,
  ...extra,
});

function event(overrides: Partial<EventDetail> = {}): EventDetail {
  return {
    id: 'ev-1',
    title: 'Sommerfest',
    description: null,
    location: 'Turnhalle Nord',
    startsAt: '2027-06-19T12:00:00Z',
    endsAt: '2027-06-19T22:00:00Z',
    signupDeadline: null,
    status: 'PUBLISHED',
    publicToken: 'tok',
    publicUrl: 'https://app.clubnesh.ch/e/tok',
    purgedAt: null,
    createdAt: '2027-05-01T08:00:00Z',
    taken: 3,
    needed: 5,
    shifts: [
      {
        id: 'kasse',
        task: 'Kasse',
        description: null,
        startsAt: '2027-06-19T16:00:00Z',
        endsAt: '2027-06-19T19:00:00Z',
        needed: 3,
        position: 0,
        taken: 1,
        signups: [signup('s1', 'Ana', { memberId: 'm1', memberName: 'Ana Mitglied', memberMatch: 'MEMBER' })],
      },
      {
        id: 'bar',
        task: 'Bar',
        description: null,
        startsAt: '2027-06-19T16:00:00Z',
        endsAt: '2027-06-19T19:00:00Z',
        needed: 2,
        position: 1,
        taken: 2,
        signups: [signup('s2', 'Ben'), signup('s3', 'Cem', { source: 'ADMIN', email: null })],
      },
    ],
    ...overrides,
  } as EventDetail;
}

describe('Event detail', () => {
  it('highlights under-staffed shifts and marks members', async () => {
    mockFetch({ 'GET /api/events/ev-1': { body: event() } });
    await render(<EventDetailScreen id="ev-1" />, { wrapper: withSession(testSession()) });

    const kasse = await screen.findByTestId('shift-kasse');
    expect(within(kasse).getByText('1/3')).toBeTruthy();
    expect(within(kasse).getByText('Unterbesetzt')).toBeTruthy();
    expect(screen.getByTestId('understaffed-kasse')).toHaveTextContent('Es fehlen noch 2 Personen.');
    expect(within(kasse).getByText('Mitglied: Ana Mitglied')).toBeTruthy();

    const bar = screen.getByTestId('shift-bar');
    expect(within(bar).getByText('2/2')).toBeTruthy();
    expect(within(bar).queryByText('Unterbesetzt')).toBeNull();
    expect(screen.queryByTestId('understaffed-bar')).toBeNull();
    expect(within(bar).getByText('von Hand')).toBeTruthy();
    expect(screen.getByText('Sa, 19.06.2027, 14:00 – So, 20.06.2027, 00:00')).toBeTruthy();
    expect(screen.getByText('https://app.clubnesh.ch/e/tok')).toBeTruthy();
  });

  it('asks before cancelling and before deleting an occupied shift', async () => {
    const { calls } = mockFetch({
      'GET /api/events/ev-1': { body: event() },
      'POST /api/events/ev-1/status': { body: event({ status: 'CANCELLED' }) },
      'DELETE /api/events/ev-1/shifts/bar': { status: 204 },
    });
    await render(<EventDetailScreen id="ev-1" />, { wrapper: withSession(testSession()) });

    await fireEvent.press(await screen.findByTestId('status-CANCELLED'));
    expect(screen.getByText(/Alle 3 Einträge erhalten eine Absage per E-Mail/)).toBeTruthy();
    await fireEvent.press(screen.getByTestId('confirm-ok'));
    await waitFor(() => expect(calls.some((c) => c.method === 'POST' && c.path.endsWith('/status'))).toBe(true));
    expect(JSON.parse(String(calls.find((c) => c.method === 'POST')!.init.body))).toEqual({ status: 'CANCELLED' });
    expect(await screen.findByText('Abgesagt')).toBeTruthy();

    await fireEvent.press(screen.getByTestId('shift-delete-bar'));
    expect(screen.getByText(/In "Bar" sind 2 Personen eingetragen\. Schicht löschen\? Alle erhalten eine E-Mail/)).toBeTruthy();
    await fireEvent.press(screen.getByTestId('confirm-ok'));
    await waitFor(() => expect(calls.some((c) => c.method === 'DELETE')).toBe(true));
    expect(calls.find((c) => c.method === 'DELETE')!.path).toBe('/api/events/ev-1/shifts/bar');
  });

  it('adds a person by phone without mail', async () => {
    const { calls } = mockFetch({
      'GET /api/events/ev-1': { body: event() },
      'POST /api/events/ev-1/shifts/kasse/signups': { status: 201, body: event() },
    });
    await render(<EventDetailScreen id="ev-1" />, { wrapper: withSession(testSession()) });
    await fireEvent.press(await screen.findByTestId('shift-add-signup-kasse'));
    expect(screen.getByTestId('shift-add-signup-bar')).toBeDisabled();

    await fireEvent.press(screen.getByTestId('manual-save'));
    expect(screen.getByText('Bitte E-Mail oder Telefon angeben.')).toBeTruthy();
    await fireEvent.changeText(screen.getAllByLabelText('Vorname')[0], 'Tom');
    await fireEvent.changeText(screen.getAllByLabelText('Telefon')[0], '079 000 00 00');
    await fireEvent.press(screen.getByTestId('manual-save'));
    await waitFor(() => expect(calls.some((c) => c.method === 'POST')).toBe(true));
    expect(JSON.parse(String(calls.find((c) => c.method === 'POST')!.init.body))).toEqual({
      firstName: 'Tom',
      lastName: null,
      email: null,
      phone: '079 000 00 00',
      comment: null,
      sendMail: false,
    });
  });
});
