import { Text } from 'react-native';
import type { ReactNode } from 'react';
import { router } from 'expo-router';
import { act, renderRouter, screen, waitFor } from 'expo-router/testing-library';

import { setCredentials } from '@/api/client';
import ClubLayout from '@/app/(app)/club/_layout';
import { ClubLogoProvider } from '@/features/club/ClubLogoProvider';

import { mockFetch } from '../support/fetch';
import { mockObjectUrls } from '../support/objectUrl';
import { runAsWeb } from '../support/platform';
import { testSession, withSession } from '../support/session';

const page = (name: string) => () => <Text>{name}</Text>;
const SessionWrapper = withSession(testSession({}, ['TREASURER']));

function Wrapper({ children }: { children: ReactNode }) {
  return (
    <SessionWrapper>
      <ClubLogoProvider>{children}</ClubLogoProvider>
    </SessionWrapper>
  );
}

/** The club tab's stack (overview titled "Verein", subpage titled "Protokoll"), optionally opened at the subpage. */
async function renderClubStack({ subpage = false } = {}) {
  setCredentials({ token: 'token-1', clubId: 'club-a' });
  await renderRouter(
    {
      'club/_layout': ClubLayout,
      'club/index': page('Inhalt Übersicht'),
      'club/audit': page('Inhalt Unterseite'),
    },
    { initialUrl: '/club', wrapper: Wrapper },
  );
  expect(await screen.findByText('Inhalt Übersicht')).toBeTruthy();
  if (subpage) {
    await act(() => router.push('/club/audit'));
    expect(await screen.findByText('Inhalt Unterseite')).toBeTruthy();
  }
}

describe('ClubNesh logo in the stack headers of the tabs', () => {
  it('is shown on the overview of a tab', async () => {
    await renderClubStack();

    expect(screen.getByTestId('header-brand')).toBeTruthy();
  });

  it('is shown on a subpage opened from the overview', async () => {
    await renderClubStack({ subpage: true });

    expect(screen.getByTestId('header-brand')).toBeTruthy();
  });

  it('comes without the club logo in the apps', async () => {
    const { calls } = mockFetch({ 'GET /api/club/logo': { body: 'png' } });
    await renderClubStack();

    expect(screen.queryByTestId('club-page-logo')).toBeNull();
    expect(calls).toHaveLength(0);
  });
});

describe('club logo left of the page title on the web', () => {
  runAsWeb();
  mockObjectUrls();

  it('is shown on the overview of a tab, without the club name', async () => {
    mockFetch({ 'GET /api/club/logo': { body: 'png' } });
    await renderClubStack();

    expect(await screen.findByLabelText('Logo von Turnverein A')).toBeTruthy();
    expect(screen.getByText('Verein')).toBeTruthy();
    expect(screen.queryByText('Turnverein A')).toBeNull();
    expect(screen.getByTestId('header-brand')).toBeTruthy();
  });

  it('is shown on a subpage', async () => {
    mockFetch({ 'GET /api/club/logo': { body: 'png' } });
    await renderClubStack({ subpage: true });

    expect(await screen.findByLabelText('Logo von Turnverein A')).toBeTruthy();
    expect(screen.getByText('Protokoll')).toBeTruthy();
    expect(screen.queryByText('Turnverein A')).toBeNull();
  });

  it('leaves only the page title when the club has no logo', async () => {
    const { calls } = mockFetch({ 'GET /api/club/logo': { status: 404 } });
    await renderClubStack();

    await waitFor(() => expect(calls).toHaveLength(1));
    expect(screen.getByText('Verein')).toBeTruthy();
    expect(screen.queryByTestId('club-page-logo')).toBeNull();
  });
});
