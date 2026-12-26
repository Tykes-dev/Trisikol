import test from 'node:test';
import assert from 'node:assert/strict';
import { createRequestKey, validRequestKey } from './idempotency.js';

test('recovery keys are bounded random UUIDs without embedded account or password data', () => {
  const keys = Array.from({ length: 100 }, () => createRequestKey());
  assert.equal(new Set(keys).size, 100);
  for (const key of keys) assert.equal(validRequestKey(key), true);
  for (const value of [null, 12, '', 'a'.repeat(10000), 'password', '550e8400-e29b-11d4-a716-446655440000',
    '550e8400-e29b-41d4-a716-446655440000\r\nInjected: value']) assert.equal(validRequestKey(value), false);
});
