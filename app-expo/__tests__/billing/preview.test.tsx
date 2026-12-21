import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';

import { PreviewScreen } from '@/features/billing/PreviewScreen';

import { mockFetch } from '../support/fetch';
import { testSession, withSession } from '../support/session';

jest.mock('expo-router', () => ({ router: { push: jest.fn() } }));

const rules = {
  settings: { childMaxAge: 16, adultMinAge: 18, leaderDiscount: 100 },
  groups: [
    { id: 'g-dec', name: 'Deciji Ansambl', type: 'TRAINING', archived: false, annualFee: 200 },
    { id: 'g-rek', name: 'Rekreativni Ansambl', type: 'TRAINING', archived: false, annualFee: 200 },
    { id: 'g-pas', name: 'Pasivni Clanovi', type: 'TRAINING', archived: false, annualFee: 100 },
  ],
  functions: [],
  packages: [],
};

const ref = (id: string, name: string) => ({ id, name });
const preview = {
  referenceDate: '2027-01-01',
  groupIds: ['g-dec', 'g-rek'],
  recipients: [
    {
      rule: 'PACKAGE',
      householdId: 'h-1',
      recipient: ref('m-mia', 'Mia Muster'),
      members: [ref('m-mia', 'Mia Muster'), ref('m-leo', 'Leo Muster')],
      lines: [
        { kind: 'PACKAGE', description: 'Familienpaket 1 (Mia, Leo)', amount: 400 },
        { kind: 'LEADER_DISCOUNT', description: 'Rabatt Leiter', amount: -100 },
      ],
      total: 300,
      child: false,
    },
    {
      rule: 'INDIVIDUAL',
      householdId: null,
      recipient: ref('m-tim', 'Tim Beispiel'),
      members: [ref('m-tim', 'Tim Beispiel')],
      lines: [{ kind: 'GROUP_FEE', description: 'Rekreativni Ansambl', amount: 200 }],
      total: 200,
      child: false,
    },
  ],
  totals: {
    packages: [{ name: 'Familienpaket 1', count: 1, amount: 400 }],
    individual: 1,
    individualChildren: 0,
    functionFees: 0,
    groupFeeAmount: 200,
    functionFeeAmount: 0,
    packageAmount: 400,
    discountAmount: -100,
    total: 500,
    recipients: 2,
  },
  reviews: [{ reason: 'BIRTH_DATE_MISSING', householdId: 'h-2', members: [ref('m-ana', 'Ana Test'), ref('m-ivo', 'Ivo Test')] }],
};

describe('PreviewScreen', () => {
  it('calculates for the chosen groups and shows recipients, totals and the cases to check', async () => {
    const { calls } = mockFetch({ 'GET /api/fees': { body: rules }, 'POST /api/fees/preview': { body: preview } });
    await render(<PreviewScreen />, { wrapper: withSession(testSession({}, ['TREASURER'])) });

    await fireEvent.changeText(await screen.findByLabelText('Stichtag'), '1.1.2027');
    await fireEvent.press(screen.getByLabelText('Deciji Ansambl (CHF 200.00)'));
    await fireEvent.press(screen.getByLabelText('Rekreativni Ansambl (CHF 200.00)'));
    await fireEvent.press(screen.getByTestId('preview-calculate'));

    expect(await screen.findByTestId('fee-preview')).toBeTruthy();
    const call = calls.find((c) => c.path === '/api/fees/preview');
    expect(JSON.parse(String(call!.init.body))).toEqual({ referenceDate: '2027-01-01', groupIds: ['g-dec', 'g-rek'] });

    // Recipients with rule, lines and totals.
    expect(screen.getAllByTestId('preview-recipient')).toHaveLength(2);
    expect(screen.getByText('Familienpaket 1 (Mia, Leo)')).toBeTruthy();
    expect(screen.getByText('Rabatt Leiter')).toBeTruthy();
    expect(screen.getAllByText('CHF -100.00')).toHaveLength(2); // line and discount total
    expect(screen.getByText('Familienpaket 1: 1')).toBeTruthy();
    expect(screen.getByTestId('preview-total')).toHaveTextContent('CHF 500.00');

    // "zu prüfen" with reason and members.
    const reviews = screen.getByTestId('preview-reviews');
    expect(reviews).toHaveTextContent(/Zu prüfen: 1/);
    expect(reviews).toHaveTextContent(/Geburtsdatum fehlt/);
    expect(reviews).toHaveTextContent(/Ana Test, Ivo Test/);
  });

  it('lists recipients without e-mail separately from the cases to check', async () => {
    const missingEmail = [{ rule: 'INDIVIDUAL', householdId: null, recipient: ref('m-tim', 'Tim Beispiel'), members: [ref('m-tim', 'Tim Beispiel')] }];
    mockFetch({ 'GET /api/fees': { body: rules }, 'POST /api/fees/preview': { body: { ...preview, missingEmail } } });
    await render(<PreviewScreen />, { wrapper: withSession(testSession({}, ['TREASURER'])) });

    await fireEvent.changeText(await screen.findByLabelText('Stichtag'), '1.1.2027');
    await fireEvent.press(screen.getByLabelText('Rekreativni Ansambl (CHF 200.00)'));
    await fireEvent.press(screen.getByTestId('preview-calculate'));

    const list = await screen.findByTestId('preview-missing-email');
    expect(list).toHaveTextContent(/Ohne E-Mail: 1/);
    expect(list).toHaveTextContent(/Tim Beispiel/);
    expect(list).toHaveTextContent(/geht per Post/);
    // Separate from "zu prüfen", and the total is unchanged.
    expect(screen.getByTestId('preview-reviews')).not.toHaveTextContent(/Tim Beispiel/);
    expect(screen.getByTestId('preview-total')).toHaveTextContent('CHF 500.00');
  });

  it('shows no list when every recipient has an e-mail', async () => {
    mockFetch({ 'GET /api/fees': { body: rules }, 'POST /api/fees/preview': { body: { ...preview, missingEmail: [] } } });
    await render(<PreviewScreen />, { wrapper: withSession(testSession({}, ['TREASURER'])) });
    await fireEvent.changeText(await screen.findByLabelText('Stichtag'), '1.1.2027');
    await fireEvent.press(screen.getByLabelText('Rekreativni Ansambl (CHF 200.00)'));
    await fireEvent.press(screen.getByTestId('preview-calculate'));
    expect(await screen.findByTestId('fee-preview')).toBeTruthy();
    expect(screen.queryByTestId('preview-missing-email')).toBeNull();
  });

  it('needs at least one group', async () => {
    mockFetch({ 'GET /api/fees': { body: rules } });
    await render(<PreviewScreen />, { wrapper: withSession(testSession({}, ['TREASURER'])) });
    await waitFor(() => expect(screen.getByTestId('preview-calculate')).toBeDisabled());
  });
});
