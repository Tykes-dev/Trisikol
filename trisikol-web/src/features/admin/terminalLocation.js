// Match the backend's seven-decimal coordinate precision before saving a map pin.
export function terminalPoint(latitude, longitude) {
  if ([latitude, longitude].some((value) => value == null || String(value).trim() === '')) return null;
  const lat = Number(latitude), lng = Number(longitude);
  if (!Number.isFinite(lat) || !Number.isFinite(lng) || Math.abs(lat) > 90 || Math.abs(lng) > 180) return null;
  return { latitude: Number(lat.toFixed(7)), longitude: Number(lng.toFixed(7)) };
}
