import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';

import { InvoiceDetail } from '@/features/billing/InvoiceDetail';
import InvoiceImportLogsScreen from '@/features/billing/InvoiceImportLogsScreen';
import { InvoiceList } from '@/features/billing/InvoiceList';

import { mockFetch } from '../support/fetch';
import { testSession, withSession } from '../support/session';

jest.mock('expo-router', () => ({
  router: { push: jest.fn(), back: jest.fn() },
  useLocalSearchParams: () => ({}),
  Stack: { Screen: () => null },
}));
jest.mock('@/api/files', () => ({ downloadFile: jest.fn(), openFile: jest.fn(), appendPickedFile: jest.fn() }));

/** Change import-clubdesk-invoices, task 6.2: badges, no sending of imported invoices, import protocol with undo. */

const row = (overrides: Record<string, unknown>) => ({
  id: 'inv-1',
  runId: null,
  runTitle: null,
  number: 1200,
  recipientName: 'Muster Ana',
  title: 'Trainerjacke',
  total: 85,
  paid: 0,
  openAmount: 85,
  dueDate: '2026-06-30',
  status: 'ISSUED',
  state: 'OVERDUE',
  deliveryStatus: 'NONE',
  reminderLevel: 0,
  source: 'CLUBDESK',
  noMember: false,
  ...overrides,
});

const invoice = (overrides: Record<string, unknown>) => ({
  id: 'inv-1',
  runId: null,
  status: 'ISSUED',
  state: 'OVERDUE',
  number: 1200,
  reference: '210000000000000000000012003',
  title: 'Trainerjacke',
  invoiceDate: '2026-06-01',
  dueDate: '2026-06-30',
  recipient: {
    kind: 'MEMBER',
    memberId: null,
    householdId: null,
    salutation: 'Frau',
    name: 'Alt Vera',
    attention: null,
    street: 'Dorfstrasse 1',
    addressExtra: null,
    postalCode: '4500',
    city: 'Solothurn',
    country: 'Schweiz',
    email: 'vera@example.ch',
    shipping: 'EMAIL',
  },
  lines: [{ position: 1, description: 'Trainerjacke', quantity: 1, unitPrice: 85, amount: 85, kind: 'IMPORTED' }],
  memberIds: [],
  total: 85,
  paid: 0,
  openAmount: 85,
  lastPaymentDate: null,
  deliveryStatus: 'NONE',
  deliveryError: null,
  issuedAt: '2026-05-31T22:00:00Z',
  cancelledAt: null,
  cancelReason: null,
  reminderLevel: 0,
  source: 'CLUBDESK',
  externalId: '1099999',
  noMember: true,
  ...overrides,
});

describe('Imported invoices', () => {
  it('marks imported invoices in the list as "aus Clubdesk" and "ohne Mitglied"', async () => {
    mockFetch({
      'GET /api/invoice-runs': { body: [] },
      'GET /api/invoices': {
        body: [
          row({}),
          row({ id: 'inv-2', number: 1208, recipientName: 'Alt Vera', noMember: true }),
          row({ id: 'inv-3', number: 1300, recipientName: 'Eigen Eva', source: 'CLUBNESH', deliveryStatus: 'EMAIL_SENT' }),
        ],
      },
    });
    await render(<InvoiceList />, { wrapper: withSession(testSession({}, ['TREASURER'])) });

    expect(await screen.findByText('1208 · Alt Vera')).toBeTruthy();
    expect(screen.getAllByText('aus Clubdesk')).toHaveLength(2);
    expect(screen.getAllByText('ohne Mitglied')).toHaveLength(1);
  });

  it('hides the send actions of an imported invoice but keeps PDF and cancel', async () => {
    mockFetch({ 'GET /api/invoices/inv-1': { body: invoice({}) } });
    await render(<InvoiceDetail invoiceId="inv-1" />, { wrapper: withSession(testSession({}, ['TREASURER'])) });

    expect(await screen.findByTestId('invoice-imported-hint')).toBeTruthy();
    expect(screen.getByText('aus Clubdesk')).toBeTruthy();
    expect(screen.getByText('ohne Mitglied')).toBeTruthy();
    expect(screen.getByText('1099999')).toBeTruthy();
    expect(screen.queryByText('Erneut per E-Mail senden')).toBeNull();
    expect(screen.queryByText('Zum Drucken markieren')).toBeNull();
    expect(screen.getByText('PDF')).toBeTruthy();
    expect(screen.getByText('Stornieren')).toBeTruthy();
  });

  it('keeps the send actions of an own invoice', async () => {
    mockFetch({
      'GET /api/invoices/inv-1': { body: invoice({ source: 'CLUBNESH', externalId: null, noMember: false, deliveryStatus: 'EMAIL_SENT' }) },
    });
    await render(<InvoiceDetail invoiceId="inv-1" />, { wrapper: withSession(testSession({}, ['TREASURER'])) });

    expect(await screen.findByText('Erneut per E-Mail senden')).toBeTruthy();
    expect(screen.queryByTestId('invoice-imported-hint')).toBeNull();
    expect(screen.queryByText('aus Clubdesk')).toBeNull();
  });
});

