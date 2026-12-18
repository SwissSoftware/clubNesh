import AsyncStorage from '@react-native-async-storage/async-storage';

/** Remembers the last active club so the next start skips the club selection. */
const KEY = 'clubnesh.activeClub';

export async function saveActiveClub(clubId: string | null): Promise<void> {
  if (clubId) await AsyncStorage.setItem(KEY, clubId);
  else await AsyncStorage.removeItem(KEY);
}

export function loadActiveClub(): Promise<string | null> {
  return AsyncStorage.getItem(KEY);
}

const ME_KEY = 'clubnesh.me';

/** Last known profile, so the app opens offline (gym without reception) with the stored token. */
export async function saveCachedMe(me: unknown | null): Promise<void> {
  if (me) await AsyncStorage.setItem(ME_KEY, JSON.stringify(me));
  else await AsyncStorage.removeItem(ME_KEY);
}

export async function loadCachedMe<T>(): Promise<T | null> {
  const raw = await AsyncStorage.getItem(ME_KEY);
  return raw ? (JSON.parse(raw) as T) : null;
}
