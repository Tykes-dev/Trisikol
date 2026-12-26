import test from 'node:test';
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import { backendOrigin, configure } from './configure-vercel.mjs';

test('backend URL rejects insecure, credential-bearing and non-origin inputs', () => {
  for (const value of ['http://api.example.com', 'https://user:secret@api.example.com', 'https://api.example.com/api',
    'https://api.example.com/?token=secret', 'https://api.example.com/#secret', 'https://localhost',
    'https://127.0.0.1', 'https://api.example.invalid', 'not a url']) assert.throws(() => backendOrigin(value));
  assert.equal(backendOrigin('https://api.example.com/'), 'https://api.example.com');
});

test('API rewrite comes before SPA fallback and preserves paths', async () => {
  const config = JSON.parse(await readFile(new URL('../trisikol-web/vercel.json', import.meta.url), 'utf8'));
  const updated = configure(config, 'https://api.example.com');
  assert.equal(updated.rewrites[0].destination, 'https://api.example.com/api/:path*');
  assert.deepEqual(updated.rewrites.slice(1), config.rewrites.slice(1));
  assert.deepEqual(updated.headers, config.headers);
  const fallback = new RegExp(`^${config.rewrites[1].source}$`);
  for (const path of ['/api', '/api/auth/csrf', '/api/nonexistent']) assert.equal(fallback.test(path), false);
  for (const path of ['/login', '/passenger', '/driver', '/admin', '/account-email']) assert.equal(fallback.test(path), true);
});

test('API responses and service worker have explicit cache policies', async () => {
  const config = JSON.parse(await readFile(new URL('../trisikol-web/vercel.json', import.meta.url), 'utf8'));
  const headers = config.headers.find(rule => rule.source === '/api/:path*').headers;
  assert.equal(headers.find(header => header.key === 'Cache-Control').value, 'private, no-store');
  assert.equal(headers.find(header => header.key === 'Vercel-CDN-Cache-Control').value, 'no-store');
  assert.equal(config.headers.find(rule => rule.source === '/sw.js').headers[0].value, 'no-cache');
});

test('image build never copies test fixtures or the whole workspace', async () => {
  const docker = await readFile(new URL('../Dockerfile', import.meta.url), 'utf8');
  assert.equal(/^COPY\s+\.\s/m.test(docker), false);
  assert.equal(docker.includes('src/test'), false);
  assert.match(docker, /USER 10001:10001/);
  const script = await readFile(new URL('../deployment/start-api.sh', import.meta.url), 'utf8');
  assert.equal(script.includes('\r'), false);
  assert.match(script, /--spring.profiles.active=production/);
  assert.equal(script.includes('set -x'), false);
});
