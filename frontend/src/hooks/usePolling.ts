import { useEffect, useRef } from 'react';

export function usePolling(callback: () => void | Promise<void>, intervalMs: number, enabled = true) {
  const savedCallback = useRef(callback);
  useEffect(() => {
    savedCallback.current = callback;
  }, [callback]);

  useEffect(() => {
    if (!enabled) return;
    let timer: ReturnType<typeof setTimeout> | null = null;
    let stopped = false;

    const tick = async () => {
      try {
        if (document.visibilityState === 'visible') {
          await savedCallback.current();
        }
      } finally {
        if (!stopped) {
          timer = setTimeout(() => {
            void tick();
          }, intervalMs);
        }
      }
    };

    timer = setTimeout(() => {
      void tick();
    }, intervalMs);
    return () => {
      stopped = true;
      if (timer) clearTimeout(timer);
    };
  }, [intervalMs, enabled]);
}
