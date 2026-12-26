import { readFile, writeFile } from 'node:fs/promises';
import { pathToFileURL } from 'node:url';

export function backendOrigin(value) {
  let url;
  try { url = new URL(value); } catch { throw new Error('Use the public HTTPS backend origin.'); }
  if (url.protocol !== 'https:' || url.username || url.password || url.pathname !== '/' || url.search || url.hash ||
      url.hostname === 'localhost' || url.hostname.endsWith('.localhost') || url.hostname.endsWith('.invalid') ||
      !url.hostname.includes('.') || /^[\d.]+$/.test(url.hostname) || url.hostname.includes(':')) {
    throw new Error('Use a public HTTPS backend hostname without credentials, path, query or fragment.');
  }
  return url.origin;
}

export function configure(config, value) {
  const origin = backendOrigin(value);
  if (config.rewrites?.[0]?.source !== '/api/:path*') throw new Error('Expected the API rewrite first. Review vercel.json manually.');
  return { ...config, rewrites: config.rewrites.map((rule, index) => index === 0 ? { ...rule, destination: `${origin}/api/:path*` } : rule) };
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  try {
    if (process.argv.length !== 3) throw new Error('Usage: node scripts/configure-vercel.mjs https://YOUR-BACKEND-HOST');
    const file = new URL('../trisikol-web/vercel.json', import.meta.url);
    const result = configure(JSON.parse(await readFile(file, 'utf8')), process.argv[2]);
    await writeFile(file, `${JSON.stringify(result, null, 2)}\n`);
    console.log('Updated only the public API destination in trisikol-web/vercel.json. No deployment or network call performed.');
  } catch (error) { console.error(error.message); process.exitCode = 1; }
}
