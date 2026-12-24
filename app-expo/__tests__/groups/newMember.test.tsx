import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';
import { router } from 'expo-router';

import NewMemberScreen from '@/app/(app)/groups/[id]/new-member';
import { today } from '@/lib/format';

import { mockFetch, type Reply } from '../support/fetch';
import { testSession, withSession } from '../support/session';

jest.mock('expo-router', () => ({
  router: { push: jest.fn(), back: jest.fn(), replace: jest.fn() },
  useLocalSearchParams: () => ({ id: 'g1' }),
}));

const CREATE = 'POST /api/groups/g1/new-member';
const base = {
  'GET /api/custom-fields': { body: [{ id: 'cf-1', name: 'Schuhgrösse', type: 'NUMBER', options: [], position: 1 }] },
  'GET /api/functions': { body: [{ id: 'f1', name: 'Kapitän', leader: false, usage: 0 }] },
};

type Routes = Parameters<typeof mockFetch>[0];

async function open(routes: Routes) {
  const mock = mockFetch({ ...base, ...routes });
  await render(<NewMemberScreen />, { wrapper: withSession(testSession({}, ['TRAINER'])) });
  await screen.findByLabelText('Vorname');
  const bodies = (path: string) =>
    mock.calls.filter((c) => c.method === 'POST' && c.path === path).map((c) => JSON.parse(String(c.init.body)));
  return { ...mock, bodies };
}

async function enterMia() {
  await fireEvent.changeText(screen.getByLabelText('Vorname'), 'Mia');
  await fireEvent.changeText(screen.getByLabelText('Nachname'), 'Muster');
  await fireEvent.changeText(screen.getByLabelText('Geburtsdatum'), '01.03.2016');
}

const conflict = (duplicate: object): Reply => ({ status: 409, body: { status: 409, detail: 'Gibt es bereits.', duplicate } });

/** Warns first, creates the member once `allowDuplicate` is set. */
const warnsOnce = (duplicate: object) => (init: RequestInit) =>
  JSON.parse(String(init.body)).allowDuplicate ? { status: 201, body: { membershipId: 'gm1' } } : conflict(duplicate);

beforeEach(() => jest.clearAllMocks());

describe('New member of a group', () => {
  it('saves the member with function and date and returns to the group', async () => {
    const { calls, bodies } = await open({ [CREATE]: { status: 201, body: { membershipId: 'gm1' } } });
    expect(screen.getByText(/nur für den Admin sichtbar/)).toBeTruthy();

    await enterMia();
    await fireEvent.press(screen.getByLabelText('Weiblich'));
    await fireEvent.press(screen.getByLabelText('Kapitän'));
    await fireEvent.changeText(screen.getByLabelText('In der Gruppe ab'), '05.01.2027');
    await fireEvent.changeText(screen.getByLabelText('Strasse'), ' Hauptstrasse 1 ');
    await fireEvent.changeText(screen.getByLabelText('Schuhgrösse'), '34');
    await fireEvent.press(screen.getByTestId('guardian-add'));
    await fireEvent.changeText(screen.getByLabelText('Beziehung 1'), 'Mutter');
    await fireEvent.changeText(screen.getByLabelText('Name 1'), 'Ana Muster');
    await fireEvent.changeText(screen.getByLabelText('Telefon 1'), '079 123 45 67');
    await fireEvent.press(screen.getByTestId('new-member-save'));

    await waitFor(() => expect(router.back).toHaveBeenCalledTimes(1));
    expect(bodies('/api/groups/g1/new-member')).toEqual([
      {
        firstName: 'Mia',
        lastName: 'Muster',
        birthDate: '2016-03-01',
        gender: 'FEMALE',
        street: 'Hauptstrasse 1',
        addressExtra: null,
        postalCode: null,
        city: null,
        phoneMobile: null,
        phonePrivate: null,
        email: null,
        remarks: null,
        guardians: [{ relation: 'Mutter', name: 'Ana Muster', email: null, phone: '079 123 45 67' }],
        customFields: { Schuhgrösse: '34' },
        functionId: 'f1',
        validFrom: '2027-01-05',
        allowDuplicate: false,
      },
    ]);
    // Trainers may not search members.
    expect(calls.some((c) => c.path === '/api/members')).toBe(false);
  });

  it('starts today and marks a missing last name without asking the server', async () => {
    const { bodies } = await open({ [CREATE]: { status: 201, body: {} } });
    const [y, m, d] = today().split('-');
    expect(screen.getByLabelText('In der Gruppe ab').props.value).toBe(`${d}.${m}.${y}`);

    await fireEvent.changeText(screen.getByLabelText('Vorname'), 'Mia');
    await fireEvent.press(screen.getByTestId('new-member-save'));

    expect(await screen.findByText('Bitte einen Nachnamen angeben.')).toBeTruthy();
    expect(screen.queryByText('Bitte einen Vornamen angeben.')).toBeNull();
    expect(bodies('/api/groups/g1/new-member')).toHaveLength(0);
  });

  it('shows the field errors of the server', async () => {
    await open({
      [CREATE]: {
        status: 400,
        body: { detail: 'Eingaben prüfen.', errors: { email: 'Ungültige E-Mail.', 'customFields.Schuhgrösse': 'Bitte eine Zahl eingeben.' } },
      },
    });
    await enterMia();
    await fireEvent.press(screen.getByTestId('new-member-save'));

    expect(await screen.findByText('Ungültige E-Mail.')).toBeTruthy();
    expect(screen.getByText('Bitte eine Zahl eingeben.')).toBeTruthy();
    expect(screen.getByText('Eingaben prüfen.')).toBeTruthy();
    expect(router.back).not.toHaveBeenCalled();
  });
});

