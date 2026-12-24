import { fireEvent, render, screen } from '@testing-library/react-native';
import { router } from 'expo-router';

import GroupDetailScreen from '@/app/(app)/groups/[id]/index';
import type { Role } from '@/auth/types';
import type { GroupDetail } from '@/features/groups/api';

import { mockFetch } from '../support/fetch';
import { testSession, withSession } from '../support/session';

jest.mock('expo-router', () => ({
  router: { push: jest.fn(), back: jest.fn(), replace: jest.fn() },
  Stack: { Screen: () => null },
  useLocalSearchParams: () => ({ id: 'g1' }),
  useFocusEffect: jest.fn(),
}));

const detail = (archivedAt: string | null): GroupDetail => ({
  group: {
    id: 'g1',
    name: 'U12',
    type: 'TRAINING',
    description: null,
    season: null,
    location: null,
    archivedAt,
    trainers: [],
    memberCount: 0,
    leaders: [],
  },
  leaders: [],
  participants: [],
});

async function open(role: Role, archivedAt: string | null = null) {
  mockFetch({ 'GET /api/groups/g1': { body: detail(archivedAt) }, 'GET /api/users': { body: [] } });
  await render(<GroupDetailScreen />, { wrapper: withSession(testSession({}, [role])) });
  await screen.findByText('Teilnehmende (0)');
}

describe('Group view: adding members', () => {
  it('offers a trainer only to create a new member', async () => {
    await open('TRAINER');
    expect(screen.queryByText('Mitglied hinzufügen')).toBeNull();
    await fireEvent.press(screen.getByText('Neues Mitglied erfassen'));
    expect(router.push).toHaveBeenCalledWith('/groups/g1/new-member');
  });

  it('offers the admin both ways', async () => {
    await open('ADMIN');
    expect(screen.getByText('Neues Mitglied erfassen')).toBeTruthy();
    expect(screen.getByText('Mitglied hinzufügen')).toBeTruthy();
  });

  it.each<Role>(['ADMIN', 'TRAINER'])('offers nothing in an archived group (%s)', async (role) => {
    await open(role, '2026-12-01T10:00:00Z');
    expect(screen.queryByText('Neues Mitglied erfassen')).toBeNull();
    expect(screen.queryByText('Mitglied hinzufügen')).toBeNull();
  });
});
