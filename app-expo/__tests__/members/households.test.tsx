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

  it('warns about a recipient without e-mail and switches to the suggested adult', async () => {
    const father = { id: 'm-f', displayName: 'Goran Haus', birthDate: '1980-02-01', email: null, manual: false };
    const mother = { id: 'm-m', displayName: 'Vesna Haus', birthDate: '1984-05-01', email: 'vesna@example.ch', manual: false };
    const before = { id: 'h-1', ...address, recipientId: 'm-f', recipientChosen: true, members: [father, mother], recipientHasEmail: false, suggestedRecipientId: 'm-m' };
    const after = { ...before, recipientId: 'm-m', recipientHasEmail: true, suggestedRecipientId: null };
    const { calls } = mockFetch({
      'GET /api/households': { body: { households: [before], suggestions: [], notices: [] } },
      'PUT /api/households/h-1/recipient': { body: { households: [after], suggestions: [], notices: [] } },
    });
    await render(<HouseholdsScreen />, { wrapper: withSession(testSession()) });

    expect(await screen.findByText('Empfänger ohne E-Mail – Vesna Haus vorschlagen')).toBeTruthy();
    await fireEvent.press(screen.getByText('Vesna Haus als Empfänger'));

    const put = calls.find((c) => c.method === 'PUT' && c.path === '/api/households/h-1/recipient');
    expect(JSON.parse(String(put!.init.body))).toEqual({ memberId: 'm-m' });
    expect(await screen.findByText('Rechnungsempfänger')).toBeTruthy();
    expect(screen.queryByTestId('household-email-h-1')).toBeNull();
  });

  it('marks a household without any e-mail, without suggestion', async () => {
    const household = { id: 'h-1', ...address, recipientId: 'm-1', recipientChosen: false, members: [anna, ben], recipientHasEmail: false, suggestedRecipientId: null };
    mockFetch({ 'GET /api/households': { body: { households: [household], suggestions: [], notices: [] } } });
    await render(<HouseholdsScreen />, { wrapper: withSession(testSession()) });

    expect(await screen.findByText('Keine E-Mail im Haushalt – Rechnung geht per Post')).toBeTruthy();
    expect(screen.queryByText(/als Empfänger$/)).toBeNull();
  });

  it('does not mark a household whose recipient has an e-mail', async () => {
    const household = { id: 'h-1', ...address, recipientId: 'm-1', recipientChosen: false, members: [{ ...anna, email: 'anna@example.ch' }, ben], recipientHasEmail: true, suggestedRecipientId: null };
    mockFetch({ 'GET /api/households': { body: { households: [household], suggestions: [], notices: [] } } });
    await render(<HouseholdsScreen />, { wrapper: withSession(testSession()) });

    expect(await screen.findByText('Rechnungsempfänger (automatisch)')).toBeTruthy();
    expect(screen.queryByTestId('household-email-h-1')).toBeNull();
  });
});
