import { Text } from 'react-native';
import { renderRouter, screen } from 'expo-router/testing-library';

import RootLayout from '@/app/_layout';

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

describe('Pages without login', () => {
  it('keep their header without the ClubNesh logo', async () => {
    await renderRouter(
      {
        _layout: RootLayout,
        login: () => <Text>Anmeldeseite</Text>,
        'forgot-password': () => <Text>Inhalt Passwort vergessen</Text>,
        '(app)/index': () => <Text>App</Text>,
      },
      { initialUrl: '/forgot-password' },
    );

    expect(await screen.findByText('Inhalt Passwort vergessen')).toBeTruthy();
    expect(screen.queryByTestId('header-brand')).toBeNull();
  });
});
