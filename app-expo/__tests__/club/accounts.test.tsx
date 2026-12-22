import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';
import { router } from 'expo-router';

import AccountFormScreen from '@/features/club/AccountFormScreen';
import AccountsScreen from '@/features/club/AccountsScreen';

import { mockFetch } from '../support/fetch';
import { focusAgain, resetFocus } from '../support/focus';
import { testSession, withSession } from '../support/session';

jest.mock('expo-router', () => ({
  useFocusEffect: (callback: () => void) => require('../support/focus').mockUseFocusEffect(callback),
  router: { push: jest.fn(), back: jest.fn(), replace: jest.fn() },
  useLocalSearchParams: () => ({}),
  Stack: { Screen: () => null },
}));

/** Change add-club-core-attendance-billing, task 2.10: payment accounts in the club tab (spec club-tenancy, "Zahlungskonten"). */

const clubAccount = {
  id: 'acc-1',
  label: 'Vereinskonto',
  iban: 'CH4431999123000889012',
  qrIban: true,
  holderName: 'Turnverein A',
  holderStreet: 'Dorfstrasse 1',
  holderPostalCode: '4500',
  holderCity: 'Solothurn',
  holderCountry: 'CH',
  referencePrefix: '210000',
  isDefault: true,
};
const twint = { ...clubAccount, id: 'acc-2', label: 'TWINT', iban: 'CH9300762011623852957', qrIban: false, referencePrefix: null, isDefault: false };

const body = (init: RequestInit) => JSON.parse(String(init.body));

beforeEach(() => {
  jest.clearAllMocks();
  resetFocus();
});

