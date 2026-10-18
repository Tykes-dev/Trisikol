import { useCallback, useEffect, useState } from 'react';
import { api } from '../../services/api';
import { startPolling, browserPollingEnvironment } from './pollingLoop.js';

export default function usePolling(paths, interval = 4000) {
  const key = JSON.stringify(paths);
  const [result, setResult] = useState(null);
  const [attempt, setAttempt] = useState(0);
  useEffect(() => {
    return startPolling({
      environment: browserPollingEnvironment(), interval,
      async load(signal) {
        const endpoints = JSON.parse(key);
        const values = await Promise.all(endpoints.map((path) => api(path, { signal })));
        return Object.fromEntries(endpoints.map((path, index) => [path, values[index]]));
      },
      onValue: (data) => setResult({ key, attempt, data, error: '', stale: false }),
      onError: (error) => setResult((previous) => ({ key, attempt, data: previous?.key === key ? previous.data : null, error: error.message, stale: true })),
      onPause: () => setResult((previous) => ({ key, attempt, data: previous?.key === key ? previous.data : null, error: '', stale: true })),
    });
  }, [key, interval, attempt]);
  const refresh = useCallback(() => setAttempt((value) => value + 1), []);
  return { data: result?.key === key ? result.data : null,
    error: result?.key === key ? result.error : '',
    stale: result?.key !== key || result.attempt !== attempt || result.stale, refresh };
}
