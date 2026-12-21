import { fireEvent, render, screen } from '@testing-library/react-native';
import { router } from 'expo-router';

import { RunWizard } from '@/features/billing/RunsScreens';

import { mockFetch } from '../support/fetch';
import { testSession, withSession } from '../support/session';

jest.mock('expo-router', () => ({ router: { push: jest.fn(), replace: jest.fn(), back: jest.fn() } }));

const rules = (annualFee: number | null) => ({
  settings: { childMaxAge: 16, adultMinAge: 18, leaderDiscount: 0 },
  groups: [{ id: 'g-1', name: '1. Ansambl', type: 'TRAINING', archived: false, annualFee }],
  functions: [],
  packages: [],
});
const emptyTotals = {
  packages: [], individual: 0, individualChildren: 0, functionFees: 0, groupFeeAmount: 0, functionFeeAmount: 0,
  packageAmount: 0, discountAmount: 0, total: 0, recipients: 0,
};
const emptyPreview = { referenceDate: '2027-01-01', groupIds: ['g-1'], recipients: [], totals: emptyTotals, reviews: [], missingEmail: [] };

describe('RunWizard', () => {
  it('points to the fee rules when none of the chosen groups has a fee', async () => {
    mockFetch({ 'GET /api/fees': { body: rules(null) }, 'POST /api/fees/preview': { body: emptyPreview } });
    await render(<RunWizard />, { wrapper: withSession(testSession({}, ['TREASURER'])) });

    await fireEvent.press(await screen.findByLabelText('1. Ansambl (ohne Beitrag)'));
    await fireEvent.press(screen.getByTestId('wizard-preview'));

    expect(await screen.findByTestId('wizard-no-fees')).toHaveTextContent(/Keine der gewählten Gruppen hat einen Jahresbeitrag/);
    expect(screen.getByTestId('wizard-create')).toBeDisabled();
    await fireEvent.press(screen.getByText('Beiträge erfassen'));
    expect(router.push).toHaveBeenCalledWith('/finance/fees');
  });

  it('shows no fee hint when a chosen group has a fee', async () => {
    mockFetch({ 'GET /api/fees': { body: rules(360) }, 'POST /api/fees/preview': { body: emptyPreview } });
    await render(<RunWizard />, { wrapper: withSession(testSession({}, ['TREASURER'])) });

    await fireEvent.press(await screen.findByLabelText('1. Ansambl (CHF 360.00)'));
    await fireEvent.press(screen.getByTestId('wizard-preview'));

    expect(await screen.findByTestId('fee-preview')).toBeTruthy();
    expect(screen.queryByTestId('wizard-no-fees')).toBeNull();
  });
});
