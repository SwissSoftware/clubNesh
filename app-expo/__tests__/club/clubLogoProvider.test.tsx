import { render, screen, waitFor } from '@testing-library/react-native';
import { Text } from 'react-native';

import { setCredentials } from '@/api/client';
import { SessionTestProvider, type Session } from '@/auth/session';
import type { ClubAccess } from '@/auth/types';
import { ClubLogoProvider, useClubLogo } from '@/features/club/ClubLogoProvider';

import { mockFetch } from '../support/fetch';
import { mockObjectUrls } from '../support/objectUrl';
import { runAsWeb } from '../support/platform';
import { testSession, withSession } from '../support/session';

function Probe() {
  const { uri } = useClubLogo();
  return <Text testID="uri">{uri ?? 'none'}</Text>;
}

const clubB: ClubAccess = { id: 'club-b', code: 'tvb', name: 'Tanzclub B', roles: ['TRAINER'] };

function renderProvider(session = testSession()) {
  setCredentials({ token: 'token-1', clubId: session.club?.id ?? null });
  return render(
    <ClubLogoProvider>
      <Probe />
    </ClubLogoProvider>,
    { wrapper: withSession(session) },
  );
}

describe('ClubLogoProvider on the web', () => {
  runAsWeb();
  const urls = mockObjectUrls();

  it('shows the logo as a blob URL loaded with the session headers', async () => {
    const { calls } = mockFetch({ 'GET /api/club/logo': { body: 'png' } });
    await renderProvider();

    await waitFor(() => expect(screen.getByTestId('uri')).toHaveTextContent('blob:1'));
    const headers = calls[0].init.headers as Record<string, string>;
    expect(headers.Authorization).toBe('Bearer token-1');
    expect(headers['X-Club-Id']).toBe('club-a');
  });

  it('shows no logo and no error when the club has none (404)', async () => {
    const { calls } = mockFetch({ 'GET /api/club/logo': { status: 404 } });
    await renderProvider();

    await waitFor(() => expect(calls).toHaveLength(1));
    expect(screen.getByTestId('uri')).toHaveTextContent('none');
    expect(urls.created).toHaveLength(0);
  });

  it('shows no logo when the server cannot be reached', async () => {
    global.fetch = jest.fn().mockRejectedValue(new TypeError('offline')) as unknown as typeof fetch;
    await renderProvider();

    await waitFor(() => expect(global.fetch).toHaveBeenCalled());
    expect(screen.getByTestId('uri')).toHaveTextContent('none');
  });

  it('releases the old logo and loads the new club on a club switch', async () => {
    const { calls } = mockFetch({
      'GET /api/club/logo': (init) =>
        (init.headers as Record<string, string>)['X-Club-Id'] === 'club-a' ? { body: 'png' } : { status: 404 },
    });
    setCredentials({ token: 'token-1', clubId: 'club-a' });
    const tree = (session: Session) => (
      <SessionTestProvider value={session}>
        <ClubLogoProvider>
          <Probe />
        </ClubLogoProvider>
      </SessionTestProvider>
    );
    const view = await render(tree(testSession()));
    await waitFor(() => expect(screen.getByTestId('uri')).toHaveTextContent('blob:1'));

    setCredentials({ token: 'token-1', clubId: clubB.id });
    await view.rerender(tree(testSession({ club: clubB }, ['TRAINER'])));

    expect(urls.revoked).toContain('blob:1');
    expect(screen.getByTestId('uri')).toHaveTextContent('none');
    await waitFor(() => expect(calls).toHaveLength(2));
    expect((calls[1].init.headers as Record<string, string>)['X-Club-Id']).toBe('club-b');
    expect(screen.getByTestId('uri')).toHaveTextContent('none');
  });

  it('releases the logo on unmount', async () => {
    mockFetch({ 'GET /api/club/logo': { body: 'png' } });
    const view = await renderProvider();
    await waitFor(() => expect(screen.getByTestId('uri')).toHaveTextContent('blob:1'));

    await view.unmount();

    expect(urls.revoked).toEqual(['blob:1']);
  });
});

describe('ClubLogoProvider on phones', () => {
  it('loads nothing', async () => {
    const { calls } = mockFetch({ 'GET /api/club/logo': { body: 'png' } });
    await renderProvider();

    expect(screen.getByTestId('uri')).toHaveTextContent('none');
    expect(calls).toHaveLength(0);
  });
});
