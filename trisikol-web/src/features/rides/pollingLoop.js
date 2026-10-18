export function browserPollingEnvironment() {
  return {
    available: () => navigator.onLine !== false && document.visibilityState !== 'hidden',
    subscribe(listener) {
      window.addEventListener('online', listener); window.addEventListener('offline', listener);
      document.addEventListener('visibilitychange', listener);
      return () => {
        window.removeEventListener('online', listener); window.removeEventListener('offline', listener);
        document.removeEventListener('visibilitychange', listener);
      };
    },
    schedule: (callback, delay) => setTimeout(callback, delay),
    cancel: (timer) => clearTimeout(timer),
  };
}

// GETs only: caller owns mutations. Never automatically replay a booking/payment.
export function startPolling({ load, onValue, onError, onPause, interval = 4000, environment }) {
  let disposed = false; let generation = 0; let timer; let request; let failures = 0;
  function invalidate() {
    generation++; environment.cancel(timer); request?.abort(); request = null;
  }
  async function run() {
    if (disposed) return;
    invalidate();
    if (!environment.available()) { onPause(); return; }
    const current = generation;
    const controller = new AbortController(); request = controller;
    try {
      const value = await load(controller.signal);
      if (disposed || current !== generation) return;
      failures = 0; onValue(value);
    } catch (error) {
      if (disposed || current !== generation) return;
      failures++; onError(error);
      // Cancel sibling GETs after Promise.all rejects; do not leave them running.
      controller.abort();
    } finally {
      if (!disposed && current === generation && environment.available()) {
        request = null;
        timer = environment.schedule(run, Math.min(30000, interval * 2 ** Math.min(failures, 4)));
      }
    }
  }
  const unsubscribe = environment.subscribe(run);
  void run();
  return () => { disposed = true; invalidate(); unsubscribe(); };
}
