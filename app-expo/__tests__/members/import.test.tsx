import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';

import { ImportScreen } from '@/features/members/ImportScreen';

import { mockFetch } from '../support/fetch';
import { testSession, withSession } from '../support/session';

jest.mock('expo-document-picker', () => ({
  getDocumentAsync: jest.fn().mockResolvedValue({
    canceled: false,
    assets: [{ uri: 'file:///clubdesk.csv', name: 'clubdesk.csv', mimeType: 'text/csv' }],
  }),
}));
jest.mock('@/api/files', () => ({
  downloadFile: jest.fn(),
  appendPickedFile: (form: FormData, field: string, asset: { name: string }) => form.append(field, asset.name),
}));

const preview = {
  id: 'imp-1',
  fileName: 'clubdesk.csv',
  profile: 'CLUBDESK',
  charset: 'windows-1252',
  separator: ';',
  rows: 147,
  importable: 146,
  created: 140,
  updated: 6,
  unchanged: 0,
  errors: [{ line: 12, action: 'ERROR', name: null, changes: [], errors: { Nachname: 'Nachname oder Firma angeben.' }, duplicateOf: null }],
  duplicates: [{ line: 30, action: 'NEW', name: 'Lea Muster', changes: [], errors: {}, duplicateOf: 'Lea Muster (#12)' }],
  changes: [
    { line: 30, action: 'NEW', name: 'Lea Muster', changes: [], errors: {}, duplicateOf: 'Lea Muster (#12)' },
    { line: 31, action: 'CHANGED', name: 'Tim Beispiel', changes: ['Telefon mobil'], errors: {}, duplicateOf: null },
  ],
};

describe('member import', () => {
  it('uploads the file, shows the preview and confirms without skipped duplicates', async () => {
    const { calls } = mockFetch({
      'GET /api/member-imports': { body: [] },
      'POST /api/member-imports': { status: 201, body: preview },
      'POST /api/member-imports/imp-1/confirm': {
        body: {
          id: 'imp-1', fileName: 'clubdesk.csv', profile: 'CLUBDESK', status: 'DONE', created: 139, updated: 6, unchanged: 0,
          skipped: 1, errorCount: 1, errors: [{ line: 12, errors: { Nachname: 'Nachname oder Firma angeben.' } }],
          createdAt: '2026-12-18T10:00:00Z', confirmedAt: '2026-12-18T10:01:00Z', userEmail: 'anna@example.ch',
        },
      },
    });
    await render(<ImportScreen />, { wrapper: withSession(testSession()) });

    await fireEvent.press(await screen.findByTestId('import-pick'));

    expect(await screen.findByText('Importierbar: 146')).toBeTruthy();
    expect(screen.getByText('Fehler: 1')).toBeTruthy();
    expect(screen.getByText('Clubdesk')).toBeTruthy();
    expect(screen.getByText('Zeile 12: –')).toBeTruthy();
    expect(screen.getByText('Nachname: Nachname oder Firma angeben.')).toBeTruthy();
    expect(screen.getAllByText('Duplikat von: Lea Muster (#12)').length).toBeGreaterThan(0);
    expect(screen.getByText('Geändert: Telefon mobil')).toBeTruthy();
    const upload = calls.find((c) => c.method === 'POST' && c.path === '/api/member-imports')!;
    expect(upload.init.body).toBeInstanceOf(FormData);

    await fireEvent.press(screen.getByLabelText('Überspringen'));
    await fireEvent.press(screen.getByTestId('import-confirm'));
    await fireEvent.press(await screen.findByTestId('confirm-ok'));

    expect(await screen.findByText('Import abgeschlossen')).toBeTruthy();
    const confirmCall = calls.find((c) => c.path === '/api/member-imports/imp-1/confirm')!;
    expect(JSON.parse(String(confirmCall.init.body))).toEqual({ skipLines: [30] });
    await waitFor(() => expect(screen.queryByTestId('import-preview')).toBeNull());
  });
});
