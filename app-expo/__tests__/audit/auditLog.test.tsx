import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';

import AuditScreen from '@/features/audit/AuditScreen';

import { mockFetch } from '../support/fetch';
import { testSession, withSession } from '../support/session';

const entry = (i: number, action = 'PAYMENT_IMPORT') => ({
  id: `a-${i}`,
  createdAt: '2026-12-18T09:30:00Z',
  userId: 'user-1',
  userEmail: 'anna@example.ch',
  action,
  target: `Import ${i}`,
  details: JSON.stringify({ importId: 'imp-1', amount: '200.00' }),
});

const queryOf = (fetchMock: jest.Mock, n: number) => new URL(String(fetchMock.mock.calls[n][0])).searchParams;

describe('Audit log', () => {
  it('lists entries with time, user, action, target and details, filters and loads more', async () => {
    const { fetchMock } = mockFetch({
      'GET /api/audit': (init) => {
        void init;
        const params = queryOf(fetchMock, fetchMock.mock.calls.length - 1);
        const limit = Number(params.get('limit'));
        const action = params.get('action');
        if (action) return { body: [entry(1, action)] };
        return { body: Array.from({ length: limit }, (_, i) => entry(i)) };
      },
    });
    await render(<AuditScreen />, { wrapper: withSession(testSession()) });

    expect(await screen.findByText('Import 0')).toBeTruthy();
    expect(screen.getAllByText('Zahlungsimport').length).toBeGreaterThan(1);
    expect(screen.getAllByText('anna@example.ch')).toHaveLength(50);
    expect(screen.getAllByText('Betrag: 200.00')).toHaveLength(50);
    expect(queryOf(fetchMock, 0).get('limit')).toBe('50');

    await fireEvent.press(screen.getByTestId('audit-more'));
    await waitFor(() => expect(screen.getAllByText('anna@example.ch')).toHaveLength(100));
    expect(queryOf(fetchMock, 1).get('limit')).toBe('100');

    await fireEvent.press(screen.getByLabelText('Erinnerungen versendet'));
    await waitFor(() => expect(screen.getAllByText('anna@example.ch')).toHaveLength(1));
    expect(queryOf(fetchMock, 2).get('action')).toBe('REMINDERS_SENT');
    expect(screen.queryByTestId('audit-more')).toBeNull();
  });

  it('is only for admins', async () => {
    const { calls } = mockFetch({});
    await render(<AuditScreen />, { wrapper: withSession(testSession({}, ['TREASURER'])) });
    expect(screen.getByText('Das Protokoll ist nur für Admins sichtbar.')).toBeTruthy();
    expect(calls).toHaveLength(0);
  });
});
