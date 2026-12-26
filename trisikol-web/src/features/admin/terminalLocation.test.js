import test from 'node:test';
import assert from 'node:assert/strict';
import { terminalPoint } from './terminalLocation.js';

test('map pins are rounded to the backend coordinate precision', () => {
  assert.deepEqual(terminalPoint(15.0744543123, 120.643289234), { latitude: 15.0744543, longitude: 120.6432892 });
  assert.deepEqual(terminalPoint('0', '0'), { latitude: 0, longitude: 0 });
});
test('missing or invalid map locations cannot silently become zero coordinates', () => {
  for (const [lat, lng] of [[null, 120], ['', 120], [' ', 120], [15, undefined], [91, 120], [15, 181], [NaN, 120], [15, Infinity]]) {
    assert.equal(terminalPoint(lat, lng), null);
  }
});
