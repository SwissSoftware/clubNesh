import { render, screen, waitFor } from '@testing-library/react-native';

import { setCredentials } from '@/api/client';
import { ClubHeaderTitle } from '@/features/club/ClubHeaderTitle';
import { ClubLogoProvider } from '@/features/club/ClubLogoProvider';

import { mockFetch } from '../support/fetch';
import { mockObjectUrls } from '../support/objectUrl';
import { runAsWeb } from '../support/platform';
import { testSession, withSession } from '../support/session';

async function renderTitle(roles: Parameters<typeof testSession>[1] = ['TREASURER']) {
  setCredentials({ token: 'token-1', clubId: 'club-a' });
  return render(
    <ClubLogoProvider>
      <ClubHeaderTitle />
    </ClubLogoProvider>,
    { wrapper: withSession(testSession({}, roles)) },
  );
}

describe('start page header on the web', () => {
  runAsWeb();
  mockObjectUrls();

  it('shows the club logo and the name, without the ClubNesh mark', async () => {
    mockFetch({ 'GET /api/club/logo': { body: 'png' } });
    await renderTitle();

    expect(await screen.findByLabelText('Logo von Turnverein A')).toBeTruthy();
    expect(screen.getByText('Turnverein A')).toBeTruthy();
    expect(screen.queryByLabelText('ClubNesh')).toBeNull();
    expect(JSON.stringify(screen.toJSON())).not.toContain('clubnesh-mark');
  });

  it('shows only the name when the club has no logo', async () => {
    const { calls } = mockFetch({ 'GET /api/club/logo': { status: 404 } });
    await renderTitle();

    await waitFor(() => expect(calls).toHaveLength(1));
    expect(screen.getByText('Turnverein A')).toBeTruthy();
    expect(screen.queryByTestId('club-header-logo')).toBeNull();
    expect(screen.queryByLabelText('ClubNesh')).toBeNull();
    expect(JSON.stringify(screen.toJSON())).not.toContain('clubnesh-mark');
  });
});
