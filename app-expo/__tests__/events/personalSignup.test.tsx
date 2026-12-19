import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';

import PersonalSignupScreen from '@/features/events/PersonalSignupScreen';
import type { PersonalView } from '@/features/events/api';

import { mockFetch } from '../support/fetch';
import { testSession, withSession } from '../support/session';

const signedOut = testSession({ status: 'signedOut', me: null, club: null });
const PATH = '/api/public/signups/ptok';

const bar = { shiftId: 'bar', task: 'Bar', startsAt: '2027-06-19T16:00:00Z', endsAt: '2027-06-19T19:00:00Z', canWithdraw: true };
const abbau = { shiftId: 'abbau', task: 'Abbau', startsAt: '2027-06-19T21:00:00Z', endsAt: '2027-06-19T22:00:00Z', canWithdraw: true };

function view(overrides: Partial<PersonalView> = {}): PersonalView {
  return {
    clubName: 'Tanzverein Muster',
    hasLogo: false,
    title: 'Sommerfest',
    location: 'Turnhalle Nord',
    startsAt: '2027-06-19T12:00:00Z',
    endsAt: '2027-06-19T22:00:00Z',
    status: 'PUBLISHED',
    firstName: 'Lea',
    lastName: 'Helfer',
    canWithdraw: true,
    shifts: [bar, abbau],
    ...overrides,
  };
}

describe('Personal link', () => {
  it('shows the own entries and withdraws from one shift or all', async () => {
    const { calls } = mockFetch({
      [`GET ${PATH}`]: { body: view() },
      [`DELETE ${PATH}/shifts/bar`]: { body: view({ shifts: [abbau] }) },
      [`DELETE ${PATH}`]: { body: view({ shifts: [] }) },
    });
    await render(<PersonalSignupScreen token="ptok" />, { wrapper: withSession(signedOut) });

    expect(await screen.findByText('Eingetragen als Lea Helfer')).toBeTruthy();
    expect(screen.getByTestId('withdraw-all')).toBeTruthy();
    await fireEvent.press(screen.getByTestId('withdraw-bar'));
    expect(screen.getByText('Aus der Schicht "Bar" austragen?')).toBeTruthy();
    await fireEvent.press(screen.getByTestId('confirm-ok'));
    await waitFor(() => expect(screen.queryByTestId('personal-shift-bar')).toBeNull());
    expect(screen.getByTestId('personal-shift-abbau')).toBeTruthy();
    expect(calls.find((c) => c.method === 'DELETE')!.path).toBe(`${PATH}/shifts/bar`);
    expect(screen.queryByTestId('withdraw-all')).toBeNull();
  });

  it('after the deadline shows the entries without withdraw buttons and a hint to contact the club', async () => {
    mockFetch({
      [`GET ${PATH}`]: { body: view({ canWithdraw: false, shifts: [{ ...bar, canWithdraw: false }, { ...abbau, canWithdraw: false }] }) },
    });
    await render(<PersonalSignupScreen token="ptok" />, { wrapper: withSession(signedOut) });

    expect(await screen.findByTestId('personal-shift-bar')).toBeTruthy();
    expect(screen.queryByTestId('withdraw-bar')).toBeNull();
    expect(screen.queryByTestId('withdraw-all')).toBeNull();
    expect(screen.getByText('Austragen ist nicht mehr möglich. Bitte melde dich bei Tanzverein Muster.')).toBeTruthy();
  });

  it('says when the link is no longer valid', async () => {
    mockFetch({ [`GET ${PATH}`]: { status: 404, body: { detail: 'x' } } });
    await render(<PersonalSignupScreen token="ptok" />, { wrapper: withSession(signedOut) });
    expect(await screen.findByText('Dieser Link ist ungültig oder abgelaufen.')).toBeTruthy();
  });
});
