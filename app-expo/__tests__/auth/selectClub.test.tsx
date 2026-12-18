import { fireEvent, render, screen } from '@testing-library/react-native';

import SelectClubScreen from '@/app/select-club';
import type { Me } from '@/auth/types';

import { testSession, withSession } from '../support/session';

const twoClubs: Me = {
  id: 'user-1',
  email: 'anna@example.ch',
  displayName: 'Anna',
  platformOperator: false,
  clubs: [
    { id: 'club-a', code: 'tva', name: 'Turnverein A', roles: ['ADMIN'] },
    { id: 'club-b', code: 'tvb', name: 'Tanzclub B', roles: ['TRAINER', 'TREASURER'] },
  ],
  activeClubId: null,
  roles: [],
};

describe('SelectClubScreen', () => {
  it('lists every club with the roles and selects the pressed one', async () => {
    const session = testSession({ me: twoClubs, club: null });
    await render(<SelectClubScreen />, { wrapper: withSession(session) });

    expect(screen.getByText('Turnverein A')).toBeTruthy();
    expect(screen.getByText('Trainer, Kassier')).toBeTruthy();

    await fireEvent.press(screen.getByText('Tanzclub B'));

    expect(session.selectClub).toHaveBeenCalledWith('club-b');
  });

  it('explains when the user has no club', async () => {
    await render(<SelectClubScreen />, { wrapper: withSession(testSession({ me: { ...twoClubs, clubs: [] }, club: null })) });

    expect(screen.getByText(/in keinem Verein eine Rolle/)).toBeTruthy();
  });

  it('offers logout', async () => {
    const session = testSession({ me: twoClubs, club: null });
    await render(<SelectClubScreen />, { wrapper: withSession(session) });

    await fireEvent.press(screen.getByText('Abmelden'));

    expect(session.logout).toHaveBeenCalled();
  });
});
