import { useFocusEffect } from 'expo-router';
import { useCallback, useEffect, useRef, useState } from 'react';
import { Linking } from 'react-native';

import { ApiError } from '@/api/client';

/** `18:00`, `18.00`, `1800`, `9` → `18:00` / `09:00`; null if not a valid time. */
export function parseTime(text: string): string | null {
  const match = /^(\d{1,2})(?:[:.]?(\d{2}))?$/.exec(text.trim());
  if (!match) return null;
  const h = Number(match[1]);
  const m = Number(match[2] ?? 0);
  if (h > 23 || m > 59) return null;
  return `${String(h).padStart(2, '0')}:${String(m).padStart(2, '0')}`;
}

/** Opens the phone app (on web the `tel:` handler of the system). */
export function call(phone: string) {
  void Linking.openURL(`tel:${phone.replace(/[^\d+]/g, '')}`);
}

export function blankToNull(text: string): string | null {
  return text.trim() ? text.trim() : null;
}

/**
 * State of one form submission: `run` clears earlier errors, calls the server and keeps the error (and its field
 * errors) for display. Resolves with the result, or undefined on failure.
 */
export function useSubmit() {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<unknown>(null);
  const run = async <T,>(action: () => Promise<T>): Promise<T | undefined> => {
    setBusy(true);
    setError(null);
    try {
      return await action();
    } catch (e) {
      setError(e);
      return undefined;
    } finally {
      setBusy(false);
    }
  };
  const fieldErrors = error instanceof ApiError ? error.fieldErrors : {};
  return { busy, error, fieldErrors, run, reset: () => setError(null) };
}

/** Reloads when the screen gets focus again (e.g. after returning from an edit screen); not on the first focus. */
export function useReloadOnFocus(reload: () => void) {
  const first = useRef(true);
  const latest = useRef(reload);
  useEffect(() => {
    latest.current = reload;
  });
  useFocusEffect(
    useCallback(() => {
      if (first.current) first.current = false;
      else latest.current();
    }, []),
  );
}