describe('Invoice import protocol', () => {
  const log = {
    id: 'imp-1',
    fileName: 'rechnungen.csv',
    status: 'DONE',
    accountId: 'acc-1',
    accountLabel: 'Vereinskonto',
    userEmail: 'anna@example.ch',
    rows: 11,
    newCount: 9,
    alreadyImported: 0,
    conflicts: 0,
    skipped: 1,
    errors: 1,
    noMember: 1,
    openTotal: 2390,
    createdAt: '2026-12-20T09:00:00Z',
    confirmedAt: '2026-12-20T09:05:00Z',
    undoneAt: null,
  };

  it('shows why an import cannot be undone', async () => {
    mockFetch({
      'GET /api/invoice-imports': { body: [log] },
      'POST /api/invoice-imports/imp-1/undo': {
        status: 409,
        body: {
          detail: 'Der Import kann nicht rückgängig gemacht werden: Den Rechnungen 1200, 1206 sind bereits Zahlungen zugeordnet oder Erinnerungen versendet.',
          code: 'UNDO_BLOCKED',
          invoiceNumbers: [1200, 1206],
        },
      },
    });
    await render(<InvoiceImportLogsScreen />, { wrapper: withSession(testSession({}, ['TREASURER'])) });

    expect(await screen.findByText("9 importiert, 0 bereits vorhanden, 0 Konflikte, 1 übersprungen, 1 fehlerhaft, 1 ohne Mitglied · offen CHF 2'390.00")).toBeTruthy();
    await fireEvent.press(screen.getByTestId('invoice-import-undo-imp-1'));
    await fireEvent.press(await screen.findByTestId('confirm-ok'));

    expect(
      await screen.findByText(
        'Der Import kann nicht rückgängig gemacht werden: Den Rechnungen 1200, 1206 sind bereits Zahlungen zugeordnet oder Erinnerungen versendet.',
      ),
    ).toBeTruthy();
    expect(screen.queryByText('Rückgängig gemacht')).toBeNull();
  });

  it('undoes an import', async () => {
    const { calls } = mockFetch({
      'GET /api/invoice-imports': { body: [log] },
      'POST /api/invoice-imports/imp-1/undo': { body: { ...log, status: 'UNDONE', undoneAt: '2026-12-21T10:00:00Z' } },
    });
    await render(<InvoiceImportLogsScreen />, { wrapper: withSession(testSession({}, ['TREASURER'])) });

    await fireEvent.press(await screen.findByTestId('invoice-import-undo-imp-1'));
    await fireEvent.press(await screen.findByTestId('confirm-ok'));

    expect(await screen.findByText('Rückgängig gemacht')).toBeTruthy();
    await waitFor(() => expect(calls.some((c) => c.path === '/api/invoice-imports/imp-1/undo')).toBe(true));
  });
});
