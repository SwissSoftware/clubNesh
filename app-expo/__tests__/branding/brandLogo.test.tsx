import { render, screen } from '@testing-library/react-native';

import LoginScreen from '@/app/login';
import SelectClubScreen from '@/app/select-club';

import { runAsWeb } from '../support/platform';
import { testSession, withSession } from '../support/session';

jest.mock('expo-router', () => {
  const { Text } = jest.requireActual('react-native');
  return { Link: ({ children }: { children: string }) => <Text>{children}</Text> };
});

describe('ClubNesh logo on the web', () => {
  runAsWeb();

  it('shows the logo above the login form', async () => {
    await render(<LoginScreen />, { wrapper: withSession(testSession({ status: 'signedOut' })) });

    expect(screen.getByLabelText('ClubNesh')).toBeTruthy();
    expect(screen.queryByText('ClubNesh')).toBeNull();
  });

  it('shows the logo above the club selection', async () => {
    await render(<SelectClubScreen />, { wrapper: withSession(testSession({ club: null })) });

    expect(screen.getByLabelText('ClubNesh')).toBeTruthy();
  });
});

describe('ClubNesh logo on phones', () => {
  it('keeps the text heading on the login', async () => {
    await render(<LoginScreen />, { wrapper: withSession(testSession({ status: 'signedOut' })) });

    expect(screen.getByText('ClubNesh')).toBeTruthy();
    expect(screen.queryByLabelText('ClubNesh')).toBeNull();
  });
});
