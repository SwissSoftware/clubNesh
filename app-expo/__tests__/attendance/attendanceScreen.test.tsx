import AsyncStorage from '@react-native-async-storage/async-storage';
import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';
import type { ReactNode } from 'react';

import { setCredentials } from '@/api/client';
import { AttendanceScreen } from '@/features/attendance/AttendanceScreen';
import { AttendanceQueueProvider } from '@/features/attendance/QueueProvider';

import { mockFetch, type Reply } from '../support/fetch';
import { testSession, withSession } from '../support/session';

jest.mock('expo-router', () => ({
  Stack: { Screen: () => null },
  router: { push: jest.fn() },
  useLocalSearchParams: () => ({}),
}));

const entry = (memberId: string, displayName: string, status: string | null = null) => ({
  memberId,
  number: 1,
  displayName,
  firstName: null,
  lastName: null,
  birthYear: 2015,
  status,
  recordedAt: null,
  recordedBy: null,
  updatedAt: null,
});

const list = {
  trainingId: 't1',
  groupId: 'g1',
  groupName: 'Jugend U12',
  date: '2026-12-17',
  startTime: '18:00:00',
  endTime: '19:30:00',
  location: 'Turnhalle Nord',
  cancelled: false,
  cancelReason: null,
  editable: true,
  onlyExcused: false,
  entries: [entry('m1', 'Muster Lea'), entry('m2', 'Beispiel Noah'), entry('m3', 'Test Mia', 'EXCUSED')],
  guests: [],
  trainers: [],
};

function routes(put: (memberId: string, body: { status: string; recordedAt: string }) => Reply) {
  const answer = (memberId: string) => (init: RequestInit) => {
    const body = JSON.parse(String(init.body));
    put(memberId, body);
    return { body: { entry: { ...list.entries.find((e) => e.memberId === memberId)!, status: body.status, recordedBy: 'anna@example.ch' }, applied: true } };
  };
  return {
    'GET /api/trainings/t1/attendance': { body: list },
    'GET /api/groups/g1': { body: { group: { id: 'g1', name: 'Jugend U12', trainers: [] } } },
    'PUT /api/trainings/t1/attendance/m1': answer('m1'),
    'PUT /api/trainings/t1/attendance/m2': answer('m2'),
    'PUT /api/trainings/t1/attendance/m3': answer('m3'),
  };
}

async function renderScreen() {
  const Session = withSession(testSession({}, ['TRAINER']));
  const wrapper = ({ children }: { children: ReactNode }) => (
    <Session>
      <AttendanceQueueProvider>{children}</AttendanceQueueProvider>
    </Session>
  );
  await render(<AttendanceScreen trainingId="t1" />, { wrapper });
  await screen.findByText(/Muster Lea/);
}

beforeEach(async () => {
  await AsyncStorage.clear();
  setCredentials({ token: 'token', clubId: 'club-a' });
});

