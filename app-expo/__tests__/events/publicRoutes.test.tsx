import { Text } from 'react-native';
import { renderRouter, screen } from 'expo-router/testing-library';

import RootLayout from '@/app/_layout';
import PublicEventRoute from '@/app/e/[token]';
import PersonalSignupRoute from '@/app/e/signup/[token]';

import { mockFetch } from '../support/fetch';
import { testSession } from '../support/session';

// The root layout with a signed-out session instead of the stored one.
jest.mock('@/auth/session', () => {
  const actual = jest.requireActual('@/auth/session');
  const { testSession: session } = jest.requireActual('../support/session');
  return {
    ...actual,
    SessionProvider: ({ children }: { children: React.ReactNode }) => (
      <actual.SessionTestProvider value={session({ status: 'signedOut', me: null, club: null })}>{children}</actual.SessionTestProvider>
    ),
  };
});

const routes = {
  _layout: RootLayout,
  login: () => <Text>Anmeldeseite</Text>,
  'forgot-password': () => <Text>Passwort vergessen</Text>,
  'select-club': () => <Text>Vereinswahl</Text>,
  'token/[token]': () => <Text>Token</Text>,
  '(app)/index': () => <Text>App</Text>,
  'e/[token]': PublicEventRoute,
  'e/signup/[token]': PersonalSignupRoute,
};

describe('Public event routes', () => {
  void testSession;

  it('open the event page without session and stay there', async () => {
    mockFetch({
      'GET /api/public/events/tok': {
        body: {
          clubName: 'Tanzverein Muster', hasLogo: false, title: 'Sommerfest', description: null, location: null,
          startsAt: '2027-06-19T12:00:00Z', endsAt: '2027-06-19T22:00:00Z', signupDeadline: null, status: 'PUBLISHED',
          acceptsSignups: true, retentionDays: 90, shifts: [],
        },
      },
    });
    const router = await renderRouter(routes, { initialUrl: '/e/tok' });

    expect(await screen.findByText('Sommerfest')).toBeTruthy();
    expect(screen.queryByText('Anmeldeseite')).toBeNull();
    expect(router.getPathname()).toBe('/e/tok');
  });

  it('open the personal link without session', async () => {
    mockFetch({
      'GET /api/public/signups/ptok': {
        body: {
          clubName: 'Tanzverein Muster', hasLogo: false, title: 'Sommerfest', location: null, startsAt: '2027-06-19T12:00:00Z',
          endsAt: '2027-06-19T22:00:00Z', status: 'PUBLISHED', firstName: 'Lea', lastName: 'Helfer', canWithdraw: true, shifts: [],
        },
      },
    });
    const router = await renderRouter(routes, { initialUrl: '/e/signup/ptok' });

    expect(await screen.findByText('Eingetragen als Lea Helfer')).toBeTruthy();
    expect(screen.queryByText('Anmeldeseite')).toBeNull();
    expect(router.getPathname()).toBe('/e/signup/ptok');
  });

  it('still sends other routes without session to the login', async () => {
    const router = await renderRouter(routes, { initialUrl: '/' });
    expect(await screen.findByText('Anmeldeseite')).toBeTruthy();
    expect(router.getPathname()).toBe('/login');
  });
});
