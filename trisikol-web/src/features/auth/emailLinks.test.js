import test from 'node:test';
import assert from 'node:assert/strict';
import { parseEmailLink } from './emailLinks.js';

test('verification and reset links accept only a single valid purpose and 256-bit bearer token', () => {
  const token = 'a'.repeat(43);
  assert.deepEqual(parseEmailLink(`#purpose=verify&token=${token}`), { purpose: 'verify', token });
  assert.deepEqual(parseEmailLink(`#purpose=reset&token=${token}`), { purpose: 'reset', token });
  for (const input of ['', '#purpose=login&token=' + token, '#purpose=verify&token=short',
    `#purpose=verify&token=${token}&token=${token}`, `#purpose=verify&purpose=reset&token=${token}`,
    '#purpose=verify&token=%3Cscript%3E']) assert.equal(parseEmailLink(input), null);
});
