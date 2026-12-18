import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';
import { router } from 'expo-router';

import PaymentDetailScreen from '@/features/payments/PaymentDetailScreen';
import PaymentListScreen from '@/features/payments/PaymentListScreen';

import { mockFetch } from '../support/fetch';
import { testSession, withSession } from '../support/session';

let mockParams: Record<string, string> = {};
jest.mock('expo-router', () => ({
  router: { push: jest.fn() },
  useLocalSearchParams: () => mockParams,
  Stack: { Screen: () => null },
}));
jest.mock('@/api/files', () => ({ appendPickedFile: jest.fn(), downloadFile: jest.fn(), openFile: jest.fn() }));

const twint = {
  id: 'pay-1',
  importId: 'imp-1',
  accountId: null,
  accountLabel: null,
  source: 'RAISENOW',
  method: 'twint',
  kind: 'PAYMENT',
  bookingDate: '2026-12-03',
  amount: 80,
  fee: 1.2,
  reference: null,
  payerName: 'MUSTER, ERIKA',
  payerAddress: null,
  phone: '+41790000001',
  email: null,
  message: 'Beitrag Jugend',
  externalId: 'tx-1',
  allocated: 0,
  remainder: 80,
  reviewReason: 'NO_REFERENCE',
  settledReason: null,
  settledAt: null,
  allocations: [],
};

const suggestion = {
  invoiceId: 'inv-7',
  number: 1007,
  recipientName: 'Muster Lena',
  title: 'Mitgliederbeitrag 2027',
  openAmount: 80,
  score: 4,
  reasons: ['PHONE', 'AMOUNT'],
};

const allocated = {
  ...twint,
  allocated: 80,
  remainder: 0,
  reviewReason: null,
  allocations: [
    { id: 'al-1', invoiceId: 'inv-7', invoiceNumber: 1007, recipientName: 'Muster Lena', title: 'Mitgliederbeitrag 2027', amount: 80, automatic: false },
  ],
};

describe('Review list', () => {
  it('loads only payments to review and opens a payment', async () => {
    mockParams = { review: '1' };
    const { fetchMock } = mockFetch({ 'GET /api/payments': { body: [twint] } });
    await render(<PaymentListScreen />, { wrapper: withSession(testSession({}, ['TREASURER'])) });

    expect(await screen.findByText('MUSTER, ERIKA')).toBeTruthy();
    expect(screen.getByText('Ohne Referenz')).toBeTruthy();
    expect(new URL(String(fetchMock.mock.calls[0][0])).searchParams.get('review')).toBe('true');

    await fireEvent.press(screen.getByTestId('payment-pay-1'));
    expect(router.push).toHaveBeenCalledWith('/finance/payments/pay-1');
  });
});

describe('Payment detail', () => {
  beforeEach(() => {
    mockParams = { id: 'pay-1' };
  });

  it('shows the payment and allocates it to the top suggestion with one click', async () => {
    const { calls } = mockFetch({
      'GET /api/payments/pay-1': { body: twint },
      'GET /api/payments/pay-1/suggestions': { body: [suggestion] },
      'GET /api/open-items': { body: { items: [], totalOpen: 0, count: 0 } },
      'POST /api/payments/pay-1/allocations': { body: allocated },
    });
    await render(<PaymentDetailScreen />, { wrapper: withSession(testSession({}, ['TREASURER'])) });

    expect(await screen.findByText('+41790000001')).toBeTruthy();
    expect(screen.getByText('Beitrag Jugend')).toBeTruthy();
    expect(screen.getByText('CHF 1.20')).toBeTruthy();
    expect(await screen.findByText('Treffer 4.0')).toBeTruthy();
    expect(screen.getAllByText('Telefon')).toHaveLength(2); // field label and suggestion reason

    await fireEvent.press(screen.getByTestId('allocate-inv-7'));

    expect(await screen.findByTestId('unallocate-inv-7')).toBeTruthy();
    const post = calls.find((c) => c.method === 'POST');
    expect(JSON.parse(String(post!.init.body))).toEqual({ allocations: [{ invoiceId: 'inv-7', amount: null }] });
    expect(screen.queryByTestId('allocate-inv-7')).toBeNull();
  });

  it('splits a payment across two invoices with amounts', async () => {
    const { calls } = mockFetch({
      'GET /api/payments/pay-1': { body: twint },
      'GET /api/payments/pay-1/suggestions': { body: [suggestion] },
      'GET /api/open-items': {
        body: {
          items: [
            { invoiceId: 'inv-9', runId: null, runTitle: null, number: 1009, recipientName: 'Muster Tim', title: 'Lager', total: 200, paid: 0, openAmount: 200, dueDate: '2027-01-31', daysOverdue: 0, reminderLevel: 0, lastReminderDate: null, state: 'OPEN' },
          ],
          totalOpen: 200,
          count: 1,
        },
      },
      'POST /api/payments/pay-1/allocations': { body: allocated },
    });
    await render(<PaymentDetailScreen />, { wrapper: withSession(testSession({}, ['TREASURER'])) });

    await fireEvent.press(await screen.findByLabelText('Auf mehrere aufteilen'));
    await fireEvent.changeText(screen.getByLabelText('Betrag für Nr. 1007 · Muster Lena'), '50.00');
    await fireEvent.changeText(screen.getByLabelText('Rechnung suchen'), 'tim');
    await fireEvent.press(await screen.findByTestId('pick-inv-9'));
    expect(screen.getByLabelText('Betrag für Nr. 1009 · Muster Tim').props.value).toBe('30.00');

    await fireEvent.press(screen.getByTestId('save-allocations'));

    await waitFor(() => expect(calls.some((c) => c.method === 'POST')).toBe(true));
    const post = calls.find((c) => c.method === 'POST')!;
    expect(JSON.parse(String(post.init.body))).toEqual({
      allocations: [
        { invoiceId: 'inv-7', amount: 50 },
        { invoiceId: 'inv-9', amount: 30 },
      ],
    });
  });

  it('removes an allocation after confirmation and settles with a reason', async () => {
    const { calls } = mockFetch({
      'GET /api/payments/pay-1': { body: allocated },
      'GET /api/payments/pay-1/suggestions': { body: [] },
      'GET /api/open-items': { body: { items: [], totalOpen: 0, count: 0 } },
      'DELETE /api/payments/pay-1/allocations/inv-7': { body: twint },
      'POST /api/payments/pay-1/settle': (init) => ({
        body: { ...twint, reviewReason: null, settledReason: JSON.parse(String(init.body)).reason, settledAt: '2026-12-05T09:00:00Z' },
      }),
    });
    await render(<PaymentDetailScreen />, { wrapper: withSession(testSession({}, ['TREASURER'])) });

    await fireEvent.press(await screen.findByTestId('unallocate-inv-7'));
    await fireEvent.press(await screen.findByTestId('confirm-ok'));
    expect(await screen.findByText('Noch keiner Rechnung zugeordnet.')).toBeTruthy();

    await fireEvent.changeText(screen.getByLabelText('Begründung'), 'Spende');
    await fireEvent.press(screen.getByTestId('settle'));

    expect(await screen.findByTestId('unsettle')).toBeTruthy();
    expect(screen.getByText('Spende')).toBeTruthy();
    expect(calls.map((c) => `${c.method} ${c.path}`)).toEqual(
      expect.arrayContaining(['DELETE /api/payments/pay-1/allocations/inv-7', 'POST /api/payments/pay-1/settle']),
    );
  });
});
