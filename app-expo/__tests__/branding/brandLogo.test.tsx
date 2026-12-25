import { render, screen } from '@testing-library/react-native';

import LoginScreen from '@/app/login';
import SelectClubScreen from '@/app/select-club';

import { runAsWeb } from '../support/platform';
import { testSession, withSession } from '../support/session';
import { setWindowWidth, withWindowWidth } from '../support/window';

jest.mock('expo-router', () => {
  const { Text } = jest.requireActual('react-native');
  return { Link: ({ children }: { children: string }) => <Text>{children}</Text> };
});

describe('ClubNesh logo on the web', () => {
  runAsWeb();
  withWindowWidth();

  it('shows the logo above the login form', async () => {
    await render(<LoginScreen />, { wrapper: withSession(testSession({ status: 'signedOut' })) });

    expect(screen.getByLabelText('ClubNesh')).toBeTruthy();
    expect(screen.queryByText('ClubNesh')).toBeNull();
  });

  it('keeps the lettering above the login form on small screens', async () => {
    setWindowWidth(375);
    await render(<LoginScreen />, { wrapper: withSession(testSession({ status: 'signedOut' })) });

    const logo = screen.getByLabelText('ClubNesh');
    expect(JSON.stringify(logo.props.source)).toContain('clubnesh-logo.png');
    expect(logo).toHaveStyle({ width: 192, height: 48 });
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
