import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';
import * as DocumentPicker from 'expo-document-picker';

import ImportScreen from '@/features/payments/ImportScreen';
import ImportLogsScreen from '@/features/payments/ImportLogsScreen';

import { mockFetch } from '../support/fetch';
import { focusAgain, resetFocus } from '../support/focus';
import { testSession, withSession } from '../support/session';

jest.mock('expo-router', () => ({
  useFocusEffect: (callback: () => void) => require('../support/focus').mockUseFocusEffect(callback),
  router: { push: jest.fn() },
  useLocalSearchParams: () => ({}),
  Stack: { Screen: () => null },
}));
jest.mock('@/api/files', () => ({
  appendPickedFile: jest.fn((form: FormData, field: string, asset: { name: string }) => form.append(field, asset.name)),
  downloadFile: jest.fn(),
  openFile: jest.fn(),
}));
jest.mock('expo-document-picker', () => ({ getDocumentAsync: jest.fn() }));

const accounts = [
  { id: 'acc-1', label: 'Vereinskonto', iban: 'CH0000000000000000001', isDefault: true },
  { id: 'acc-2', label: 'Sparkonto', iban: 'CH0000000000000000002', isDefault: false },
];

const result = {
  importId: 'imp-1',
  format: 'CAMT',
  accountId: 'acc-1',
  newCount: 3,
  duplicateCount: 2,
  assignedCount: 2,
  reviewCount: 1,
  payoutCount: 0,
  message: null,
};

function pickFile(name: string) {
  (DocumentPicker.getDocumentAsync as jest.Mock).mockResolvedValue({
    canceled: false,
    assets: [{ uri: `file:///cache/${name}`, name, mimeType: 'text/plain' }],
  });
}

const urlOf = (fetchMock: jest.Mock, path: string) =>
  new URL(String(fetchMock.mock.calls.find(([url]) => String(url).includes(path))![0]));

