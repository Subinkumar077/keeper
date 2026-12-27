import { useCallback, useEffect, useState } from 'react';
import { fetchJson } from '../lib/api';

interface ApiState<T> {
  data: T | undefined;
  loading: boolean;
  error: Error | null;
}

function asError(error: unknown): Error {
  return error instanceof Error ? error : new Error(String(error));
}

export function useApi<T>(path: string) {
  const [requestNumber, setRequestNumber] = useState(0);
  const [state, setState] = useState<ApiState<T>>({
    data: undefined,
    loading: true,
    error: null,
  });

  useEffect(() => {
    const controller = new AbortController();
    setState({ data: undefined, loading: true, error: null });

    fetchJson<T>(path, { method: 'GET', signal: controller.signal })
      .then((data) => setState({ data, loading: false, error: null }))
      .catch((error: unknown) => {
        if (!controller.signal.aborted) {
          setState({ data: undefined, loading: false, error: asError(error) });
        }
      });

    return () => controller.abort();
  }, [path, requestNumber]);

  const reload = useCallback(() => {
    setRequestNumber((current) => current + 1);
  }, []);

  return { ...state, reload };
}
