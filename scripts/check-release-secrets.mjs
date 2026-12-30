import { execFileSync } from 'node:child_process';
import { readFile, lstat } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import { resolve } from 'node:path';

const root = fileURLToPath(new URL('../', import.meta.url));
const names = execFileSync('git', ['ls-files', '--cached', '--others', '--exclude-standard', '-z'], { cwd: root, encoding: 'utf8' }).split('\0').filter(Boolean);
const patterns = [
  ['Aiven credential', /AVNS_[A-Za-z0-9]{16,}/],
  ['Neon API key', /napi_[A-Za-z0-9_-]{20,}/],
  ['GitHub token', /(?:gh[pousr]_[A-Za-z0-9]{30,}|github_pat_[A-Za-z0-9_]{30,})/],
  ['Google API key', /AIza[A-Za-z0-9_-]{30,}/],
  ['AWS access key', /(?:AKIA|ASIA)[A-Z0-9]{16}/],
  ['private key', /-----BEGIN (?:RSA |EC |OPENSSH )?PRIVATE KEY-----/],
  ['credential-bearing database URI', /(?:mysql|postgres(?:ql)?|mongodb(?:\+srv)?):\/\/[^\s/:]+:[^\s@/]{8,}@/],
];
let findings = 0, checked = 0;
for (const name of new Set(names)) {
  if (/(^|\/)secrets\//i.test(name) || /(^|\/)\.env(?:\..*)?$/.test(name) && !name.endsWith('.example') || /\.(?:p12|pfx|jks|keystore|key)$/i.test(name)) {
    console.error(`Excluded-from-release file present: ${name}`); findings++; continue;
  }
  try {
    const path = resolve(root, name);
    const info = await lstat(path);
    if (!info.isFile() || info.size > 2_000_000) continue;
    const data = await readFile(path);
    if (data.includes(0)) continue;
    checked++;
    for (const [index, line] of data.toString('utf8').split(/\r?\n/).entries()) {
      for (const [label, pattern] of patterns) if (pattern.test(line)) {
        console.error(`${name}:${index + 1}: ${label} pattern (value withheld)`); findings++;
      }
    }
  } catch (error) { if (error.code !== 'ENOENT') throw error; }
}
console.log(`Checked ${checked} release-candidate text files; ${findings} findings. Values were not printed.`);
console.log('Pattern scanning is not proof of no secrets. Review the staged diff and rotate previously exposed credentials. Git history is not scanned.');
if (findings) process.exitCode = 1;
