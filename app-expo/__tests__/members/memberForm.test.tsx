import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';

import { emptyMember, type MemberData } from '@/features/members/api';
import { MemberDetailScreen } from '@/features/members/MemberDetailScreen';

import { mockFetch } from '../support/fetch';
import { testSession, withSession } from '../support/session';

jest.mock('expo-router', () => ({
  router: { push: jest.fn(), replace: jest.fn(), back: jest.fn() },
  useLocalSearchParams: () => ({}),
  Stack: { Screen: () => null },
}));

const shoeSize = { id: 'cf-1', name: 'Schuhgrösse', type: 'NUMBER', options: [], position: 1 };

const mother: MemberData = { ...emptyMember(), id: 'm-mother', number: 7, displayName: 'Ana Muster', firstName: 'Ana', lastName: 'Muster' };

const child: MemberData = {
  ...emptyMember(),
  id: 'm-child',
  number: 12,
  displayName: 'Lea Muster',
  firstName: 'Lea',
  lastName: 'Muster',
  birthDate: '2015-04-03',
  email: 'lea@example.ch',
  guardians: [
    { relation: 'Mutter', linkedMemberId: 'm-mother', name: 'Ana Muster', email: 'ana@example.ch', phone: null, street: null, postalCode: null, city: null },
  ],
  customFields: { Schuhgrösse: '38' },
  groups: [{ groupId: 'g-1', group: 'Kinder', function: null, leader: false, validFrom: '2024-01-01', validTo: null }],
};

const mockRouter = jest.requireMock<{ router: { replace: jest.Mock } }>('expo-router').router;

beforeEach(() => jest.clearAllMocks());

