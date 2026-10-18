import { readFile, stat } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import { join } from 'node:path';

const root = fileURLToPath(new URL('../trisikol-web/dist/', import.meta.url));
const manifest = JSON.parse(await readFile(join(root, '.vite/manifest.json'), 'utf8'));
function dependencies(key, seen = new Set()) {
  if (seen.has(key)) return seen;
  if (!manifest[key]) throw new Error(`Missing manifest entry: ${key}`);
  seen.add(key);
  for (const dependency of manifest[key].imports || []) dependencies(dependency, seen);
  return seen;
}
const loginKeys = dependencies('src/pages/Login.jsx');
let loginBytes = 0;
for (const key of loginKeys) {
  if (manifest[key].file.endsWith('.js')) loginBytes += (await stat(join(root, manifest[key].file))).size;
}
const logo = manifest['src/assets/trisikol-logo.webp'];
if (!logo) throw new Error('Optimized WebP logo is missing.');
const logoBytes = (await stat(join(root, logo.file))).size;
for (const key of loginKeys) {
  if (/PassengerHome|DriverTerminal|AdminDashboard|^_trips-/.test(key)) throw new Error('Login eagerly loads role/map code.');
}
console.log(`Login JavaScript including static dependencies: ${loginBytes.toLocaleString()} bytes (baseline monolith: 615,000 bytes)`);
console.log(`Logo: ${logoBytes.toLocaleString()} bytes (original: 2,895,777 bytes)`);
if (loginBytes > 350_000) throw new Error('Login JavaScript exceeds the 350 KB uncompressed budget.');
if (logoBytes > 100_000) throw new Error('Logo exceeds the 100 KB budget.');
console.log('Performance budgets: PASS. Byte budgets are not physical-device timing measurements.');
