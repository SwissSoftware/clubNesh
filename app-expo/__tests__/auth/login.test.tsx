import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';

import { ApiError } from '@/api/client';
import LoginScreen from '@/app/login';

import { testSession, withSession } from '../support/session';

jest.mock('expo-router', () => {
  const { Text } = jest.requireActual('react-native');
  return { Link: ({ children }: { children: string }) => <Text>{children}</Text> };
});

describe('LoginScreen', () => {
  it('asks for both fields before calling the server', async () => {
    const session = testSession({ status: 'signedOut' });
    await render(<LoginScreen />, { wrapper: withSession(session) });

    await fireEvent.press(screen.getByTestId('login-submit'));

    expect(await screen.findByText('E-Mail und Passwort eingeben.')).toBeTruthy();
    expect(session.login).not.toHaveBeenCalled();
  });

  it('signs in with the trimmed e-mail', async () => {
    const session = testSession({ status: 'signedOut' });
    await render(<LoginScreen />, { wrapper: withSession(session) });

    await fireEvent.changeText(screen.getByLabelText('E-Mail'), '  anna@example.ch ');
    await fireEvent.changeText(screen.getByLabelText('Passwort'), 'geheim-genug');
    await fireEvent.press(screen.getByTestId('login-submit'));

    await waitFor(() => expect(session.login).toHaveBeenCalledWith('anna@example.ch', 'geheim-genug'));
  });

  it('shows the server message on wrong credentials', async () => {
    const login = jest.fn().mockRejectedValue(new ApiError(401, 'E-Mail oder Passwort ist falsch.'));
    await render(<LoginScreen />, { wrapper: withSession(testSession({ status: 'signedOut', login })) });

    await fireEvent.changeText(screen.getByLabelText('E-Mail'), 'anna@example.ch');
    await fireEvent.changeText(screen.getByLabelText('Passwort'), 'falsch-falsch');
    await fireEvent.press(screen.getByTestId('login-submit'));

    expect(await screen.findByText('E-Mail oder Passwort ist falsch.')).toBeTruthy();
  });

  it('explains a missing network', async () => {
    const login = jest.fn().mockRejectedValue(new ApiError(0, ''));
    await render(<LoginScreen />, { wrapper: withSession(testSession({ status: 'signedOut', login })) });

    await fireEvent.changeText(screen.getByLabelText('E-Mail'), 'anna@example.ch');
    await fireEvent.changeText(screen.getByLabelText('Passwort'), 'geheim-genug');
    await fireEvent.press(screen.getByTestId('login-submit'));

    expect(await screen.findByText(/Keine Verbindung zum Server/)).toBeTruthy();
  });
});
