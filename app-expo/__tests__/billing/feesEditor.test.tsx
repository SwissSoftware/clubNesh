import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';

import { FeesEditor } from '@/features/billing/FeesEditor';

import { mockFetch } from '../support/fetch';
import { testSession, withSession } from '../support/session';

jest.mock('expo-router', () => ({ router: { push: jest.fn() } }));

const group = (id: string, name: string, type = 'TRAINING') => ({ id, name, type, archived: false, annualFee: null });
const rules = {
  settings: { childMaxAge: 16, adultMinAge: 18, leaderDiscount: 0 },
  groups: [
    group('g-dec', 'Deciji Ansambl'),
    group('g-pri', 'Pripremni Ansambl'),
    group('g-1', '1. Ansambl'),
    group('g-rek', 'Rekreativni Ansambl'),
    group('g-pas', 'Pasivni Clanovi'),
    group('g-vor', 'Vorstand', 'ORGANIZATION'),
  ],
  functions: [{ id: 'f-lead', name: 'Umetnicki Rukovodilac', leader: true, fee: null }],
  packages: [],
};

const body = (init: RequestInit) => JSON.parse(String(init.body));

describe('FeesEditor', () => {
  it('saves the pilot club values with the right bodies', async () => {
    let packageNo = 0;
    const { calls } = mockFetch({
      'GET /api/fees': { body: rules },
      'PUT /api/fees/settings': (init) => ({ body: body(init) }),
      'POST /api/fees/packages': (init) => ({ status: 201, body: { id: `p-${++packageNo}`, ...body(init) } }),
      ...Object.fromEntries(rules.groups.map((g) => [`PUT /api/fees/groups/${g.id}`, (init: RequestInit) => ({ body: { ...g, annualFee: body(init).annualFee } })])),
      'PUT /api/fees/functions/f-lead': (init) => ({ body: { ...rules.functions[0], fee: body(init).fee } }),
    });
    await render(<FeesEditor />, { wrapper: withSession(testSession({}, ['TREASURER'])) });

    // Group fees 200/280/360/200, passive 100, board without fee.
    const fees: Record<string, string> = { 'Deciji Ansambl': '200', 'Pripremni Ansambl': '280', '1. Ansambl': '360', 'Rekreativni Ansambl': '200', 'Pasivni Clanovi': '100' };
    for (const [name, value] of Object.entries(fees)) await fireEvent.changeText(await screen.findByLabelText(name), value);
    await fireEvent.press(screen.getByTestId('fees-groups-save'));
    await waitFor(() => expect(calls.filter((c) => c.path.startsWith('/api/fees/groups/'))).toHaveLength(5));
    const groupBodies = Object.fromEntries(calls.filter((c) => c.path.startsWith('/api/fees/groups/')).map((c) => [c.path, body(c.init)]));
    expect(groupBodies).toEqual({
      '/api/fees/groups/g-dec': { annualFee: 200 },
      '/api/fees/groups/g-pri': { annualFee: 280 },
      '/api/fees/groups/g-1': { annualFee: 360 },
      '/api/fees/groups/g-rek': { annualFee: 200 },
      '/api/fees/groups/g-pas': { annualFee: 100 },
    });

    // Leader function fee 100.
    await fireEvent.changeText(screen.getByLabelText('Umetnicki Rukovodilac'), '100');
    await fireEvent.press(screen.getByTestId('fees-functions-save'));
    await waitFor(() => expect(calls.find((c) => c.path === '/api/fees/functions/f-lead')).toBeTruthy());
    expect(body(calls.find((c) => c.path === '/api/fees/functions/f-lead')!.init)).toEqual({ fee: 100 });

    // Limits: children up to 16, adults from 18, leader discount 100.
    await fireEvent.changeText(screen.getByLabelText('Leiterrabatt im Paket (CHF)'), '100');
    await fireEvent.press(screen.getByTestId('fees-settings-save'));
    await waitFor(() => expect(calls.find((c) => c.path === '/api/fees/settings')).toBeTruthy());
    expect(body(calls.find((c) => c.path === '/api/fees/settings')!.init)).toEqual({ childMaxAge: 16, adultMinAge: 18, leaderDiscount: 100 });

    // Packages 400 (1 adult) and 600 (2 adults).
    for (const [name, amount, adults] of [['Familienpaket 1', '400', '1'], ['Familienpaket 2', "600.00", '2']]) {
      await fireEvent.press(screen.getByTestId('fees-package-add'));
      await fireEvent.changeText(screen.getByLabelText('Name des Pakets'), name);
      await fireEvent.changeText(screen.getByLabelText('Betrag (CHF)'), amount);
      await fireEvent.changeText(screen.getByLabelText('Abgedeckte Erwachsene'), adults);
      await fireEvent.press(screen.getByTestId('fees-package-save'));
      expect(await screen.findByText(name)).toBeTruthy();
    }
    expect(calls.filter((c) => c.method === 'POST' && c.path === '/api/fees/packages').map((c) => body(c.init))).toEqual([
      { name: 'Familienpaket 1', amount: 400, adults: 1 },
      { name: 'Familienpaket 2', amount: 600, adults: 2 },
    ]);
    expect(screen.getByText("CHF 600.00 · 2 Erwachsene")).toBeTruthy();
  });

  it('checks the amount before calling the server', async () => {
    const { calls } = mockFetch({ 'GET /api/fees': { body: rules } });
    await render(<FeesEditor />, { wrapper: withSession(testSession({}, ['ADMIN'])) });

    await fireEvent.changeText(await screen.findByLabelText('1. Ansambl'), 'abc');
    await fireEvent.press(screen.getByTestId('fees-groups-save'));

    expect(await screen.findByText(/Betrag als Zahl eingeben/)).toBeTruthy();
    expect(calls.some((c) => c.method === 'PUT')).toBe(false);
  });
});
