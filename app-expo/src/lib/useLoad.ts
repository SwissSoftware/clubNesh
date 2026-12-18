import { useCallback, useEffect, useRef, useState, type DependencyList } from 'react';

export type Load<T> = {
  data: T | undefined;
  error: unknown;
  loading: boolean;
  /** Loads again, e.g. after a change or for "retry". */
  reload: () => Promise<void>;
  /** Replaces the data locally, e.g. with the answer of a PUT. */
  setData: (data: T) => void;
};

type State<T> = { data: T | undefined; error: unknown; loading: boolean };

/** Runs `load` on mount and whenever `deps` change; the newest call wins. */
export function useLoad<T>(load: () => Promise<T>, deps: DependencyList): Load<T> {
  const [state, setState] = useState<State<T>>({ data: undefined, error: null, loading: true });
  const latest = useRef(load);
  const call = useRef(0);

  useEffect(() => {
    latest.current = load;
  });

  const reload = useCallback(async () => {
    const id = ++call.current;
    setState((s) => ({ ...s, error: null, loading: true }));
    try {
      const data = await latest.current();
      if (id === call.current) setState({ data, error: null, loading: false });
    } catch (error) {
      if (id === call.current) setState((s) => ({ data: s.data, error, loading: false }));
    }
  }, []);

  useEffect(() => {
    latest.current = load;
    void reload();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, deps);

  const setData = useCallback((data: T) => setState({ data, error: null, loading: false }), []);

  return { ...state, reload, setData };
}
