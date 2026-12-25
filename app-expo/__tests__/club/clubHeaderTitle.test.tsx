import { render, screen, waitFor } from '@testing-library/react-native';

import { setCredentials } from '@/api/client';
import { ClubHeaderTitle } from '@/features/club/ClubHeaderTitle';
import { ClubLogoProvider } from '@/features/club/ClubLogoProvider';

import { mockFetch } from '../support/fetch';
import { mockObjectUrls } from '../support/objectUrl';
import { runAsWeb } from '../support/platform';
import { testSession, withSession } from '../support/session';
import { setWindowWidth, withWindowWidth } from '../support/window';

const LONG = 'Turn- und Sportverein Musterhausen';

async function renderTitle(name = 'Turnverein A') {
  setCredentials({ token: 'token-1', clubId: 'club-a' });
  const session = testSession({}, ['TREASURER']);
  return render(
    <ClubLogoProvider>
      <ClubHeaderTitle />
    </ClubLogoProvider>,
    { wrapper: withSession({ ...session, club: { ...session.club!, name } }) },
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

describe('long club name in the start page header on the web', () => {
  runAsWeb();
  mockObjectUrls();
  withWindowWidth();

  async function renderWithLogo(name: string, width: number) {
    setWindowWidth(width);
    mockFetch({ 'GET /api/club/logo': { body: 'png' } });
    await renderTitle(name);
    expect(await screen.findByTestId('club-header-logo')).toHaveStyle({ flexShrink: 0 });
    return screen.getByText(name);
  }

  it('keeps a short name at the normal size on one line on a phone', async () => {
    const title = await renderWithLogo('TV Alpha', 375);
    expect(title).toHaveStyle({ fontSize: 17 });
    expect(title.props.numberOfLines).toBe(1);
  });

  it('shows a long name smaller on at most two lines on a phone', async () => {
    const title = await renderWithLogo(LONG, 375);
    expect(title).toHaveStyle({ fontSize: 13, flexShrink: 1 });
    expect(title.props.numberOfLines).toBe(2);
  });

  it('keeps a long name at the normal size on one line on a large screen', async () => {
    const title = await renderWithLogo(LONG, 1280);
    expect(title).toHaveStyle({ fontSize: 17 });
    expect(title.props.numberOfLines).toBe(1);
  });

  it('cuts an extremely long name after two lines of the smallest size', async () => {
    const title = await renderWithLogo(LONG.repeat(5), 375);
    expect(title).toHaveStyle({ fontSize: 13, flexShrink: 1 });
    expect(title.props.numberOfLines).toBe(2);
  });
});

describe('start page header in the apps', () => {
  it('shows the club name as heading, without loading the club logo', async () => {
    const { calls } = mockFetch({ 'GET /api/club/logo': { body: 'png' } });
    await renderTitle();

    expect(screen.getByRole('heading', { name: 'Turnverein A' })).toBeTruthy();
    expect(screen.queryByTestId('club-header-logo')).toBeNull();
    expect(calls).toHaveLength(0);
  });
});
