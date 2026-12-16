import { useEffect, useRef } from 'react';

/**
 * Repeatedly invokes an async callback while `enabled` is true.
 *
 * - The latest `callback` is always used without restarting the timer.
 * - Returning `false` from the callback (or throwing) stops polling.
 * - Polling stops automatically when the component unmounts or `enabled`
 *   becomes false.
 */
export function usePolling(callback, { enabled = true, intervalMs = 1500, immediate = true } = {}) {
  const callbackRef = useRef(callback);

  useEffect(() => {
    callbackRef.current = callback;
  });

  useEffect(() => {
    if (!enabled) {
      return undefined;
    }
    let cancelled = false;
    let timerId = null;

    const run = async () => {
      if (cancelled) return;
      let shouldContinue = true;
      try {
        const result = await callbackRef.current();
        if (result === false) shouldContinue = false;
      } catch {
        shouldContinue = false;
      }
      if (!cancelled && shouldContinue) {
        timerId = setTimeout(run, intervalMs);
      }
    };

    if (immediate) {
      run();
    } else {
      timerId = setTimeout(run, intervalMs);
    }

    return () => {
      cancelled = true;
      if (timerId) clearTimeout(timerId);
    };
  }, [enabled, intervalMs, immediate]);
}
