export function validPoint(point) {
  return !!point && Number.isFinite(point.lat) && Number.isFinite(point.lng) &&
    Math.abs(point.lat) <= 90 && Math.abs(point.lng) <= 180;
}

export function namedPoint(point, label) {
  if (!validPoint(point)) throw new Error('Choose a valid map location.');
  return { lat: point.lat, lng: point.lng, label: String(label || '').trim().slice(0, 150) };
}

export function catalogueLocations(terminals, search = '') {
  const query = search.trim().toLocaleLowerCase();
  return terminals.filter((item) => item && typeof item.name === 'string' &&
    item.latitude !== null && item.longitude !== null && String(item.latitude).trim() !== '' && String(item.longitude).trim() !== '' &&
    validPoint({ lat: Number(item.latitude), lng: Number(item.longitude) }) &&
    (!query || item.name.toLocaleLowerCase().includes(query)));
}

// A saved terminal is only a starting suggestion, never the device's location.
// Explicit passenger choices must survive terminal changes and polling updates.
export function passengerPickup(terminal, chosen) {
  if (validPoint(chosen)) return chosen;
  if (!terminal || !catalogueLocations([terminal]).length) return null;
  return namedPoint({ lat: Number(terminal.latitude), lng: Number(terminal.longitude) },
    `${terminal.name} — confirm pickup`);
}

export function quoteInput(pickup, dropoff, category, terminalId) {
  if (!validPoint(pickup) || !validPoint(dropoff)) return null;
  return { pickup: { lat: pickup.lat, lng: pickup.lng }, dropoff: { lat: dropoff.lat, lng: dropoff.lng },
    pickupLabel: pickup.label || 'Pinned pickup', dropoffLabel: dropoff.label || 'Pinned drop-off', category, terminalId };
}

export function bookingReady({ online, busy, dataReady, pollingError, quoteStatus, reviewQuoteId, quoteId }) {
  return online && !busy && dataReady && !pollingError && quoteStatus === 'ready' && !!quoteId && reviewQuoteId === quoteId;
}
