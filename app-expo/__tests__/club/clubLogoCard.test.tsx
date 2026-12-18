import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';
import * as DocumentPicker from 'expo-document-picker';

import { setCredentials } from '@/api/client';
import { appendPickedFile } from '@/api/files';
import type { Role } from '@/auth/types';
import { ClubLogoCard } from '@/features/club/ClubLogoCard';
import { ClubLogoProvider } from '@/features/club/ClubLogoProvider';

import { mockFetch, type Reply } from '../support/fetch';
import { mockObjectUrls } from '../support/objectUrl';
import { runAsWeb } from '../support/platform';
import { testSession, withSession } from '../support/session';

jest.mock('expo-document-picker', () => ({ getDocumentAsync: jest.fn() }));
jest.mock('@/api/files', () => ({
  appendPickedFile: jest.fn((form: FormData, field: string, asset: { name: string }) => form.append(field, asset.name)),
}));

const pick = DocumentPicker.getDocumentAsync as jest.Mock;
const KB = 1024;

function picks(name: string, mimeType: string, size: number) {
  pick.mockResolvedValueOnce({ canceled: false, assets: [{ uri: `blob:${name}`, name, mimeType, size }] });
}

/** Logo endpoint with state: GET answers 404 until a logo is stored. */
function logoServer(initial: boolean, putReply?: Reply) {
  let stored = initial;
  return mockFetch({
    'GET /api/club/logo': () => (stored ? { body: 'png' } : { status: 404 }),
    'PUT /api/club/logo': () => {
      if (putReply) return putReply;
      stored = true;
      return {};
    },
    'DELETE /api/club/logo': () => {
      stored = false;
      return {};
    },
  });
}

async function renderCard(roles: Role[] = ['ADMIN']) {
  setCredentials({ token: 'token-1', clubId: 'club-a' });
  return render(
    <ClubLogoProvider>
      <ClubLogoCard />
    </ClubLogoProvider>,
    { wrapper: withSession(testSession({}, roles)) },
  );
}

