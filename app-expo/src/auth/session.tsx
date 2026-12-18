import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState, type ReactNode } from 'react';

import { api, ApiError, setCredentials, setUnauthorizedHandler } from '@/api/client';

import { loadActiveClub, loadCachedMe, saveActiveClub, saveCachedMe } from './clubStore';
import { clearToken, loadToken, saveToken } from './tokenStore';
import type { ClubAccess, LoginResponse, Me, Role } from './types';

export type SessionStatus = 'loading' | 'signedOut' | 'signedIn';

export type Session = {
  status: SessionStatus;
  me: Me | null;
  /** The club all requests act on (`X-Club-Id`), or null while none is chosen. */
  club: ClubAccess | null;
  roles: Role[];
  hasRole: (...roles: Role[]) => boolean;
  login: (email: string, password: string) => Promise<void>;
  /** Signs in with a response that already carries a token (password set via invitation or reset link). */
  completeLogin: (response: LoginResponse) => Promise<void>;
  /** Loads the profile again, e.g. after the platform operator created a club with themselves as admin. */
  reloadMe: () => Promise<void>;
  selectClub: (clubId: string) => Promise<void>;
  /** Leaves the current club and returns to the club selection. */
  switchClub: () => Promise<void>;
  logout: () => Promise<void>;
};

const SessionContext = createContext<Session | null>(null);

/** Picks the stored club if the user still has a role there, or the only club. */
function initialClub(me: Me, stored: string | null): string | null {
  if (stored && me.clubs.some((c) => c.id === stored)) return stored;
  return me.clubs.length === 1 ? me.clubs[0].id : null;
}

export function SessionProvider({ children }: { children: ReactNode }) {
  const [status, setStatus] = useState<SessionStatus>('loading');
  const [me, setMe] = useState<Me | null>(null);
  const [clubId, setClubId] = useState<string | null>(null);
  const token = useRef<string | null>(null);

  const apply = useCallback((nextToken: string | null, nextClub: string | null) => {
    token.current = nextToken;
    setCredentials({ token: nextToken, clubId: nextClub });
    setClubId(nextClub);
  }, []);

  const signOutLocally = useCallback(async () => {
    apply(null, null);
    setMe(null);
    setStatus('signedOut');
    await clearToken();
    await saveCachedMe(null);
  }, [apply]);

  const start = useCallback(
    async (nextToken: string, user: Me) => {
      await saveToken(nextToken);
      await saveCachedMe(user);
      const club = initialClub(user, await loadActiveClub());
      apply(nextToken, club);
      setMe(user);
      setStatus('signedIn');
    },
    [apply],
  );

  useEffect(() => {
    setUnauthorizedHandler(() => void signOutLocally());
    let cancelled = false;
    (async () => {
      const stored = await loadToken();
      if (!stored) {
        // Web tokens live in sessionStorage; drop the profile copy once the tab session is gone.
        await saveCachedMe(null);
        if (!cancelled) setStatus('signedOut');
        return;
      }
      apply(stored, null);
      try {
        const user = await api.get<Me>('/api/me');
        if (!cancelled) await start(stored, user);
      } catch (error) {
        if (cancelled) return;
        if (error instanceof ApiError && (error.status === 401 || error.status === 403)) await signOutLocally();
        else {
          // Offline start: continue with the last known profile; requests fail until the network is back.
          const cached = await loadCachedMe<Me>();
          if (cached) await start(stored, cached);
          else {
            apply(null, null);
            setStatus('signedOut');
          }
        }
      }
    })();
    return () => {
      cancelled = true;
      setUnauthorizedHandler(null);
    };
  }, [apply, signOutLocally, start]);

  const login = useCallback(
    async (email: string, password: string) => {
      const response = await api.post<LoginResponse>('/api/auth/login', { email, password });
      await start(response.token, response.user);
    },
    [start],
  );

  const completeLogin = useCallback((response: LoginResponse) => start(response.token, response.user), [start]);

  const reloadMe = useCallback(async () => {
    const user = await api.get<Me>('/api/me');
    await saveCachedMe(user);
    setMe(user);
  }, []);

  const selectClub = useCallback(
    async (next: string) => {
      await saveActiveClub(next);
      apply(token.current, next);
    },
    [apply],
  );

  const switchClub = useCallback(async () => {
    await saveActiveClub(null);
    apply(token.current, null);
  }, [apply]);

  const logout = useCallback(async () => {
    try {
      await api.post('/api/auth/logout');
    } catch {
      // The session ends locally in any case.
    }
    await saveActiveClub(null);
    await signOutLocally();
  }, [signOutLocally]);

  const value = useMemo<Session>(() => {
    const club = me?.clubs.find((c) => c.id === clubId) ?? null;
    const roles = club?.roles ?? [];
    return {
      status,
      me,
      club,
      roles,
      hasRole: (...wanted) => wanted.some((r) => roles.includes(r)),
      login,
      completeLogin,
      reloadMe,
      selectClub,
      switchClub,
      logout,
    };
  }, [status, me, clubId, login, completeLogin, reloadMe, selectClub, switchClub, logout]);

  return <SessionContext.Provider value={value}>{children}</SessionContext.Provider>;
}

export function useSession(): Session {
  const session = useContext(SessionContext);
  if (!session) throw new Error('useSession outside SessionProvider');
  return session;
}

/** Test helper: provides a fixed session without network access. */
export function SessionTestProvider({ value, children }: { value: Session; children: ReactNode }) {
  return <SessionContext.Provider value={value}>{children}</SessionContext.Provider>;
}
