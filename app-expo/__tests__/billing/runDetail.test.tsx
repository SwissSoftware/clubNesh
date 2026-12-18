import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';
import { router } from 'expo-router';

import { RunDetail } from '@/features/billing/RunDetail';

import { mockFetch } from '../support/fetch';
import { testSession, withSession } from '../support/session';

jest.mock('expo-router', () => ({ router: { push: jest.fn(), replace: jest.fn(), back: jest.fn() } }));
jest.mock('@/api/files', () => ({ downloadFile: jest.fn(), openFile: jest.fn() }));

const baseRun = {
  id: 'run-1',
  title: 'Clanarina 2027',
  referenceDate: '2027-01-01',
  invoiceDate: '2026-12-18',
  dueDate: '2027-01-31',
  groupIds: ['g-dec'],
  status: 'DRAFT',
  issueTotal: 0,
  issueDone: 0,
  issueError: null,
  drafts: 2,
  issued: 0,
  emails: 0,
  print: 0,
  failed: 0,
  total: 500,
  createdAt: '2026-12-18T10:00:00Z',
  issuedAt: null,
};
const row = (id: string, name: string, total: number, state = 'DRAFT', deliveryStatus = 'NONE', number: number | null = null) => ({
  id, runId: 'run-1', runTitle: 'Clanarina 2027', number, recipientName: name, title: 'Clanarina 2027', total, paid: 0, openAmount: total,
  dueDate: '2027-01-31', status: state === 'DRAFT' ? 'DRAFT' : 'ISSUED', state, deliveryStatus, reminderLevel: 0,
});
const drafts = [row('i-1', 'Familie Muster', 300), row('i-2', 'Tim Beispiel', 200)];
const issued = [row('i-1', 'Familie Muster', 300, 'OPEN', 'EMAIL_SENT', 1001), row('i-2', 'Tim Beispiel', 200, 'OPEN', 'PRINT', 1002)];
const reviews = [{ reason: 'BIRTH_DATE_MISSING', householdId: 'h-2', members: [{ id: 'm-ana', name: 'Ana Test' }] }];
const previewBody = { referenceDate: '2027-01-01', groupIds: ['g-dec'], recipients: [], totals: {}, reviews };

describe('RunDetail', () => {
  it('"Freigeben und versenden" warns about cases to check, calls issue and shows progress until done', async () => {
    const states = [
      { run: baseRun, invoices: drafts },
      { run: { ...baseRun, status: 'ISSUING', issueTotal: 2, issueDone: 1, drafts: 0, issued: 2 }, invoices: issued },
      { run: { ...baseRun, status: 'ISSUED', issueTotal: 2, issueDone: 2, drafts: 0, issued: 2, emails: 1, print: 1, issuedAt: '2026-12-18T10:05:00Z' }, invoices: issued },
    ];
    let gets = 0;
    const { calls } = mockFetch({
      'GET /api/invoice-runs/run-1': () => ({ body: states[Math.min(gets++, states.length - 1)] }),
      'POST /api/fees/preview': { body: previewBody },
      'POST /api/invoice-runs/run-1/issue': { status: 202, body: { ...baseRun, status: 'ISSUING', issueTotal: 2, issueDone: 0 } },
    });
    await render(<RunDetail runId="run-1" pollMs={30} />, { wrapper: withSession(testSession({}, ['TREASURER'])) });

    expect(await screen.findByText('Familie Muster')).toBeTruthy();
    expect(await screen.findByTestId('preview-reviews')).toHaveTextContent(/Geburtsdatum fehlt/);

    await fireEvent.press(screen.getByTestId('run-issue'));
    expect(await screen.findByText(/2 Entwürfe jetzt freigeben und versenden\?[\s\S]*1 Fälle sind noch zu prüfen/)).toBeTruthy();
    await fireEvent.press(screen.getByTestId('confirm-ok'));

    await waitFor(() => expect(calls.some((c) => c.method === 'POST' && c.path === '/api/invoice-runs/run-1/issue')).toBe(true));
    expect(await screen.findByTestId('run-progress')).toBeTruthy();
    // Polls the run until the job is done, then offers the downloads.
    expect(await screen.findByText('Sammel-PDF (Post)')).toBeTruthy();
    expect(screen.queryByTestId('run-progress')).toBeNull();
    expect(screen.getByText('Per E-Mail versandt')).toBeTruthy();
    expect(gets).toBeGreaterThanOrEqual(3);
  });

  it('points to the club settings when no payment account exists', async () => {
    mockFetch({
      'GET /api/invoice-runs/run-1': { body: { run: baseRun, invoices: drafts } },
      'POST /api/fees/preview': { body: { ...previewBody, reviews: [] } },
      'POST /api/invoice-runs/run-1/issue': {
        status: 409,
        body: { status: 409, detail: 'Es ist kein Standardkonto für Rechnungen hinterlegt.', code: 'NO_DEFAULT_ACCOUNT' },
      },
    });
    await render(<RunDetail runId="run-1" />, { wrapper: withSession(testSession({}, ['TREASURER'])) });

    await fireEvent.press(await screen.findByTestId('run-issue'));
    await fireEvent.press(screen.getByTestId('confirm-ok'));

    expect(await screen.findByText('Es ist kein Standardkonto für Rechnungen hinterlegt.')).toBeTruthy();
    await fireEvent.press(screen.getByText('Zu den Vereinseinstellungen'));
    expect(router.push).toHaveBeenCalledWith('/club');
  });
});