describe('Payment import', () => {
  it('imports a camt file without asking for an account and shows the result', async () => {
    const { fetchMock } = mockFetch({
      'GET /api/club/accounts': { body: accounts },
      'POST /api/payments/import': { status: 201, body: result },
    });
    pickFile('auszug.xml');
    await render(<ImportScreen />, { wrapper: withSession(testSession({}, ['TREASURER'])) });

    await fireEvent.press(screen.getByLabelText('camt.053/054'));
    expect(screen.getByText('Das Konto wird anhand der IBAN in der Datei erkannt.')).toBeTruthy();
    await fireEvent.press(screen.getByTestId('import-pick'));
    expect(await screen.findByText('auszug.xml')).toBeTruthy();
    await fireEvent.press(screen.getByTestId('import-submit'));

    expect(await screen.findByText('3 neue Zahlungen, 2 bereits vorhanden.')).toBeTruthy();
    expect(screen.getByText('Automatisch zugeordnet')).toBeTruthy();
    const url = urlOf(fetchMock, '/api/payments/import');
    expect(url.searchParams.get('format')).toBe('CAMT');
    expect(url.searchParams.get('accountId')).toBeNull();
  });

  it('maps the columns of a bank CSV for the chosen account and imports with the mapping', async () => {
    const mapping = {
      dateColumn: 'Datum',
      amountColumn: null,
      creditColumn: 'Gutschrift',
      textColumn: 'Text',
      payerColumn: null,
      referenceColumn: null,
      dateFormat: 'dd.MM.yyyy',
      decimalSeparator: '.',
      thousandsSeparator: "'",
    };
    const { fetchMock } = mockFetch({
      'GET /api/club/accounts': { body: accounts },
      'POST /api/payments/import/preview': {
        body: {
          header: ['Datum', 'Gutschrift', 'Text', 'Saldo'],
          sample: [['01.12.2026', "1'600.00", 'Muster', '5000']],
          mapping,
          credits: [{ bookingDate: '2026-12-01', amount: 1600, fee: null, reference: null, payerName: 'Muster Max', phone: null, message: null }],
        },
      },
      'POST /api/payments/import': { status: 201, body: { ...result, format: 'BANK_CSV', accountId: 'acc-2' } },
    });
    pickFile('konto.csv');
    await render(<ImportScreen />, { wrapper: withSession(testSession({}, ['TREASURER'])) });

    await fireEvent.press(screen.getByLabelText('Bank-CSV'));
    await fireEvent.press(await screen.findByLabelText('Sparkonto'));
    await fireEvent.press(screen.getByTestId('import-pick'));

    expect(await screen.findByText('Erkannte Gutschriften: 1')).toBeTruthy();
    expect(screen.getByText('Muster Max')).toBeTruthy();
    expect(urlOf(fetchMock, '/api/payments/import/preview').searchParams.get('accountId')).toBe('acc-2');

    // Map the booking text to "Saldo" instead, just to see the change reaches the server.
    await fireEvent.press(screen.getAllByLabelText('Saldo')[3]);
    await fireEvent.press(screen.getByTestId('import-submit'));

    expect(await screen.findByTestId('import-result')).toBeTruthy();
    const call = fetchMock.mock.calls.find(([u, init]) => String(u).includes('/api/payments/import?') && init?.method === 'POST')!;
    const url = new URL(String(call[0]));
    expect(url.searchParams.get('format')).toBe('BANK_CSV');
    expect(url.searchParams.get('accountId')).toBe('acc-2');
    expect(JSON.parse(url.searchParams.get('mapping')!)).toEqual({ ...mapping, textColumn: 'Saldo' });
  });

  it('shows the server message for an unknown account', async () => {
    mockFetch({
      'GET /api/club/accounts': { body: accounts },
      'POST /api/payments/import': { status: 400, body: { detail: 'Kein Zahlungskonto mit der IBAN CH99 0000.', code: 'UNKNOWN_ACCOUNT' } },
    });
    pickFile('fremd.xml');
    await render(<ImportScreen />, { wrapper: withSession(testSession({}, ['TREASURER'])) });

    await fireEvent.press(screen.getByLabelText('camt.053/054'));
    await fireEvent.press(screen.getByTestId('import-pick'));
    await screen.findByText('fremd.xml');
    await fireEvent.press(screen.getByTestId('import-submit'));

    expect(await screen.findByText('Kein Zahlungskonto mit der IBAN CH99 0000.')).toBeTruthy();
  });

  it('shows an account that was added in the club tab meanwhile', async () => {
    resetFocus();
    let stored: typeof accounts = [];
    mockFetch({ 'GET /api/club/accounts': () => ({ body: stored }) });
    await render(<ImportScreen />, { wrapper: withSession(testSession({}, ['TREASURER'])) });
    await fireEvent.press(await screen.findByLabelText('Bank-CSV'));
    expect(await screen.findByText('Es gibt noch kein Zahlungskonto. Der Vereinsadmin erfasst es unter «Verein → Zahlungskonten».')).toBeTruthy();

    stored = accounts;
    await focusAgain();

    await waitFor(() =>
      expect(screen.queryByText('Es gibt noch kein Zahlungskonto. Der Vereinsadmin erfasst es unter «Verein → Zahlungskonten».')).toBeNull(),
    );
  });

  it('is not available to trainers', async () => {
    mockFetch({});
    await render(<ImportScreen />, { wrapper: withSession(testSession({}, ['TRAINER'])) });
    expect(screen.getByText('Dafür fehlt die Berechtigung.')).toBeTruthy();
  });
});

describe('Import logs', () => {
  it('undoes an import after confirmation', async () => {
    const log = {
      id: 'imp-1',
      format: 'CAMT',
      fileName: 'auszug.xml',
      accountId: 'acc-1',
      accountLabel: 'Vereinskonto',
      userEmail: 'anna@example.ch',
      newCount: 3,
      duplicateCount: 0,
      assignedCount: 2,
      reviewCount: 1,
      payoutCount: 0,
      createdAt: '2026-12-01T10:00:00Z',
      undoneAt: null,
    };
    const { calls } = mockFetch({
      'GET /api/payment-imports': { body: [log] },
      'POST /api/payment-imports/imp-1/undo': { body: { ...log, undoneAt: '2026-12-02T10:00:00Z' } },
    });
    await render(<ImportLogsScreen />, { wrapper: withSession(testSession({}, ['TREASURER'])) });

    await fireEvent.press(await screen.findByTestId('undo-imp-1'));
    await fireEvent.press(await screen.findByTestId('confirm-ok'));

    expect(await screen.findByText('Rückgängig gemacht')).toBeTruthy();
    await waitFor(() => expect(calls.some((c) => c.path === '/api/payment-imports/imp-1/undo')).toBe(true));
  });
});
