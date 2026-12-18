import AsyncStorage from '@react-native-async-storage/async-storage';
import { act, render, screen, waitFor } from '@testing-library/react-native';
import { Text } from 'react-native';

import { getCredentials } from '@/api/client';
import { SessionProvider, useSession, type Session } from '@/auth/session';
import type { Me } from '@/auth/types';

import { mockFetch } from '../support/fetch';

jest.mock('expo-secure-store', () => {
  const store = new Map<string, string>();
  return {
    setItemAsync: async (k: string, v: string) => void store.set(k, v),
    getItemAsync: async (k: string) => store.get(k) ?? null,
    deleteItemAsync: async (k: string) => void store.delete(k),
  };
});

const me = (clubs: Me['clubs']): Me => ({
  id: 'user-1',
  email: 'anna@example.ch',
  displayName: 'Anna',
  platformOperator: false,
  clubs,
  activeClubId: null,
  roles: [],
});

const clubA = { id: 'club-a', code: 'tva', name: 'Turnverein A', roles: ['ADMIN' as const] };
const clubB = { id: 'club-b', code: 'tvb', name: 'Tanzclub B', roles: ['TRAINER' as const] };

let session: Session;
function Probe() {
  session = useSession();
  return <Text>{`${session.status}|${session.club?.name ?? '-'}`}</Text>;
}

describe('SessionProvider', () => {
  beforeEach(async () => {
    await AsyncStorage.clear();
  });

  it('selects the only club right after login and sends token and club with each request', async () => {
    const { calls } = mockFetch({
      'POST /api/auth/login': { body: { token: 'tok-1', user: me([clubA]) } },
    });
    await render(
      <SessionProvider>
        <Probe />
      </SessionProvider>,
    );
    await screen.findByText('signedOut|-');

    await act(() => session.login('anna@example.ch', 'geheim-genug'));

    expect(screen.getByText('signedIn|Turnverein A')).toBeTruthy();
    expect(getCredentials()).toEqual({ token: 'tok-1', clubId: 'club-a' });
    expect(JSON.parse(String(calls[0].init.body))).toEqual({ email: 'anna@example.ch', password: 'geheim-genug' });
  });

  it('asks for a club when there are several, and remembers the choice', async () => {
    mockFetch({ 'POST /api/auth/login': { body: { token: 'tok-2', user: me([clubA, clubB]) } } });
    await render(
      <SessionProvider>
        <Probe />
      </SessionProvider>,
    );
    await screen.findByText('signedOut|-');

    await act(() => session.login('anna@example.ch', 'geheim-genug'));
    expect(screen.getByText('signedIn|-')).toBeTruthy();

    await act(() => session.selectClub('club-b'));
    expect(screen.getByText('signedIn|Tanzclub B')).toBeTruthy();
    expect(session.roles).toEqual(['TRAINER']);
    expect(await AsyncStorage.getItem('clubnesh.activeClub')).toBe('club-b');

    await act(() => session.switchClub());
    expect(screen.getByText('signedIn|-')).toBeTruthy();
  });

  it('logs out on the server and forgets token and club', async () => {
    const { calls } = mockFetch({
      'POST /api/auth/login': { body: { token: 'tok-3', user: me([clubA]) } },
      'POST /api/auth/logout': { status: 200 },
    });
    await render(
      <SessionProvider>
        <Probe />
      </SessionProvider>,
    );
    await screen.findByText('signedOut|-');
    await act(() => session.login('anna@example.ch', 'geheim-genug'));

    await act(() => session.logout());

    await waitFor(() => expect(screen.getByText('signedOut|-')).toBeTruthy());
    expect(calls.map((c) => `${c.method} ${c.path}`)).toContain('POST /api/auth/logout');
    expect(getCredentials()).toEqual({ token: null, clubId: null });
  });
});
