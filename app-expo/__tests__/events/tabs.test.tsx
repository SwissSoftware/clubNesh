import { Text } from 'react-native';
import { act, renderRouter, screen } from 'expo-router/testing-library';

import AppLayout from '@/app/(app)/_layout';
import type { Role } from '@/auth/types';

import { mockFetch } from '../support/fetch';
import { runAsWeb } from '../support/platform';
import { testSession, withSession } from '../support/session';
import { setWindowWidth, withWindowWidth } from '../support/window';

const page = (name: string) => () => <Text>{name}</Text>;

async function renderTabs(roles: Role[]) {
  mockFetch({ 'GET /api/events': { body: [] } });
  await renderRouter(
    {
      '(app)/_layout': AppLayout,
      '(app)/index': page('Startseite'),
      '(app)/members/index': page('Mitgliederliste'),
      '(app)/groups/index': page('Gruppenliste'),
      '(app)/finance/index': page('Finanzseite'),
      '(app)/events/index': page('Eventliste'),
      '(app)/club/index': page('Vereinsseite'),
      '(app)/trainings/index': page('Training'),
    },
    { initialUrl: '/', wrapper: withSession(testSession({}, roles)) },
  );
}

describe('Events tab', () => {
  it('is shown to admins', async () => {
    await renderTabs(['ADMIN']);
    expect(await screen.findByText('Startseite')).toBeTruthy();
    expect(screen.getByRole('button', { name: /Events/ })).toBeTruthy();
  });

  it.each<Role[]>([['TRAINER'], ['TREASURER'], ['TRAINER', 'TREASURER']])('is hidden for %s', async (...roles) => {
    await renderTabs(roles);
    expect(await screen.findByText('Startseite')).toBeTruthy();
    expect(screen.queryByRole('button', { name: /Events/ })).toBeNull();
    expect(screen.getByRole('button', { name: /Verein/ })).toBeTruthy();
  });
});

describe('Start page header', () => {
  it('shows the ClubNesh logo once, on the right', async () => {
    await renderTabs(['TRAINER']);
    expect(await screen.findByText('Startseite')).toBeTruthy();
    expect(screen.getAllByTestId('header-brand')).toHaveLength(1);
  });
});

describe('Tab labels', () => {
  withWindowWidth();

  // The library picks the role through the Jest preset (iOS), so it is `button` in the web variant too.
  function itAdaptsToTheWidth() {
    it('are hidden on small screens, but the tabs keep their names', async () => {
      setWindowWidth(375);
      await renderTabs(['ADMIN']);
      expect(await screen.findByText('Startseite')).toBeTruthy();

      expect(screen.queryByText('Mitglieder')).toBeNull();
      expect(screen.getByRole('button', { name: /^Mitglieder/ })).toBeTruthy();
      expect(screen.getAllByRole('button')).toHaveLength(6);
    });

    it('stand beside the icons from 768 px', async () => {
      setWindowWidth(768);
      await renderTabs(['ADMIN']);
      // Start margin towards the icon; labels below the icon have none.
      expect(await screen.findByText('Mitglieder')).toHaveStyle({ marginStart: 5 });
    });

    it('are shown on large screens and disappear when the window gets smaller', async () => {
      setWindowWidth(1280);
      await renderTabs(['ADMIN']);
      expect(await screen.findByText('Mitglieder')).toBeTruthy();

      await act(() => setWindowWidth(400));
      expect(screen.queryByText('Mitglieder')).toBeNull();
      expect(screen.getByRole('button', { name: /^Mitglieder/ })).toBeTruthy();
    });
  }

  describe('in the apps', () => itAdaptsToTheWidth());

  describe('on the web', () => {
    runAsWeb();
    itAdaptsToTheWidth();
  });
});
