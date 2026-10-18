import test from 'node:test';
import assert from 'node:assert/strict';
import { createLatestRequest, createSubmissionLock } from './requestGuards.js';

test('late GPS cannot overwrite a saved place, an unmounted picker or a newer request', () => {
  const latest = createLatestRequest();
  const gps = latest.begin(); assert.equal(latest.isCurrent(gps), true);
  latest.invalidate(); assert.equal(latest.isCurrent(gps), false);
  const next = latest.begin(); const newer = latest.begin();
  assert.equal(latest.isCurrent(next), false); assert.equal(latest.isCurrent(newer), true);
  latest.invalidate(); assert.equal(latest.isCurrent(newer), false);
});
test('submission lock rejects duplicate events synchronously and releases after success or failure', () => {
  const lock = createSubmissionLock();
  assert.equal(lock.acquire(), true); assert.equal(lock.acquire(), false);
  lock.release(); assert.equal(lock.acquire(), true);
  lock.release(); lock.release(); assert.equal(lock.acquire(), true);
});
