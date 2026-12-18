import AsyncStorage from '@react-native-async-storage/async-storage';
import { createContext, useContext, useEffect, useMemo, useSyncExternalStore, type ReactNode } from 'react';
import { AppState } from 'react-native';

import { ApiError, getCredentials } from '@/api/client';
import { useSession } from '@/auth/session';

import { attendanceApi } from './api';
import { AttendanceQueue, type QueueEntry, type QueueSnapshot } from './queue';

const QueueContext = createContext<AttendanceQueue | null>(null);

const EMPTY: QueueSnapshot = { entries: [], rejections: [], sending: false, nextRetryAt: null, loaded: false };

/** Sends only while the API client acts for the queue's club; otherwise waits like when offline. */
function senderFor(clubId: string) {
  return (entry: QueueEntry) => {
    const credentials = getCredentials();
    if (!credentials.token || credentials.clubId !== clubId) return Promise.reject(new ApiError(0, ''));
    return attendanceApi.send(entry);
  };
}

/**
 * One offline queue per signed-in user and club. Resumes sending on start, when the app returns to the foreground
 * and when the browser reports it is online again; otherwise the queue's backoff takes care of retries.
 */
export function AttendanceQueueProvider({ children }: { children: ReactNode }) {
  const { me, club } = useSession();
  const userId = me?.id ?? null;
  const clubId = club?.id ?? null;

  const queue = useMemo(
    () =>
      userId && clubId
        ? new AttendanceQueue({ storage: AsyncStorage, scope: { userId, clubId }, send: senderFor(clubId) })
        : null,
    [userId, clubId],
  );

  useEffect(() => {
    if (!queue) return;
    void queue.start();
    const appState = AppState.addEventListener('change', (state) => {
      if (state === 'active') queue.retryNow();
    });
    const online = () => queue.retryNow();
    const web = typeof window !== 'undefined' && typeof window.addEventListener === 'function';
    if (web) window.addEventListener('online', online);
    return () => {
      appState.remove();
      if (web) window.removeEventListener('online', online);
      queue.dispose();
    };
  }, [queue]);

  return <QueueContext.Provider value={queue}>{children}</QueueContext.Provider>;
}

const noop = () => () => undefined;

/** The queue of the current user and club (null when signed out) and its current state. */
export function useAttendanceQueue(): { queue: AttendanceQueue | null; snapshot: QueueSnapshot } {
  const queue = useContext(QueueContext);
  const snapshot = useSyncExternalStore(queue?.subscribe ?? noop, queue?.getSnapshot ?? (() => EMPTY));
  return { queue, snapshot };
}
