import { useFocusEffect } from 'expo-router';
import { useCallback, useEffect, useRef } from 'react';

/** Reloads when the screen gets focus again (e.g. after returning from an edit screen or another tab); not on the first focus. */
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
