import test from 'node:test';
import assert from 'node:assert/strict';
import { validPoint, namedPoint, catalogueLocations, quoteInput, bookingReady, passengerPickup } from './bookingLocations.js';

test('initial passenger pickup follows saved terminal coordinates and later admin updates', () => {
  const terminal = { name: 'Del Rosario TODA', latitude: 15.0744441, longitude: 120.6432939 };
  assert.deepEqual(passengerPickup(terminal, null), { lat: 15.0744441, lng: 120.6432939, label: 'Del Rosario TODA — confirm pickup' });
  assert.equal(passengerPickup({ ...terminal, latitude: 15.08 }, null).lat, 15.08);
  assert.equal(passengerPickup(null, null), null);
  assert.equal(passengerPickup({ ...terminal, latitude: '' }, null), null);
});

test('terminal changes never replace an explicitly chosen passenger pickup', () => {
  const chosen = namedPoint({ lat: 15.1, lng: 120.6 }, 'My entrance');
  assert.equal(passengerPickup({ name: 'Other TODA', latitude: 15.2, longitude: 120.5 }, chosen), chosen);
  assert.equal(passengerPickup(null, chosen), chosen);
});

test('catalogue search filters only valid saved TODA locations without network geocoding', () => {
  const places = [{ name: 'Town TODA', latitude: '15.2', longitude: '120.5' },
    { name: 'Market TODA', latitude: 15.3, longitude: 120.6 }, { name: 'Invalid', latitude: null, longitude: 999 },
    { name: 'Missing latitude', latitude: null, longitude: 120 }, { name: 'Blank latitude', latitude: '', longitude: 120 }];
  assert.deepEqual(catalogueLocations(places, '  MARKET  '), [places[1]]);
  assert.equal(catalogueLocations(places).length, 2);
  assert.deepEqual(catalogueLocations(places, 'unknown'), []);
});
test('named pins preserve coordinates and restrict labels, including valid zero coordinates', () => {
  assert.equal(validPoint({ lat: 0, lng: 0 }), true);
  assert.deepEqual(namedPoint({ lat: 15.2, lng: 120.5 }, '  Market gate  '), { lat: 15.2, lng: 120.5, label: 'Market gate' });
  assert.equal(namedPoint({ lat: 0, lng: 0 }, 'a'.repeat(200)).label.length, 150);
  assert.throws(() => namedPoint({ lat: NaN, lng: 120 }, 'bad'));
  assert.equal(validPoint({ lat: 91, lng: 120 }), false);
});
test('quote inputs strip extra GPS fields and send matching readable labels with actual pins', () => {
  const input = quoteInput({ lat: 15.2, lng: 120.5, label: 'Market', accuracy: 5 }, { lat: 15.3, lng: 120.6 }, 'REGULAR', 7);
  assert.deepEqual(input.pickup, { lat: 15.2, lng: 120.5 });
  assert.equal(input.pickupLabel, 'Market'); assert.equal(input.dropoffLabel, 'Pinned drop-off');
  assert.equal(input.terminalId, 7); assert.equal(quoteInput(null, input.dropoff, 'REGULAR', 7), null);
});
test('booking requires an online, current, explicitly reviewed quote and healthy trip state', () => {
  const ready = { online: true, busy: false, dataReady: true, pollingError: '', quoteStatus: 'ready', reviewQuoteId: 'q1', quoteId: 'q1' };
  assert.equal(bookingReady(ready), true);
  for (const change of [{ online: false }, { busy: true }, { dataReady: false }, { pollingError: 'failed' },
    { quoteStatus: 'loading' }, { quoteStatus: 'expired' }, { reviewQuoteId: 'old' }, { quoteId: null }]) {
    assert.equal(bookingReady({ ...ready, ...change }), false);
  }
});