describe('member form', () => {
  it('rejects a member with neither last name nor company and marks both fields', async () => {
    const { calls } = mockFetch({ 'GET /api/custom-fields': { body: [] } });
    await render(<MemberDetailScreen id="new" />, { wrapper: withSession(testSession()) });

    await fireEvent.changeText(await screen.findByLabelText('Vorname'), 'Lea');
    await fireEvent.press(screen.getByTestId('member-save'));

    expect(await screen.findAllByText('Nachname oder Firma angeben.')).toHaveLength(2);
    expect(calls.filter((c) => c.method === 'POST')).toHaveLength(0);
  });

  it('shows the server field errors next to the fields', async () => {
    mockFetch({
      'GET /api/custom-fields': { body: [] },
      'POST /api/members': { status: 400, body: { detail: 'Eingaben prüfen.', errors: { email: 'Ungültige E-Mail-Adresse.' } } },
    });
    await render(<MemberDetailScreen id="new" />, { wrapper: withSession(testSession()) });

    await fireEvent.changeText(await screen.findByLabelText('Firma'), 'Gasthof Muster');
    await fireEvent.changeText(screen.getByTestId('field-email'), 'kein-at');
    await fireEvent.press(screen.getByTestId('member-save'));

    expect(await screen.findByText('Ungültige E-Mail-Adresse.')).toBeTruthy();
    expect(screen.getByText('Eingaben prüfen.')).toBeTruthy();
  });

  it('sends guardians and custom fields when creating a member', async () => {
    const { calls } = mockFetch({
      'GET /api/custom-fields': { body: [shoeSize] },
      'POST /api/members': (init) => ({ status: 201, body: { ...JSON.parse(String(init.body)), id: 'm-new', number: 13 } }),
    });
    await render(<MemberDetailScreen id="new" />, { wrapper: withSession(testSession()) });

    await fireEvent.changeText(await screen.findByLabelText('Vorname'), 'Lea');
    await fireEvent.changeText(screen.getByLabelText('Nachname'), 'Muster');
    await fireEvent.changeText(screen.getByLabelText('Geburtsdatum'), '03.04.2015');
    await fireEvent.press(screen.getByText('Post'));
    await fireEvent(screen.getByTestId('field-neverRemind'), 'valueChange', true);
    await fireEvent.press(screen.getByTestId('guardian-add'));
    await fireEvent.changeText(screen.getByLabelText('Beziehung 1'), 'Vater');
    await fireEvent.changeText(screen.getByLabelText('Name 1'), 'Marko Muster');
    await fireEvent.changeText(screen.getByLabelText('Telefon 1'), '079 000 00 00');
    await fireEvent.changeText(screen.getByLabelText('Schuhgrösse'), '38');
    await fireEvent.press(screen.getByTestId('member-save'));

    await waitFor(() => expect(mockRouter.replace).toHaveBeenCalledWith('/members/m-new'));
    const post = calls.find((c) => c.method === 'POST' && c.path === '/api/members')!;
    const body = JSON.parse(String(post.init.body));
    expect(body).toMatchObject({
      firstName: 'Lea',
      lastName: 'Muster',
      company: null,
      birthDate: '2015-04-03',
      status: 'ACTIVE',
      shipping: 'POST',
      neverRemind: true,
      guardians: [
        { relation: 'Vater', linkedMemberId: null, name: 'Marko Muster', phone: '079 000 00 00', email: null },
      ],
      customFields: { Schuhgrösse: '38' },
    });
  });

  it('links a guardian who is a member and sends only the link', async () => {
    const { calls } = mockFetch({
      'GET /api/custom-fields': { body: [] },
      'GET /api/members': { body: [{ ...mother, status: 'ACTIVE', groups: null, householdId: null }] },
      'PUT /api/members/m-child': (init) => ({ body: JSON.parse(String(init.body)) }),
      'GET /api/members/m-child': { body: { ...child, guardians: [], customFields: {} } },
    });
    await render(<MemberDetailScreen id="m-child" />, { wrapper: withSession(testSession()) });

    await fireEvent.press(await screen.findByTestId('guardian-add'));
    await fireEvent.changeText(screen.getByLabelText('Beziehung 1'), 'Mutter');
    await fireEvent.changeText(screen.getByLabelText('Mitglied verknüpfen 1'), 'Ana');
    await fireEvent.press(await screen.findByLabelText('Ana Muster', {}, { timeout: 2000 }));
    expect(screen.getByText('Verknüpftes Mitglied')).toBeTruthy();
    await fireEvent.press(screen.getByTestId('member-save'));

    await waitFor(() => expect(calls.some((c) => c.method === 'PUT')).toBe(true));
    const body = JSON.parse(String(calls.find((c) => c.method === 'PUT')!.init.body));
    expect(body.guardians).toEqual([
      { relation: 'Mutter', linkedMemberId: 'm-mother', name: null, email: null, phone: null, street: null, postalCode: null, city: null },
    ]);
  });

  it('shows the treasurer the data without edit controls', async () => {
    mockFetch({ 'GET /api/custom-fields': { body: [shoeSize] }, 'GET /api/members/m-child': { body: child } });
    await render(<MemberDetailScreen id="m-child" />, { wrapper: withSession(testSession({}, ['TREASURER'])) });

    expect(await screen.findByText('Ana Muster · ana@example.ch')).toBeTruthy();
    expect(screen.getByText('38')).toBeTruthy();
    expect(screen.getByText('03.04.2015')).toBeTruthy();
    expect(screen.queryByTestId('member-save')).toBeNull();
    expect(screen.queryByTestId('member-delete')).toBeNull();
    expect(screen.queryByTestId('guardian-add')).toBeNull();
    expect(screen.queryByLabelText('Nachname')).toBeNull();
  });

  it('reports an anonymisation instead of a deletion', async () => {
    mockFetch({
      'GET /api/custom-fields': { body: [] },
      'GET /api/members/m-child': { body: child },
      'DELETE /api/members/m-child': { body: { deleted: false, anonymized: true } },
    });
    await render(<MemberDetailScreen id="m-child" />, { wrapper: withSession(testSession()) });

    await fireEvent.press(await screen.findByTestId('member-delete'));
    await fireEvent.press(await screen.findByTestId('confirm-ok'));

    expect(await screen.findByText(/wurde deshalb anonymisiert/)).toBeTruthy();
  });
});
