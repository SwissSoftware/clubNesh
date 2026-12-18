import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';

import { MemberListScreen } from '@/features/members/MemberListScreen';

import { mockFetch } from '../support/fetch';
import { testSession, withSession } from '../support/session';

jest.mock('expo-router', () => ({
  router: { push: jest.fn(), replace: jest.fn(), back: jest.fn() },
  useLocalSearchParams: () => ({}),
}));
jest.mock('@/api/files', () => ({ downloadFile: jest.fn().mockResolvedValue(undefined), appendPickedFile: jest.fn() }));

const router = jest.requireMock<{ router: { push: jest.Mock } }>('expo-router').router;
const files = jest.requireMock<{ downloadFile: jest.Mock }>('@/api/files');

const row = (id: string, firstName: string, lastName: string) => ({
  id, number: 1, displayName: `${firstName} ${lastName}`, firstName, lastName, company: null, status: 'ACTIVE',
  birthDate: '2015-04-03', email: null, phoneMobile: null, postalCode: '4500', city: 'Solothurn', groups: 'Kinder', householdId: null,
});

describe('member list', () => {
  it('searches by name and opens a member', async () => {
    const { fetchMock } = mockFetch({
      'GET /api/members': () => ({ body: [row('m-1', 'Lea', 'Müller'), row('m-2', 'Tim', 'Beispiel')] }),
      'GET /api/groups': { body: [] },
      'GET /api/functions': { body: [] },
      'GET /api/custom-fields': { body: [] },
    });
    await render(<MemberListScreen />, { wrapper: withSession(testSession()) });
    expect(await screen.findByText('Tim Beispiel')).toBeTruthy();

    fetchMock.mockClear();
    await fireEvent.changeText(screen.getByTestId('member-search'), 'mül');
    await waitFor(() =>
      expect(fetchMock.mock.calls.map(([url]) => String(url))).toContainEqual(expect.stringContaining('/api/members?q=m%C3%BCl')),
    );

    await fireEvent.press(screen.getByText('Lea Müller'));
    expect(router.push).toHaveBeenCalledWith('/members/m-1');
  });

  it('exports the current filter as CSV', async () => {
    mockFetch({
      'GET /api/members': { body: [] },
      'GET /api/groups': { body: [{ id: 'g-1', name: 'Deciji Ansambl', archivedAt: null }] },
      'GET /api/functions': { body: [] },
      'GET /api/custom-fields': { body: [] },
    });
    await render(<MemberListScreen />, { wrapper: withSession(testSession({}, ['TREASURER'])) });
    expect(await screen.findByText('Keine Mitglieder gefunden.')).toBeTruthy();
    expect(screen.queryByTestId('member-new')).toBeNull();

    await fireEvent.press(screen.getByText('Filter'));
    await fireEvent.press(await screen.findByText('Deciji Ansambl'));
    await fireEvent.press(screen.getByTestId('member-export'));

    await waitFor(() => expect(files.downloadFile).toHaveBeenCalled());
    const [path, , query] = files.downloadFile.mock.calls[0];
    expect(path).toBe('/api/members/export');
    expect(query).toMatchObject({ groupId: 'g-1' });
  });
});
