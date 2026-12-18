import { fireEvent, render, screen, waitFor, within } from '@testing-library/react-native';

import PlanScreen from '@/app/(app)/groups/[id]/plan';
import type { GroupDetail, Training } from '@/features/groups/api';
import { addDays, today } from '@/lib/format';

import { mockFetch } from '../support/fetch';
import { testSession, withSession } from '../support/session';

jest.mock('expo-router', () => ({
  router: { push: jest.fn(), back: jest.fn(), replace: jest.fn() },
  Stack: { Screen: () => null },
  useLocalSearchParams: () => ({ id: 'g1' }),
}));

const detail: GroupDetail = {
  group: {
    id: 'g1',
    name: 'U12',
    type: 'TRAINING',
    description: null,
    season: null,
    location: 'Turnhalle Nord',
    archivedAt: null,
    trainers: [],
    memberCount: 0,
    leaders: [],
  },
  leaders: [],
  participants: [],
};

const tuesday: Training = {
  id: 't1',
  groupId: 'g1',
  groupName: 'U12',
  seriesId: 's1',
  date: addDays(today(), 3),
  startTime: '18:00:00',
  endTime: '19:30:00',
  location: 'Turnhalle Nord',
  cancelled: false,
  cancelReason: null,
  closureId: null,
};

describe('Training plan', () => {
  it('cancels a training with a reason', async () => {
    const { calls } = mockFetch({
      'GET /api/groups/g1': { body: detail },
      'GET /api/groups/g1/series': { body: [] },
      'GET /api/groups/g1/trainings': { body: [tuesday] },
      'POST /api/trainings/t1/cancel': (init) => ({
        body: { ...tuesday, cancelled: true, cancelReason: JSON.parse(String(init.body)).reason },
      }),
    });
    await render(<PlanScreen />, { wrapper: withSession(testSession({}, ['TRAINER'])) });

    const item = await screen.findByTestId('training-t1');
    await fireEvent.press(within(item).getAllByRole('button')[0]);
    await fireEvent.press(screen.getByTestId('training-cancel'));
    await fireEvent.changeText(screen.getByLabelText('Grund'), 'Halle belegt');
    await fireEvent.press(screen.getByTestId('training-cancel-confirm'));

    const cancel = calls.find((c) => c.path === '/api/trainings/t1/cancel');
    expect(JSON.parse(String(cancel?.init.body))).toEqual({ reason: 'Halle belegt' });
    expect(await within(screen.getByTestId('training-t1')).findByText('Abgesagt')).toBeTruthy();
    expect(screen.getByText('Halle belegt')).toBeTruthy();
  });

  it('creates a series and reloads the trainings', async () => {
    const { calls } = mockFetch({
      'GET /api/groups/g1': { body: detail },
      'GET /api/groups/g1/series': { body: [] },
      'GET /api/groups/g1/trainings': { body: [] },
      'POST /api/groups/g1/series': (init) => ({ status: 201, body: { id: 's1', groupId: 'g1', ...JSON.parse(String(init.body)) } }),
    });
    await render(<PlanScreen />, { wrapper: withSession(testSession({}, ['TRAINER'])) });

    await fireEvent.press(await screen.findByTestId('series-new'));
    await fireEvent.press(screen.getByLabelText('Di'));
    await fireEvent.changeText(screen.getByLabelText('Beginn'), '18');
    await fireEvent.changeText(screen.getByLabelText('Ende'), '19.30');
    await fireEvent.changeText(screen.getByLabelText('Gültig ab'), '1.8.2026');
    await fireEvent.changeText(screen.getByLabelText('Gültig bis'), '30.6.2027');
    await fireEvent.press(screen.getByTestId('series-save'));

    await waitFor(() => expect(calls.some((c) => c.method === 'POST')).toBe(true));
    const post = calls.find((c) => c.method === 'POST');
    expect(JSON.parse(String(post?.init.body))).toEqual({
      weekday: 2,
      startTime: '18:00',
      endTime: '19:30',
      location: null,
      validFrom: '2026-08-01',
      validTo: '2027-06-30',
    });
    await waitFor(() => expect(calls.filter((c) => c.path === '/api/groups/g1/trainings')).toHaveLength(2));
  });

  it('shows the field error of the server next to the field', async () => {
    mockFetch({
      'GET /api/groups/g1': { body: detail },
      'GET /api/groups/g1/series': { body: [] },
      'GET /api/groups/g1/trainings': { body: [] },
      'POST /api/groups/g1/series': {
        status: 400,
        body: { status: 400, detail: 'Bitte Eingaben prüfen.', errors: { endTime: 'Ende muss nach dem Beginn liegen.' } },
      },
    });
    await render(<PlanScreen />, { wrapper: withSession(testSession({}, ['TRAINER'])) });

    await fireEvent.press(await screen.findByTestId('series-new'));
    await fireEvent.press(screen.getByTestId('series-save'));

    expect(await screen.findByText('Ende muss nach dem Beginn liegen.')).toBeTruthy();
  });
});