describe('AttendanceScreen', () => {
  it('marks a member present with one tap', async () => {
    const put = jest.fn();
    mockFetch(routes(put));
    await renderScreen();

    await fireEvent.press(screen.getByLabelText('Muster Lea: Anwesend'));

    await waitFor(() => expect(put).toHaveBeenCalledWith('m1', expect.objectContaining({ status: 'PRESENT' })));
    expect(new Date(put.mock.calls[0][1].recordedAt).getTime()).not.toBeNaN();
    await waitFor(() => expect(screen.queryByText('nicht übertragen')).toBeNull());
    expect(screen.getByLabelText('Muster Lea: Anwesend').props.accessibilityState.selected).toBe(true);
  });

  it('"alle anwesend" marks everyone present except members already excused', async () => {
    const put = jest.fn();
    mockFetch(routes(put));
    await renderScreen();

    await fireEvent.press(screen.getByTestId('attendance-all-present'));

    await waitFor(() => expect(put).toHaveBeenCalledTimes(2));
    expect(put.mock.calls.map((c) => [c[0], c[1].status])).toEqual([
      ['m1', 'PRESENT'],
      ['m2', 'PRESENT'],
    ]);
    expect(screen.getByTestId('attendance-counts')).toHaveTextContent('2 anwesend · 1 entschuldigt · 0 abwesend · 0 offen');
  });

  it('shows "nicht übertragen" while offline and transfers once the connection is back', async () => {
    const put = jest.fn();
    const { fetchMock } = mockFetch(routes(put));
    await renderScreen();
    const online = fetchMock.getMockImplementation()!;
    fetchMock.mockImplementation(async () => {
      throw new TypeError('Network request failed');
    });

    await fireEvent.press(screen.getByLabelText('Beispiel Noah: Abwesend'));

    expect(await screen.findByText('nicht übertragen')).toBeTruthy();
    expect(screen.getByTestId('attendance-pending-banner')).toHaveTextContent(/1 Änderung nicht übertragen/);
    expect(screen.getByLabelText('Beispiel Noah: Abwesend').props.accessibilityState.selected).toBe(true);
    expect(put).not.toHaveBeenCalled();

    fetchMock.mockImplementation(online);
    await fireEvent.press(screen.getByText('Jetzt übertragen'));

    await waitFor(() => expect(put).toHaveBeenCalledWith('m2', expect.objectContaining({ status: 'ABSENT' })));
    await waitFor(() => expect(screen.queryByText('nicht übertragen')).toBeNull());
    expect(screen.queryByTestId('attendance-pending-banner')).toBeNull();
  });

  it('shows the server rejection when the correction period is over', async () => {
    mockFetch({
      ...routes(jest.fn()),
      'PUT /api/trainings/t1/attendance/m1': {
        status: 403,
        body: { status: 403, detail: 'Die Anwesenheit kann nur bis 14 Tage nach dem Training korrigiert werden.' },
      },
    });
    await renderScreen();

    await fireEvent.press(screen.getByLabelText('Muster Lea: Abwesend'));

    expect(await screen.findByTestId('attendance-rejected')).toHaveTextContent(/nur bis 14 Tage/);
    expect(screen.queryByText('nicht übertragen')).toBeNull();
  });
  it('shows the transferred status after a restart even if the queue sent before the list arrived', async () => {
    // A tap from before the restart is still in the stored queue.
    await AsyncStorage.setItem(
      'clubnesh.attendanceQueue.v1.user-1.club-a',
      JSON.stringify([{ id: 'e1', trainingId: 't1', memberId: 'm1', status: 'ABSENT', label: 'Muster Lea', recordedAt: new Date().toISOString(), attempts: 1 }]),
    );
    let sent = false;
    let releaseFirstGet: () => void = () => {};
    const firstGetReleased = new Promise<void>((resolve) => (releaseFirstGet = resolve));
    let gets = 0;
    global.fetch = jest.fn(async (input: RequestInfo | URL, init: RequestInit = {}) => {
      const path = new URL(String(input)).pathname;
      const method = init.method ?? 'GET';
      if (method === 'PUT' && path === '/api/trainings/t1/attendance/m1') {
        sent = true;
        releaseFirstGet();
        return new Response(JSON.stringify({ entry: { ...list.entries[0], status: 'ABSENT' }, applied: true }));
      }
      if (path === '/api/trainings/t1/attendance') {
        // The first answer was computed before the queued change arrived on the server.
        const stale = ++gets === 1;
        if (stale) await firstGetReleased;
        const entries = list.entries.map((e) => (e.memberId === 'm1' && !stale && sent ? { ...e, status: 'ABSENT' } : e));
        return new Response(JSON.stringify({ ...list, entries }));
      }
      if (path === '/api/groups/g1') return new Response(JSON.stringify({ group: { id: 'g1', name: 'Jugend U12', trainers: [] } }));
      return new Response('{}', { status: 404 });
    }) as unknown as typeof fetch;

    await renderScreen();

    await waitFor(() => expect(screen.getByLabelText('Muster Lea: Abwesend').props.accessibilityState.selected).toBe(true));
    expect(screen.queryByText('nicht übertragen')).toBeNull();
    expect(gets).toBeGreaterThanOrEqual(2);
  });
});
