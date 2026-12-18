import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';

import { downloadFile } from '@/api/files';
import OpenItemsScreen from '@/features/payments/OpenItemsScreen';
import ManualPaymentScreen from '@/features/payments/ManualPaymentScreen';

import { mockFetch } from '../support/fetch';
import { testSession, withSession } from '../support/session';

jest.mock('expo-router', () => ({
  router: { push: jest.fn() },
  useLocalSearchParams: () => ({}),
  Stack: { Screen: () => null },
}));
jest.mock('@/api/files', () => ({ appendPickedFile: jest.fn(), downloadFile: jest.fn(async () => undefined), openFile: jest.fn() }));

const item = (id: string, number: number, name: string, open: number, extra = {}) => ({
  invoiceId: id,
  runId: 'run-1',
  runTitle: 'Beiträge 2027',
  number,
  recipientName: name,
  title: 'Mitgliederbeitrag',
  total: open,
  paid: 0,
  openAmount: open,
  dueDate: '2026-11-30',
  daysOverdue: 18,
  reminderLevel: 0,
  lastReminderDate: null,
  state: 'OVERDUE',
  ...extra,
});

const openItems = { items: [item('inv-1', 1001, 'Muster Anna', 200), item('inv-2', 1002, 'Beispiel Ben', 1400)], totalOpen: 1600, count: 2 };

describe('Open items', () => {
  it('shows the total, filters and sends reminders with the collective PDF', async () => {
    const { calls, fetchMock } = mockFetch({
      'GET /api/open-items': { body: openItems },
      'GET /api/invoice-runs': { body: [{ id: 'run-1', title: 'Beiträge 2027', status: 'ISSUED' }] },
      'POST /api/reminders': {
        body: { batchId: 'batch-1', level: 1, emailed: 0, print: 1, skipped: [{ invoiceId: 'inv-2', number: 1002, recipientName: 'Beispiel Ben', reason: 'NEVER_REMIND' }] },
      },
    });
    await render(<OpenItemsScreen />, { wrapper: withSession(testSession({}, ['TREASURER'])) });

    expect(await screen.findByText("2 offene Rechnungen, total CHF 1'600.00")).toBeTruthy();

    await fireEvent(screen.getByTestId('filter-overdue'), 'valueChange', true);
    await fireEvent.press(screen.getByLabelText('Erinnerung'));
    await waitFor(() => {
      const last = new URL(String(fetchMock.mock.calls.filter(([u]) => String(u).includes('/api/open-items')).at(-1)![0]));
      expect(last.searchParams.get('overdue')).toBe('true');
      expect(last.searchParams.get('reminderLevel')).toBe('1');
    });
    await fireEvent.press(screen.getAllByLabelText('Alle')[1]);

    await fireEvent.press(await screen.findByTestId('select-all'));
    await fireEvent.press(screen.getByTestId('send-level-1'));
    await fireEvent.press(await screen.findByTestId('confirm-ok'));

    expect(await screen.findByTestId('reminder-result')).toBeTruthy();
    expect(screen.getByText('Nr. 1002 · Beispiel Ben: Empfänger mit «nie mahnen»')).toBeTruthy();
    const post = calls.find((c) => c.method === 'POST')!;
    expect(JSON.parse(String(post.init.body))).toEqual({ invoiceIds: ['inv-1', 'inv-2'], level: 1 });

    await fireEvent.press(screen.getByTestId('download-pdf'));
    expect(downloadFile).toHaveBeenCalledWith('/api/reminders/batches/batch-1/pdf', 'Erinnerungen-Druck.pdf');
  });

  it('shows the sending quota forecast before sending reminders', async () => {
    mockFetch({
      'GET /api/open-items': { body: openItems },
      'GET /api/invoice-runs': { body: [] },
      'GET /api/mail/forecast': { body: { limited: true, today: 1, lastDay: '2026-12-19' } },
    });
    await render(<OpenItemsScreen />, { wrapper: withSession(testSession({}, ['TREASURER'])) });

    await fireEvent.press(await screen.findByTestId('select-all'));
    await fireEvent.press(screen.getByTestId('send-level-1'));
    expect(await screen.findByText(/Heute gehen noch 1 E-Mails raus, die übrigen 1 voraussichtlich bis 19\.12\.2026/)).toBeTruthy();
  });

  it('sends nothing without a selection', async () => {
    mockFetch({ 'GET /api/open-items': { body: openItems }, 'GET /api/invoice-runs': { body: [] } });
    await render(<OpenItemsScreen />, { wrapper: withSession(testSession({}, ['TREASURER'])) });
    await screen.findByText('Nr. 1001 · Muster Anna');
    await fireEvent.press(screen.getByTestId('select-inv-1'));
    expect(screen.getByText('1 ausgewählt')).toBeTruthy();
    await fireEvent.press(screen.getByTestId('select-inv-1'));
    expect(screen.getByTestId('send-level-1').props.accessibilityState).toMatchObject({ disabled: true });
  });
});

describe('Cash payment', () => {
  it('records cash paid at the training for an invoice', async () => {
    const { calls } = mockFetch({
      'GET /api/club/accounts': { body: [] },
      'GET /api/open-items': { body: openItems },
      'POST /api/payments/manual': (init) => ({ status: 201, body: { id: 'pay-9', amount: JSON.parse(String(init.body)).amount } }),
    });
    await render(<ManualPaymentScreen />, { wrapper: withSession(testSession({}, ['TREASURER'])) });

    await fireEvent.changeText(screen.getByLabelText('Rechnung suchen'), '1001');
    await fireEvent.press(await screen.findByTestId('pick-inv-1'));
    expect(screen.getByLabelText('Betrag').props.value).toBe('200.00');
    await fireEvent.press(screen.getByTestId('manual-submit'));

    expect(await screen.findByText('Zahlung über CHF 200.00 für Nr. 1001 · Muster Anna erfasst.')).toBeTruthy();
    const body = JSON.parse(String(calls.find((c) => c.method === 'POST')!.init.body));
    expect(body).toMatchObject({ invoiceId: 'inv-1', amount: 200, accountId: null, remark: null });
    expect(body.bookingDate).toMatch(/^\d{4}-\d{2}-\d{2}$/);
  });
});
