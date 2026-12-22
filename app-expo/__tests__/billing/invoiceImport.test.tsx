import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';
import * as DocumentPicker from 'expo-document-picker';

import InvoiceImportScreen from '@/features/billing/InvoiceImportScreen';
import { InvoiceList } from '@/features/billing/InvoiceList';

import { mockFetch } from '../support/fetch';
import { focusAgain, resetFocus } from '../support/focus';
import { testSession, withSession } from '../support/session';

jest.mock('expo-router', () => ({
  useFocusEffect: (callback: () => void) => require('../support/focus').mockUseFocusEffect(callback),
  router: { push: jest.fn(), back: jest.fn() },
  useLocalSearchParams: () => ({}),
  Stack: { Screen: () => null },
}));
jest.mock('@/api/files', () => ({
  appendPickedFile: jest.fn((form: FormData, field: string, asset: { name: string }) => form.append(field, asset.name)),
  downloadFile: jest.fn(),
  openFile: jest.fn(),
}));
jest.mock('expo-document-picker', () => ({ getDocumentAsync: jest.fn() }));

/** Change import-clubdesk-invoices, task 6.1: preview, confirmation and errors of the Clubdesk invoice import. */

const accounts = [
  { id: 'acc-twint', label: 'TWINT', iban: 'CH9300762011623852957', isDefault: false },
  { id: 'acc-1', label: 'Vereinskonto', iban: 'CH4431999123000889012', isDefault: true },
];

const line = (overrides: Record<string, unknown>) => ({
  line: 2,
  action: 'NEW',
  number: 1200,
  recipientName: 'Muster Ana',
  title: 'Trainerjacke',
  amount: 85,
  openAmount: 85,
  sourceStatus: 'Gestellt',
  target: 'OPEN',
  invoiceDate: '2026-06-01',
  dueDate: '2026-06-30',
  reference: '210000000000000000000012003',
  externalId: '1000123',
  memberId: 'm-1',
  memberName: 'Muster Ana',
  noMember: false,
  messages: [],
  ...overrides,
});

const preview = {
  id: 'imp-1',
  fileName: 'rechnungen.csv',
  charset: 'UTF-8',
  separator: ',',
  accountId: 'acc-1',
  accountLabel: 'Vereinskonto',
  accountIban: 'CH4431999123000889012',
  accountHolderName: 'Kassier Muster',
  rows: 3,
  newCount: 2,
  alreadyImported: 0,
  conflicts: 0,
  skipped: 0,
  errors: 1,
  noMember: 1,
  openTotal: 1685,
  lines: [
    line({}),
    line({ line: 3, number: 1205, recipientName: 'Beispiel Bau AG', title: 'Sponsoring 2026', amount: 1600, openAmount: 1600, memberId: null, memberName: null, noMember: true }),
    line({ line: 4, number: 1209, recipientName: 'Fehler Ivo', action: 'ERROR', messages: ['Die Prüfziffer der Referenznummer ist falsch.'] }),
  ],
};

const protocol = {
  id: 'imp-1',
  fileName: 'rechnungen.csv',
  status: 'DONE',
  accountId: 'acc-1',
  accountLabel: 'Vereinskonto',
  userEmail: 'anna@example.ch',
  rows: 3,
  newCount: 2,
  alreadyImported: 0,
  conflicts: 0,
  skipped: 0,
  errors: 1,
  noMember: 1,
  openTotal: 1685,
  createdAt: '2026-12-20T09:00:00Z',
  confirmedAt: '2026-12-20T09:05:00Z',
  undoneAt: null,
};

function pickFile(name: string) {
  (DocumentPicker.getDocumentAsync as jest.Mock).mockResolvedValue({
    canceled: false,
    assets: [{ uri: `file:///cache/${name}`, name, mimeType: 'text/csv' }],
  });
}

async function upload() {
  await fireEvent.press(await screen.findByTestId('invoice-import-pick'));
  await screen.findByText('rechnungen.csv');
  await fireEvent.press(screen.getByTestId('invoice-import-upload'));
}

