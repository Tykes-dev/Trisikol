export const validRequestKey = value => typeof value === 'string' && /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/.test(value);

// One key per explicitly opened recovery dialog, retained across manual retries.
// Never store a password or replay a request automatically.
export function createRequestKey() {
  if (!globalThis.crypto?.randomUUID) throw new Error('This browser cannot create a secure recovery request. Use a current browser over HTTPS or localhost.');
  return globalThis.crypto.randomUUID();
}