describe('Payment accounts', () => {
  it('creates the first account as default account (scenario "Erstes Konto in der App erfassen")', async () => {
    const { calls } = mockFetch({
      'GET /api/club/accounts': { body: [] },
      'POST /api/club/accounts': { status: 201, body: clubAccount },
    });
    await render(<AccountFormScreen />, { wrapper: withSession(testSession({}, ['ADMIN'])) });

    await fireEvent.changeText(await screen.findByLabelText('Bezeichnung'), 'Vereinskonto');
    await fireEvent.changeText(screen.getByLabelText('IBAN oder QR-IBAN'), 'CH44 3199 9123 0008 8901 2');
    await fireEvent.changeText(screen.getByLabelText('Kontoinhaber'), 'Turnverein A');
    await fireEvent.changeText(screen.getByLabelText('PLZ'), '4500');
    await fireEvent.changeText(screen.getByLabelText('Ort'), 'Solothurn');
    await fireEvent.changeText(screen.getByLabelText('Referenz-Präfix der Bank'), '210000');
    await fireEvent.press(screen.getByTestId('account-save'));

    await waitFor(() => expect(router.back).toHaveBeenCalled());
    const post = calls.find((c) => c.method === 'POST')!;
    expect(body(post.init)).toMatchObject({
      label: 'Vereinskonto',
      iban: 'CH44 3199 9123 0008 8901 2',
      holderName: 'Turnverein A',
      holderPostalCode: '4500',
      holderCity: 'Solothurn',
      holderCountry: 'CH',
      referencePrefix: '210000',
      isDefault: true,
    });
  });

  it('shows the field errors of the server and stays on the form', async () => {
    mockFetch({
      'GET /api/club/accounts': { body: [] },
      'POST /api/club/accounts': {
        status: 400,
        body: { detail: 'Die Eingaben sind ungültig.', errors: { iban: 'Die IBAN ist ungültig. Erlaubt sind IBANs aus der Schweiz und Liechtenstein.' } },
      },
    });
    await render(<AccountFormScreen />, { wrapper: withSession(testSession({}, ['ADMIN'])) });

    await fireEvent.changeText(await screen.findByLabelText('IBAN oder QR-IBAN'), 'CH00 1234');
    await fireEvent.press(screen.getByTestId('account-save'));

    expect(await screen.findByText('Die IBAN ist ungültig. Erlaubt sind IBANs aus der Schweiz und Liechtenstein.')).toBeTruthy();
    expect(router.back).not.toHaveBeenCalled();
  });

  it('lists the accounts with default and QR-IBAN for the admin, who can add and edit', async () => {
    mockFetch({ 'GET /api/club/accounts': { body: [clubAccount, twint] } });
    await render(<AccountsScreen />, { wrapper: withSession(testSession({}, ['ADMIN'])) });

    expect(await screen.findByText('CH44 3199 9123 0008 8901 2 · Turnverein A')).toBeTruthy();
    expect(screen.getByText('Standardkonto')).toBeTruthy();
    expect(screen.getByText('QR-IBAN')).toBeTruthy();
    await fireEvent.press(screen.getByTestId('account-acc-2'));
    expect(router.push).toHaveBeenCalledWith({ pathname: '/club/accounts/[id]', params: { id: 'acc-2' } });
    expect(screen.getByTestId('account-new')).toBeTruthy();
  });

  it('shows a new account when coming back from the form', async () => {
    let stored: (typeof clubAccount)[] = [];
    mockFetch({ 'GET /api/club/accounts': () => ({ body: stored }) });
    await render(<AccountsScreen />, { wrapper: withSession(testSession({}, ['ADMIN'])) });
    expect(await screen.findByText('Noch kein Zahlungskonto. Erfasse zuerst das Vereinskonto mit QR-IBAN.')).toBeTruthy();

    stored = [clubAccount];
    await focusAgain();

    expect(await screen.findByText('Vereinskonto')).toBeTruthy();
  });

  it('shows the treasurer the accounts without changing them (scenario "Kassier sieht die Konten")', async () => {
    mockFetch({ 'GET /api/club/accounts': { body: [clubAccount, twint] } });
    await render(<AccountsScreen />, { wrapper: withSession(testSession({}, ['TREASURER'])) });

    expect(await screen.findByText('Vereinskonto')).toBeTruthy();
    expect(screen.getByText('TWINT')).toBeTruthy();
    expect(screen.queryByTestId('account-new')).toBeNull();
    await fireEvent.press(screen.getByText('TWINT'));
    expect(router.push).not.toHaveBeenCalled();
  });

  it('does not let the treasurer open the form', async () => {
    mockFetch({ 'GET /api/club/accounts': { body: [clubAccount] } });
    await render(<AccountFormScreen accountId="acc-1" />, { wrapper: withSession(testSession({}, ['TREASURER'])) });
    expect(screen.getByText('Dafür fehlt die Berechtigung.')).toBeTruthy();
  });

  it('makes another account the default account', async () => {
    const { calls } = mockFetch({
      'GET /api/club/accounts': { body: [clubAccount, twint] },
      'PUT /api/club/accounts/acc-2': { body: { ...twint, isDefault: true } },
    });
    await render(<AccountFormScreen accountId="acc-2" />, { wrapper: withSession(testSession({}, ['ADMIN'])) });

    expect(await screen.findByDisplayValue('TWINT')).toBeTruthy();
    await fireEvent(screen.getByTestId('account-default'), 'valueChange', true);
    await fireEvent.press(screen.getByTestId('account-save'));

    await waitFor(() => expect(router.back).toHaveBeenCalled());
    expect(body(calls.find((c) => c.method === 'PUT')!.init)).toMatchObject({ label: 'TWINT', isDefault: true });
  });

  it('keeps the default account default', async () => {
    mockFetch({ 'GET /api/club/accounts': { body: [clubAccount, twint] } });
    await render(<AccountFormScreen accountId="acc-1" />, { wrapper: withSession(testSession({}, ['ADMIN'])) });

    expect(await screen.findByText('Das Standardkonto bleibt es, bis ein anderes Konto Standardkonto wird.')).toBeTruthy();
  });

  it('deletes an account after confirmation and shows why the default account cannot be deleted', async () => {
    const { calls } = mockFetch({
      'GET /api/club/accounts': { body: [clubAccount, twint] },
      'DELETE /api/club/accounts/acc-2': {},
      'DELETE /api/club/accounts/acc-1': {
        status: 409,
        body: { detail: 'Das Standardkonto kann erst gelöscht werden, wenn ein anderes Konto Standardkonto ist.' },
      },
    });
    const { unmount } = await render(<AccountFormScreen accountId="acc-2" />, { wrapper: withSession(testSession({}, ['ADMIN'])) });

    await fireEvent.press(await screen.findByTestId('account-delete'));
    expect(screen.getByText('Konto «TWINT» löschen?')).toBeTruthy();
    await fireEvent.press(screen.getByTestId('confirm-ok'));
    await waitFor(() => expect(router.back).toHaveBeenCalled());
    expect(calls.some((c) => c.method === 'DELETE' && c.path === '/api/club/accounts/acc-2')).toBe(true);
    await unmount();

    await render(<AccountFormScreen accountId="acc-1" />, { wrapper: withSession(testSession({}, ['ADMIN'])) });
    await fireEvent.press(await screen.findByTestId('account-delete'));
    await fireEvent.press(screen.getByTestId('confirm-ok'));
    expect(await screen.findByText('Das Standardkonto kann erst gelöscht werden, wenn ein anderes Konto Standardkonto ist.')).toBeTruthy();
  });
});
