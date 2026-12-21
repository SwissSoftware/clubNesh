import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';

import PublicEventScreen from '@/features/events/PublicEventScreen';
import type { PublicEvent } from '@/features/events/api';

import { mockFetch } from '../support/fetch';
import { testSession, withSession } from '../support/session';

const signedOut = testSession({ status: 'signedOut', me: null, club: null });

function event(overrides: Partial<PublicEvent> = {}): PublicEvent {
  return {
    clubName: 'Tanzverein Muster',
    hasLogo: false,
    title: 'Sommerfest',
    description: 'Unser Fest',
    location: 'Turnhalle Nord',
    startsAt: '2027-06-19T12:00:00Z',
    endsAt: '2027-06-19T22:00:00Z',
    signupDeadline: null,
    status: 'PUBLISHED',
    acceptsSignups: true,
    retentionDays: 90,
    shifts: [
      { id: 'bar', task: 'Bar', description: null, startsAt: '2027-06-19T16:00:00Z', endsAt: '2027-06-19T19:00:00Z', needed: 4, taken: 1, free: 3, open: true },
      { id: 'kasse', task: 'Kasse', description: null, startsAt: '2027-06-19T16:00:00Z', endsAt: '2027-06-19T19:00:00Z', needed: 2, taken: 2, free: 0, open: false },
    ],
    ...overrides,
  };
}

const PATH = '/api/public/events/tok';

async function fillForm() {
  await fireEvent.changeText(screen.getByLabelText('Vorname'), 'Lea');
  await fireEvent.changeText(screen.getByLabelText('Nachname'), 'Helfer');
  await fireEvent.changeText(screen.getByLabelText('E-Mail'), 'lea@example.ch');
  await fireEvent.changeText(screen.getByLabelText('Telefon'), '079 123 45 67');
  await fireEvent.press(screen.getByTestId('public-shift-bar'));
  await fireEvent(screen.getByTestId('consent'), 'valueChange', true);
}