describe('club logo card on the web', () => {
  runAsWeb();
  const urls = mockObjectUrls();
  beforeEach(() => jest.clearAllMocks());

  it('offers upload, replace and remove to the admin', async () => {
    logoServer(true);
    await renderCard(['ADMIN']);

    expect(await screen.findByLabelText('Logo von Turnverein A')).toBeTruthy();
    expect(screen.getByText('Logo ersetzen')).toBeTruthy();
    expect(screen.getByText('Logo entfernen')).toBeTruthy();
  });

  it.each<Role[]>([['TRAINER'], ['TREASURER']])('shows %s only the logo', async (role) => {
    logoServer(true);
    await renderCard([role]);

    expect(await screen.findByLabelText('Logo von Turnverein A')).toBeTruthy();
    expect(screen.queryByTestId('club-logo-upload')).toBeNull();
    expect(screen.queryByTestId('club-logo-remove')).toBeNull();
  });

  it('uploads the first logo as multipart PUT and shows it', async () => {
    const { calls } = logoServer(false);
    await renderCard();
    await waitFor(() => expect(calls).toHaveLength(1));
    expect(screen.getByText('Logo hochladen')).toBeTruthy();
    expect(screen.queryByTestId('club-logo')).toBeNull();

    picks('logo.png', 'image/png', 300 * KB);
    await fireEvent.press(screen.getByTestId('club-logo-upload'));

    expect(await screen.findByText('Logo gespeichert.')).toBeTruthy();
    expect(screen.getByLabelText('Logo von Turnverein A')).toBeTruthy();
    expect(pick).toHaveBeenCalledWith({ type: ['image/png', 'image/jpeg'] });
    const put = calls.find((c) => c.method === 'PUT')!;
    expect(put.path).toBe('/api/club/logo');
    expect(put.init.body).toBeInstanceOf(FormData);
    expect(appendPickedFile).toHaveBeenCalledWith(expect.any(FormData), 'file', expect.objectContaining({ name: 'logo.png' }));
  });

  it('replaces the logo and shows the new one', async () => {
    const { calls } = logoServer(true);
    await renderCard();
    await waitFor(() => expect(screen.getByTestId('club-logo').props.source).toEqual({ uri: 'blob:1' }));

    picks('neu.jpg', 'image/jpeg', 500 * KB);
    await fireEvent.press(screen.getByTestId('club-logo-upload'));

    expect(await screen.findByText('Logo gespeichert.')).toBeTruthy();
    expect(screen.getByTestId('club-logo').props.source).toEqual({ uri: 'blob:2' });
    expect(urls.revoked).toContain('blob:1');
    expect(calls.filter((c) => c.method === 'PUT')).toHaveLength(1);
  });

  it('rejects a file over 2 MB without sending it', async () => {
    const { calls } = logoServer(true);
    await renderCard();
    await screen.findByTestId('club-logo');

    picks('gross.png', 'image/png', 3 * KB * KB);
    await fireEvent.press(screen.getByTestId('club-logo-upload'));

    expect(await screen.findByText('Das Logo darf höchstens 2 MB gross sein.')).toBeTruthy();
    expect(calls.some((c) => c.method === 'PUT')).toBe(false);
    expect(screen.getByTestId('club-logo')).toBeTruthy();
  });

  it.each([
    ['bild.gif', 'image/gif'],
    ['dokument.pdf', 'application/pdf'],
  ])('rejects %s without sending it', async (name, mimeType) => {
    const { calls } = logoServer(false);
    await renderCard();
    await waitFor(() => expect(calls).toHaveLength(1));

    picks(name, mimeType, 10 * KB);
    await fireEvent.press(screen.getByTestId('club-logo-upload'));

    expect(await screen.findByText('Das Logo muss ein PNG- oder JPG-Bild sein.')).toBeTruthy();
    expect(calls.some((c) => c.method === 'PUT')).toBe(false);
  });

  it('shows the server message when the content does not match the extension', async () => {
    const { calls } = logoServer(true, {
      status: 400,
      body: { status: 400, detail: 'Eingaben prüfen.', errors: { logo: 'Das Logo muss ein PNG- oder JPG-Bild sein.' } },
    });
    await renderCard();
    await screen.findByTestId('club-logo');

    picks('text.png', 'image/png', 2 * KB);
    await fireEvent.press(screen.getByTestId('club-logo-upload'));

    expect(await screen.findByText('Das Logo muss ein PNG- oder JPG-Bild sein.')).toBeTruthy();
    expect(calls.some((c) => c.method === 'PUT')).toBe(true);
    expect(screen.getByTestId('club-logo').props.source).toEqual({ uri: 'blob:1' });
  });

  it('removes the logo after confirming', async () => {
    const { calls } = logoServer(true);
    await renderCard();
    await screen.findByTestId('club-logo');

    await fireEvent.press(screen.getByTestId('club-logo-remove'));
    await fireEvent.press(await screen.findByTestId('confirm-ok'));

    expect(await screen.findByText('Logo entfernt.')).toBeTruthy();
    expect(calls.some((c) => c.method === 'DELETE' && c.path === '/api/club/logo')).toBe(true);
    expect(screen.queryByTestId('club-logo')).toBeNull();
    expect(screen.getByText('Turnverein A')).toBeTruthy();
  });

  it('keeps the logo when removing is cancelled', async () => {
    const { calls } = logoServer(true);
    await renderCard();
    await screen.findByTestId('club-logo');

    await fireEvent.press(screen.getByTestId('club-logo-remove'));
    await fireEvent.press(await screen.findByText('Abbrechen'));

    expect(calls.some((c) => c.method === 'DELETE')).toBe(false);
    expect(screen.getByTestId('club-logo')).toBeTruthy();
  });
});

describe('club logo card on phones', () => {
  it('is not shown', async () => {
    const { calls } = logoServer(true);
    await renderCard();

    expect(screen.queryByTestId('club-logo-card')).toBeNull();
    expect(calls).toHaveLength(0);
  });
});
