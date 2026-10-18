import test from 'node:test';
import assert from 'node:assert/strict';
import { setImmediate } from 'node:timers';
import { startPolling } from './pollingLoop.js';

const flush = () => new Promise((resolve) => setImmediate(resolve));
function fixture(load) {
  let available = true; let listener; let pending; let disposed = false;
  const values = [], errors = [], delays = [], pauses = [];
  const environment = {
    available: () => available,
    subscribe(fn) { listener = fn; return () => { disposed = true; }; },
    schedule(fn, delay) { pending = fn; delays.push(delay); return fn; },
    cancel() { pending = null; },
  };
  const stop = startPolling({ load, interval: 4000, environment,
    onValue: (value) => values.push(value), onError: (error) => errors.push(error.message), onPause: () => pauses.push(true) });
  return { stop, values, errors, delays, pauses,
    change(value) { available = value; listener(); }, tick() { const fn = pending; pending = null; fn?.(); },
    get disposed() { return disposed; }, get scheduled() { return !!pending; } };
}

test('polling waits for each read and backs off failures, resetting after success', async () => {
  let calls = 0;
  const state = fixture(async () => { if (++calls < 3) throw new Error('offline server'); return 42; });
  await flush(); assert.deepEqual(state.delays, [8000]);
  state.tick(); await flush(); assert.deepEqual(state.delays, [8000, 16000]);
  state.tick(); await flush(); assert.deepEqual(state.values, [42]); assert.equal(state.delays.at(-1), 4000);
  state.stop(); assert.equal(state.scheduled, false); assert.equal(state.disposed, true);
});
test('hidden/offline aborts pending reads, ignores late results and refreshes immediately on return', async () => {
  const requests = [];
  const state = fixture((signal) => new Promise((resolve) => requests.push({ signal, resolve })));
  assert.equal(requests.length, 1);
  state.change(false); assert.equal(requests[0].signal.aborted, true);
  requests[0].resolve('old'); await flush(); assert.deepEqual(state.values, []); assert.equal(state.scheduled, false);
  state.change(true); assert.equal(requests.length, 2);
  requests[1].resolve('fresh'); await flush(); assert.deepEqual(state.values, ['fresh']);
  state.stop();
});
test('cleanup cancels in-flight reads and prevents updates/timers after unmount', async () => {
  let pending, signal;
  const state = fixture((current) => { signal = current; return new Promise((resolve) => { pending = resolve; }); });
  state.stop(); assert.equal(signal.aborted, true);
  pending('late'); await flush(); assert.deepEqual(state.values, []); assert.equal(state.scheduled, false);
});
test('retry delay is bounded rather than flooding a failing server', async () => {
  const state = fixture(async () => { throw new Error('unavailable'); });
  for (let i = 0; i < 8; i++) { await flush(); state.tick(); }
  await flush(); assert.equal(Math.max(...state.delays), 30000); state.stop();
});
