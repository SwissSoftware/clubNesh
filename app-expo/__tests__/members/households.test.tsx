import { fireEvent, render, screen } from '@testing-library/react-native';

import { HouseholdsScreen } from '@/features/members/HouseholdsScreen';

import { mockFetch } from '../support/fetch';
import { testSession, withSession } from '../support/session';

jest.mock('expo-router', () => ({ router: { push: jest.fn() } }));

const anna = { id: 'm-1', displayName: 'Anna Muster', birthDate: null, email: null, manual: false };
const ben = { id: 'm-2', displayName: 'Ben Beispiel', birthDate: null, email: null, manual: false };
const address = { street: 'Hauptstrasse 5', postalCode: '4500', city: 'Solothurn' };

describe('households', () => {
  it('confirms a suggestion for different surnames', async () => {
    const { calls } = mockFetch({
      'GET /api/households': { body: { households: [], suggestions: [{ id: 's-1', memberA: anna, memberB: ben, ...address }], notices: [] } },
      'POST /api/households/suggestions/s-1/confirm': {
        body: { households: [{ id: 'h-1', ...address, recipientId: 'm-1', recipientChosen: false, members: [anna, ben] }], suggestions: [], notices: [] },
      },
    });
    await render(<HouseholdsScreen />, { wrapper: withSession(testSession()) });

    expect(await screen.findByText('Anna Muster und Ben Beispiel wohnen an derselben Adresse. Ein Haushalt?')).toBeTruthy();
    await fireEvent.press(screen.getByText('Zusammenfassen'));

    expect(await screen.findByText('Rechnungsempfänger (automatisch)')).toBeTruthy();
    expect(calls.some((c) => c.path === '/api/households/suggestions/s-1/confirm')).toBe(true);
  });

  it('shows the treasurer households without actions', async () => {
    mockFetch({
      'GET /api/households': {
        body: { households: [{ id: 'h-1', ...address, recipientId: 'm-1', recipientChosen: true, members: [anna, ben] }], suggestions: [], notices: [] },
      },
    });
    await render(<HouseholdsScreen />, { wrapper: withSession(testSession({}, ['TREASURER'])) });

    expect(await screen.findByText('Rechnungsempfänger')).toBeTruthy();
    expect(screen.queryByText('Lösen')).toBeNull();
    expect(screen.queryByText('Haushalte erkennen')).toBeNull();
  });
});