describe('Duplicate warning', () => {
  it('adds the existing member with the chosen function and date', async () => {
    const { bodies } = await open({
      [CREATE]: conflict({ state: 'ASSIGNABLE', memberId: 'm7', displayName: 'Muster Mia', number: 7 }),
      'POST /api/groups/g1/members': { status: 201, body: { membershipId: 'gm1' } },
    });
    await enterMia();
    await fireEvent.press(screen.getByLabelText('Kapitän'));
    await fireEvent.changeText(screen.getByLabelText('In der Gruppe ab'), '05.01.2027');
    await fireEvent.press(screen.getByTestId('new-member-save'));

    expect(await screen.findByText(/Muster Mia \(Nr\. 7\) ist bereits Mitglied/)).toBeTruthy();
    expect(router.back).not.toHaveBeenCalled();
    await fireEvent.press(screen.getByText('Bestehendes Mitglied aufnehmen'));

    await waitFor(() => expect(router.back).toHaveBeenCalledTimes(1));
    expect(bodies('/api/groups/g1/members')).toEqual([{ memberId: 'm7', functionId: 'f1', validFrom: '2027-01-05' }]);
    expect(bodies('/api/groups/g1/new-member')).toHaveLength(1);
  });

  it.each([
    [{ state: 'IN_GROUP', displayName: 'Muster Mia', number: 7 }, /Muster Mia \(Nr\. 7\) ist bereits in dieser Gruppe/],
    [{ state: 'LEFT', displayName: 'Muster Mia', number: 7 }, /ist ausgetreten.*Admin/],
    [{ state: 'NAME_ONLY' }, /Mitglied mit diesem Namen.*Admin/],
  ])('%j: offers no assignment, but creating the member anyway', async (duplicate, text) => {
    const { bodies } = await open({ [CREATE]: warnsOnce(duplicate) });
    await enterMia();
    await fireEvent.press(screen.getByTestId('new-member-save'));

    expect(await screen.findByText(text)).toBeTruthy();
    expect(screen.queryByText('Bestehendes Mitglied aufnehmen')).toBeNull();
    await fireEvent.press(screen.getByText('Trotzdem neu erfassen'));

    await waitFor(() => expect(router.back).toHaveBeenCalledTimes(1));
    expect(bodies('/api/groups/g1/new-member').map((b) => b.allowDuplicate)).toEqual([false, true]);
  });

  it('cancels without saving', async () => {
    const { bodies } = await open({ [CREATE]: conflict({ state: 'NAME_ONLY' }) });
    await enterMia();
    await fireEvent.press(screen.getByTestId('new-member-save'));
    await fireEvent.press(await screen.findByTestId('duplicate-cancel'));

    expect(router.back).toHaveBeenCalledTimes(1);
    expect(bodies('/api/groups/g1/new-member')).toHaveLength(1);
  });

  it('checks again after a change', async () => {
    const { bodies } = await open({ [CREATE]: conflict({ state: 'NAME_ONLY' }) });
    await enterMia();
    await fireEvent.press(screen.getByTestId('new-member-save'));
    await screen.findByTestId('duplicate-warning');

    await fireEvent.changeText(screen.getByLabelText('Vorname'), 'Mira');
    expect(screen.queryByTestId('duplicate-warning')).toBeNull();
    await fireEvent.press(screen.getByTestId('new-member-save'));
    await screen.findByTestId('duplicate-warning');
    expect(bodies('/api/groups/g1/new-member').map((b) => b.allowDuplicate)).toEqual([false, false]);
  });
});