describe('Public event page', () => {
  it('shows the club, the event and free places without login', async () => {
    const { calls } = mockFetch({ [`GET ${PATH}`]: { body: event({ hasLogo: true }) } });
    await render(<PublicEventScreen token="tok" />, { wrapper: withSession(signedOut) });

    expect(await screen.findByText('Tanzverein Muster')).toBeTruthy();
    expect(screen.getByText('Sommerfest')).toBeTruthy();
    expect(screen.getByText('noch 3 von 4 frei')).toBeTruthy();
    expect(screen.getByText('voll')).toBeTruthy();
    expect(screen.getByTestId('public-shift-kasse')).toBeDisabled();
    expect(screen.getByTestId('club-logo').props.source).toEqual({ uri: 'http://localhost:8090/api/public/events/tok/logo' });
    expect(screen.getByText(/90 Tage nach dem Anlass werden sie automatisch gelöscht/)).toBeTruthy();
    expect(screen.getByTestId('honeypot', { includeHiddenElements: true })).toBeTruthy();
    // No session headers on the public API.
    expect((calls[0].init.headers as Record<string, string>).Authorization).toBeUndefined();
  });

  it('marks missing fields and the missing consent, then signs up', async () => {
    const { calls } = mockFetch({
      [`GET ${PATH}`]: { body: event() },
      [`POST ${PATH}/signups`]: {
        status: 201,
        body: { shifts: [{ shiftId: 'bar', task: 'Bar', startsAt: '2027-06-19T16:00:00Z', endsAt: '2027-06-19T19:00:00Z', canWithdraw: true }] },
      },
    });
    await render(<PublicEventScreen token="tok" />, { wrapper: withSession(signedOut) });
    await screen.findByTestId('signup-form');

    await fireEvent.changeText(screen.getByLabelText('E-Mail'), 'kein-mail');
    await fireEvent.press(screen.getByTestId('signup-submit'));
    expect(screen.getAllByText('Pflichtfeld.')).toHaveLength(3);
    expect(screen.getByText('Bitte eine gültige E-Mail-Adresse angeben.')).toBeTruthy();
    expect(screen.getByText('Bitte dem Datenschutzhinweis zustimmen.')).toBeTruthy();
    expect(screen.getByText('Bitte mindestens eine Schicht wählen.')).toBeTruthy();
    expect(calls.filter((c) => c.method === 'POST')).toHaveLength(0);

    await fillForm();
    await fireEvent.press(screen.getByTestId('signup-submit'));

    expect(await screen.findByTestId('signup-done')).toBeTruthy();
    expect(screen.getByText(/Eine Bestätigung ist an lea@example\.ch unterwegs\. • Bar: Sa, 19\.06\.2027, 18:00–21:00/)).toBeTruthy();
    const post = calls.find((c) => c.method === 'POST')!;
    expect(JSON.parse(String(post.init.body))).toEqual({
      firstName: 'Lea',
      lastName: 'Helfer',
      email: 'lea@example.ch',
      phone: '079 123 45 67',
      comment: null,
      consent: true,
      shiftIds: ['bar'],
      website: '',
    });
  });

  it('reports a shift that became full and a double entry', async () => {
    let answer: { status: number; body: { detail: string; fullShiftIds: string[]; duplicateShiftIds: string[] } } = { status: 409, body: { detail: 'Eine gewählte Schicht ist inzwischen voll. Es wurde nichts gespeichert.', fullShiftIds: ['bar'], duplicateShiftIds: [] } };
    mockFetch({ [`GET ${PATH}`]: { body: event() }, [`POST ${PATH}/signups`]: () => answer });
    await render(<PublicEventScreen token="tok" />, { wrapper: withSession(signedOut) });
    await screen.findByTestId('signup-form');
    await fillForm();
    await fireEvent.press(screen.getByTestId('signup-submit'));
    expect(await screen.findByText('Eine gewählte Schicht ist inzwischen voll. Es wurde nichts gespeichert.')).toBeTruthy();
    // The full shift was deselected.
    expect(screen.getByTestId('public-shift-bar')).not.toBeChecked();

    answer = { status: 409, body: { detail: 'Mit dieser E-Mail-Adresse besteht bereits ein Eintrag in dieser Schicht.', fullShiftIds: [], duplicateShiftIds: ['bar'] } };
    await fireEvent.press(screen.getByTestId('public-shift-bar'));
    await fireEvent.press(screen.getByTestId('signup-submit'));
    expect(await screen.findByText('Mit dieser E-Mail-Adresse besteht bereits ein Eintrag in dieser Schicht.')).toBeTruthy();
  });

  it('shows closed and cancelled events without form', async () => {
    mockFetch({ [`GET ${PATH}`]: { body: event({ status: 'CLOSED', acceptsSignups: false }) } });
    const view = await render(<PublicEventScreen token="tok" />, { wrapper: withSession(signedOut) });
    expect(await screen.findByText('Für diesen Anlass sind keine Einträge mehr möglich.')).toBeTruthy();
    expect(screen.queryByTestId('signup-form')).toBeNull();
    expect(screen.getByText('Bar')).toBeTruthy();
    await view.unmount();

    mockFetch({ [`GET ${PATH}`]: { body: event({ status: 'CANCELLED', acceptsSignups: false }) } });
    await render(<PublicEventScreen token="tok" />, { wrapper: withSession(signedOut) });
    expect(await screen.findByText('Dieser Anlass wurde abgesagt.')).toBeTruthy();
    expect(screen.queryByTestId('signup-form')).toBeNull();
  });

  it('says "not found" for drafts and unknown links', async () => {
    mockFetch({ [`GET ${PATH}`]: { status: 404, body: { detail: 'Anlass nicht gefunden.' } } });
    await render(<PublicEventScreen token="tok" />, { wrapper: withSession(signedOut) });
    expect(await screen.findByText('Anlass nicht gefunden. Bitte prüfe den Link oder frage beim Verein nach.')).toBeTruthy();
    await waitFor(() => expect(screen.queryByTestId('signup-form')).toBeNull());
  });
});
