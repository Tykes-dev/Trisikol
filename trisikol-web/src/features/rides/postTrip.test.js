import test from 'node:test';
import assert from 'node:assert/strict';
import { feedbackBody, pendingFeedback } from './postTrip.js';

test('only the latest completed owned trip prompts, with no active ride or handled repeat', () => {
  const rides = [{ id: 9, status: 'COMPLETED' }, { id: 8, status: 'COMPLETED' }];
  const pending = { rideId: 9, terminalId: 1, driverName: 'Test driver' };
  assert.equal(pendingFeedback(rides, pending, null), pending);
  assert.equal(pendingFeedback(rides, pending, 9), null);
  assert.equal(pendingFeedback(rides, { ...pending, rideId: 8 }, null), null);
  assert.equal(pendingFeedback([{ id: 10, status: 'IN_PROGRESS' }, ...rides], pending, null), null);
  assert.equal(pendingFeedback([], pending, null), null);
  assert.equal(pendingFeedback(rides, undefined, null), null);
});
test('skip is distinct from a zero-star rating and only integer 1–5 ratings are accepted', () => {
  assert.deepEqual(feedbackBody(null), { stars: null, skipped: true });
  for (const stars of [1, 2, 3, 4, 5]) assert.deepEqual(feedbackBody(stars), { stars, skipped: false });
  for (const stars of [0, 6, 2.5, '5', undefined]) assert.throws(() => feedbackBody(stars));
});
