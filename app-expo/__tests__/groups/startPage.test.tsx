import { fireEvent, render, screen, within } from '@testing-library/react-native';
import { router } from 'expo-router';

import StartScreen from '@/app/(app)/index';
import type { Training } from '@/features/groups/api';
import { addDays, today } from '@/lib/format';

import { mockFetch } from '../support/fetch';
import { testSession, withSession } from '../support/session';

jest.mock('expo-router', () => ({
  router: { push: jest.fn(), back: jest.fn(), replace: jest.fn() },
}));

function training(overrides: Partial<Training>): Training {
  return {
    id: 't',
    groupId: 'g-u12',
    groupName: 'U12',
    seriesId: 's1',
    date: today(),
    startTime: '18:00:00',
    endTime: '19:30:00',
    location: 'Turnhalle Nord',
    cancelled: false,
    cancelReason: null,
    closureId: null,
    ...overrides,
  };
}

describe('Start page (trainer)', () => {
  beforeEach(() => jest.clearAllMocks());

  it('Heutiges Training: shows today\'s training on top and opens its attendance with one tap', async () => {
    const { calls } = mockFetch({
      'GET /api/trainings/upcoming': {
        body: [
          training({ id: 't-today' }),
          training({ id: 't-next', date: addDays(today(), 7) }),
        ],
      },
    });
    await render(<StartScreen />, { wrapper: withSession(testSession({}, ['TRAINER'])) });

    const button = await screen.findByLabelText('Anwesenheit U12 um 18:00 erfassen');
    expect(within(button).getByText('18:00–19:30 · Turnhalle Nord')).toBeTruthy();
    expect(calls[0].path).toBe('/api/trainings/upcoming');

    // Today's training comes before the next days.
    const order = screen.getAllByTestId(/^(today|upcoming)-/).map((el) => el.props.testID);
    expect(order).toEqual(['today-t-today', 'upcoming-t-next']);
    expect(screen.queryByText('Heute kein Training.')).toBeNull();

    await fireEvent.press(button);
    expect(router.push).toHaveBeenCalledWith('/trainings/t-today');
  });

  it('marks a cancelled training of today as cancelled with its reason', async () => {
    mockFetch({
      'GET /api/trainings/upcoming': {
        body: [training({ id: 't-off', cancelled: true, cancelReason: 'Halle belegt' })],
      },
    });
    await render(<StartScreen />, { wrapper: withSession(testSession({}, ['TRAINER'])) });

    const card = await screen.findByTestId('today-t-off');
    expect(within(card).getByText('Abgesagt')).toBeTruthy();
    expect(within(card).getByText('Halle belegt')).toBeTruthy();
    expect(screen.queryByLabelText('Anwesenheit U12 um 18:00 erfassen')).toBeNull();
  });

  it('says so when there is no training today', async () => {
    mockFetch({ 'GET /api/trainings/upcoming': { body: [] } });
    await render(<StartScreen />, { wrapper: withSession(testSession({}, ['TRAINER'])) });

    expect(await screen.findByText('Heute kein Training.')).toBeTruthy();
  });

  it('greets a treasurer with shortcuts instead of trainings', async () => {
    const { calls } = mockFetch({});
    await render(<StartScreen />, { wrapper: withSession(testSession({}, ['TREASURER'])) });

    expect(screen.getByText('Willkommen, Anna')).toBeTruthy();
    await fireEvent.press(screen.getByText('Rechnungen'));
    expect(router.push).toHaveBeenCalledWith('/finance/invoices');
    expect(screen.queryByText('Gruppen')).toBeNull();
    expect(calls).toHaveLength(0);
  });
});
