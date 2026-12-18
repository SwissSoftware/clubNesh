import type { ReactNode } from 'react';

import { SessionTestProvider, type Session } from '@/auth/session';
import type { ClubAccess, Me, Role } from '@/auth/types';
import { ConfirmProvider } from '@/ui';

/** Fixed session for screen tests; override what the test needs. */
export function testSession(overrides: Partial<Session> = {}, roles: Role[] = ['ADMIN']): Session {
  const club: ClubAccess = { id: 'club-a', code: 'tva', name: 'Turnverein A', roles };
  const me: Me = {
    id: 'user-1',
    email: 'anna@example.ch',
    displayName: 'Anna',
    platformOperator: false,
    clubs: [club],
    activeClubId: club.id,
    roles,
  };
  return {
    status: 'signedIn',
    me,
    club,
    roles,
    hasRole: (...wanted) => wanted.some((r) => roles.includes(r)),
    login: jest.fn(),
    completeLogin: jest.fn(),
    reloadMe: jest.fn(),
    selectClub: jest.fn(),
    switchClub: jest.fn(),
    logout: jest.fn(),
    ...overrides,
  };
}

/** Wraps a screen with a test session and the confirmation dialog host. */
export function withSession(session: Session) {
  return function Wrapper({ children }: { children: ReactNode }) {
    return (
      <SessionTestProvider value={session}>
        <ConfirmProvider>{children}</ConfirmProvider>
      </SessionTestProvider>
    );
  };
}
