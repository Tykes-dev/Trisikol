import test, { afterEach } from 'node:test';
import assert from 'node:assert/strict';
import { api } from './api.js';
import { requestScope } from './requestScope.js';

const originalFetch = globalThis.fetch;
const originalNavigator = Object.getOwnPropertyDescriptor(globalThis, 'navigator');
const originalWindow = globalThis.window;
afterEach(() => {
  globalThis.fetch = originalFetch;
  if (originalNavigator) Object.defineProperty(globalThis, 'navigator', originalNavigator); else delete globalThis.navigator;
  if (originalWindow) globalThis.window = originalWindow; else delete globalThis.window;
});
const json = (data, status = 200) => new Response(JSON.stringify(data), { status, headers: { 'Content-Type': 'application/json' } });

test('a manual recovery retry keeps its request key, CSRF and credentials without automatic replay', async () => {
  const calls=[]; const key='550e8400-e29b-41d4-a716-446655440000';
  globalThis.fetch=async (url,options) => {
    calls.push({url,options});
    if (url.endsWith('/csrf')) return json({headerName:'X-CSRF-TOKEN',token:'synthetic'});
    return json({message:'This recovery request was already processed.'},409);
  };
  for (let attempt=0;attempt<2;attempt++) await assert.rejects(api('/admin/accounts/1/reset-password',{
    method:'POST',body:{currentPassword:'synthetic-only',reason:'Synthetic recovery reason'},idempotencyKey:key,
  }), error => error.status===409);
  const writes=calls.filter(call=>call.options.method==='POST');
  assert.equal(writes.length,2);
  assert.equal(calls.length,4);
  for (const call of writes) {
    assert.equal(call.options.headers['Idempotency-Key'],key);
    assert.equal(call.options.headers['X-CSRF-TOKEN'],'synthetic');
    assert.equal(call.options.credentials,'include');
  }
});

test('invalid recovery keys fail before CSRF or network requests', async () => {
  globalThis.fetch=async()=>{throw new Error('Unexpected network request');};
  await assert.rejects(api('/admin/accounts/1/reset-password',{method:'POST',idempotencyKey:'bad-key'}),/Invalid recovery request key/);
});

test('forced-password-change response refreshes account state without retrying the request', async () => {
  const events = []; let calls = 0;
  globalThis.window = { dispatchEvent: event => events.push(event.type) };
  globalThis.fetch = async () => { calls++; return json({ code: 'PASSWORD_CHANGE_REQUIRED', message: 'Change temporary password.' }, 403); };
  await assert.rejects(api('/passenger/rides'), error => error.status === 403 && error.message === 'Change temporary password.');
  assert.equal(calls, 1);
  assert.deepEqual(events, ['password-change-required']);
});

test('photo FormData preserves browser multipart boundaries and includes CSRF', async () => {
  const calls = []; const body = new FormData(); body.append('image', new Blob(['synthetic'], { type: 'image/jpeg' }), 'profile.jpg');
  globalThis.fetch = async (url, options) => { calls.push({ url, options }); return calls.length === 1 ? json({ headerName: 'X-CSRF-TOKEN', token: 'test' }) : json({}); };
  await api('/auth/avatar', { method: 'PUT', body });
  assert.equal(calls[1].options.body, body);
  assert.equal(calls[1].options.headers['Content-Type'], undefined);
  assert.equal(calls[1].options.headers['X-CSRF-TOKEN'], 'test');
});

test('mutations include CSRF and credentials; form login is encoded, never retried automatically', async () => {
  const calls = [];
  globalThis.fetch = async (url, options) => {
    calls.push({ url, options });
    return calls.length === 1 ? json({ headerName: 'X-CSRF-TOKEN', token: 'test-token' }) : new Response(null, { status: 204 });
  };
  assert.equal(await api('/auth/login', { method: 'POST', form: true, body: { mobile: '09990000001', password: 'synthetic + &' } }), null);
  assert.equal(calls.length, 2); assert.equal(calls[1].options.credentials, 'include');
  assert.equal(calls[1].options.headers['X-CSRF-TOKEN'], 'test-token');
  assert.equal(new URLSearchParams(calls[1].options.body).get('password'), 'synthetic + &');
  assert.equal(calls[0].options.signal, calls[1].options.signal);
});
test('offline mutations stop before a network request', async () => {
  Object.defineProperty(globalThis, 'navigator', { value: { onLine: false }, configurable: true });
  let calls = 0; globalThis.fetch = async () => { calls++; return json({}); };
  await assert.rejects(api('/passenger/rides', { method: 'POST', body: { quoteId: 'test' } }), /offline/);
  assert.equal(calls, 0);
});
test('cancelled quote cannot proceed from CSRF to mutation', async () => {
  const controller = new AbortController(); let calls = 0;
  globalThis.fetch = async () => { calls++; controller.abort(); return json({ headerName: 'X-CSRF-TOKEN', token: 'test' }); };
  await assert.rejects(api('/passenger/quotes', { method: 'POST', body: {}, signal: controller.signal }), { name: 'AbortError' });
  assert.equal(calls, 1);
});
test('pre-cancelled request performs no fetch', async () => {
  const controller = new AbortController(); controller.abort(); let calls = 0;
  globalThis.fetch = async () => { calls++; return json({}); };
  await assert.rejects(api('/terminals', { signal: controller.signal }), { name: 'AbortError' }); assert.equal(calls, 0);
});
test('401 expires session once without leaking response details', async () => {
  let expired = 0; globalThis.window = { dispatchEvent(event) { if (event.type === 'auth-expired') expired++; } };
  globalThis.fetch = async () => json({}, 401);
  await assert.rejects(api('/passenger/rides'), { status: 401 }); assert.equal(expired, 1);
});
test('network failure is readable and does not replay the failed request', async () => {
  let calls = 0; globalThis.fetch = async () => { calls++; throw new TypeError('synthetic network failure'); };
  await assert.rejects(api('/terminals'), /Cannot reach the server/); assert.equal(calls, 1);
});
test('request scope bounds time and supports caller cancellation without AbortSignal.any', async () => {
  const scope = requestScope(undefined, 5);
  await new Promise((resolve) => setTimeout(resolve, 15)); assert.equal(scope.signal.reason.name, 'TimeoutError'); scope.dispose();
  const caller = new AbortController(); const next = requestScope(caller.signal);
  caller.abort(); assert.equal(next.signal.aborted, true); next.dispose();
});