describe('Clubdesk invoice import', () => {
  it('shows the preview with counters, open total and a filterable table, for the default account', async () => {
    const { fetchMock } = mockFetch({
      'GET /api/club/accounts': { body: accounts },
      'POST /api/invoice-imports': { status: 201, body: preview },
    });
    pickFile('rechnungen.csv');
    await render(<InvoiceImportScreen />, { wrapper: withSession(testSession({}, ['TREASURER'])) });

    await upload();

    expect(await screen.findByTestId('invoice-import-preview')).toBeTruthy();
    expect(screen.getByText("CHF 1'685.00")).toBeTruthy();
    expect(screen.getByText('Vereinskonto · Kassier Muster')).toBeTruthy();
    expect(screen.getByText('2 Rechnungen importieren')).toBeTruthy();
    expect(screen.getByText('1200 · Muster Ana')).toBeTruthy();
    expect(screen.getByText('Die Prüfziffer der Referenznummer ist falsch.')).toBeTruthy();
    // The default account is preselected and sent along.
    const call = fetchMock.mock.calls.find(([url]) => String(url).includes('/api/invoice-imports'))!;
    expect(new URL(String(call[0])).searchParams.get('accountId')).toBe('acc-1');

    // Filter: only rows without member.
    await fireEvent.press(screen.getByLabelText('Ohne Mitglied (1)'));
    expect(screen.getByText('1205 · Beispiel Bau AG')).toBeTruthy();
    expect(screen.queryByText('1200 · Muster Ana')).toBeNull();
    expect(screen.queryByText('1209 · Fehler Ivo')).toBeNull();

    // Filter: only erroneous rows.
    await fireEvent.press(screen.getByLabelText('Fehlerhaft (1)'));
    expect(screen.getByText('1209 · Fehler Ivo')).toBeTruthy();
    expect(screen.queryByText('1205 · Beispiel Bau AG')).toBeNull();
  });

  it('confirms the import after asking and shows the result', async () => {
    const { calls } = mockFetch({
      'GET /api/club/accounts': { body: accounts },
      'POST /api/invoice-imports': { status: 201, body: preview },
      'POST /api/invoice-imports/imp-1/confirm': { body: protocol },
    });
    pickFile('rechnungen.csv');
    await render(<InvoiceImportScreen />, { wrapper: withSession(testSession({}, ['TREASURER'])) });

    await upload();
    await fireEvent.press(await screen.findByTestId('invoice-import-confirm'));
    expect(await screen.findByText("2 Rechnungen mit offenen Beträgen von CHF 1'685.00 importieren?")).toBeTruthy();
    await fireEvent.press(screen.getByTestId('confirm-ok'));

    expect(await screen.findByTestId('invoice-import-result')).toBeTruthy();
    expect(screen.getByText("2 Rechnungen importiert, offen CHF 1'685.00.")).toBeTruthy();
    await waitFor(() => expect(calls.some((c) => c.method === 'POST' && c.path === '/api/invoice-imports/imp-1/confirm')).toBe(true));
  });

  it('discards the preview', async () => {
    const { calls } = mockFetch({
      'GET /api/club/accounts': { body: accounts },
      'POST /api/invoice-imports': { status: 201, body: preview },
      'DELETE /api/invoice-imports/imp-1': {},
    });
    pickFile('rechnungen.csv');
    await render(<InvoiceImportScreen />, { wrapper: withSession(testSession({}, ['TREASURER'])) });

    await upload();
    await fireEvent.press(await screen.findByTestId('invoice-import-discard'));

    await waitFor(() => expect(screen.queryByTestId('invoice-import-preview')).toBeNull());
    expect(calls.some((c) => c.method === 'DELETE' && c.path === '/api/invoice-imports/imp-1')).toBe(true);
  });

  it('shows why a file is refused', async () => {
    mockFetch({
      'GET /api/club/accounts': { body: accounts },
      'POST /api/invoice-imports': {
        status: 400,
        body: {
          detail: 'Die Eingaben sind ungültig.',
          errors: { file: 'Das ist der Mitgliederexport von Clubdesk, nicht der Rechnungsexport.' },
        },
      },
    });
    pickFile('rechnungen.csv');
    await render(<InvoiceImportScreen />, { wrapper: withSession(testSession({}, ['TREASURER'])) });

    await upload();

    expect(await screen.findByText('Das ist der Mitgliederexport von Clubdesk, nicht der Rechnungsexport.')).toBeTruthy();
    expect(screen.queryByTestId('invoice-import-preview')).toBeNull();
  });

  it('asks for a QR-IBAN account when the chosen account has none', async () => {
    const { fetchMock } = mockFetch({
      'GET /api/club/accounts': { body: accounts },
      'POST /api/invoice-imports': {
        status: 400,
        body: {
          detail: 'Die Eingaben sind ungültig.',
          code: 'QR_IBAN_REQUIRED',
          errors: { accountId: 'Die Datei enthält QR-Referenzen. Bitte ein Konto mit QR-IBAN wählen.' },
        },
      },
    });
    pickFile('rechnungen.csv');
    await render(<InvoiceImportScreen />, { wrapper: withSession(testSession({}, ['TREASURER'])) });

    await fireEvent.press(await screen.findByLabelText('TWINT'));
    await upload();

    expect(await screen.findByText('Die Datei enthält QR-Referenzen. Bitte ein Konto mit QR-IBAN wählen.')).toBeTruthy();
    const call = fetchMock.mock.calls.find(([url]) => String(url).includes('/api/invoice-imports'))!;
    expect(new URL(String(call[0])).searchParams.get('accountId')).toBe('acc-twint');
  });

  it('shows an account that was added in the club tab meanwhile', async () => {
    resetFocus();
    let stored: typeof accounts = [];
    mockFetch({ 'GET /api/club/accounts': () => ({ body: stored }) });
    await render(<InvoiceImportScreen />, { wrapper: withSession(testSession({}, ['ADMIN'])) });
    expect(await screen.findByText('Es gibt noch kein Zahlungskonto. Der Vereinsadmin erfasst es unter «Verein → Zahlungskonten».')).toBeTruthy();

    stored = accounts;
    await focusAgain();

    expect(await screen.findByLabelText('Vereinskonto')).toBeTruthy();
    expect(screen.queryByText('Es gibt noch kein Zahlungskonto. Der Vereinsadmin erfasst es unter «Verein → Zahlungskonten».')).toBeNull();
  });

  it('is not available to trainers', async () => {
    mockFetch({});
    await render(<InvoiceImportScreen />, { wrapper: withSession(testSession({}, ['TRAINER'])) });
    expect(screen.getByText('Dafür fehlt die Berechtigung.')).toBeTruthy();
  });

  it('offers "Aus Clubdesk importieren" in the invoice list', async () => {
    mockFetch({ 'GET /api/invoice-runs': { body: [] }, 'GET /api/invoices': { body: [] } });
    await render(<InvoiceList />, { wrapper: withSession(testSession({}, ['TREASURER'])) });
    expect(await screen.findByTestId('invoices-import')).toBeTruthy();
    expect(screen.getByText('Aus Clubdesk importieren')).toBeTruthy();
  });
});
