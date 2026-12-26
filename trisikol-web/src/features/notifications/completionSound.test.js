import test from 'node:test';
import assert from 'node:assert/strict';
import { createCompletionCursor, playCompletionSound } from './completionSound.js';
import { validatePhoto } from '../auth/profilePhoto.js';

test('completion sound ignores history, duplicates, read-state changes, and non-completion events', () => {
  const cursor = createCompletionCursor();
  assert.equal(cursor.observe([{ id: 7, title: 'Trip completed' }]), false);
  assert.equal(cursor.observe([{ id: 7, title: 'Trip completed', readAt: 'now' }]), false);
  assert.equal(cursor.observe([{ id: 8, title: 'Trip accepted' }]), false);
  assert.equal(cursor.observe([{ id: 9, title: 'Trip completed' }]), true);
  assert.equal(cursor.observe([{ id: 9, title: 'Trip completed' }]), false);
  assert.equal(cursor.observe([{ id: 6, title: 'Trip completed' }]), false);
  assert.equal(cursor.observe([{ id: 10, title: 'Trip completed' }, { id: 11, title: 'Trip completed' }]), true);
  assert.equal(playCompletionSound(), false);
});
test('profile photo client validation allows only bounded JPEG and PNG files', () => {
  for (const type of ['image/jpeg', 'image/png']) assert.doesNotThrow(() => validatePhoto({ type, size: 100 }));
  for (const file of [null, { type: 'image/svg+xml', size: 100 }, { type: 'image/jpeg', size: 0 }, { type: 'image/png', size: 6000000 }]) assert.throws(() => validatePhoto(file));
});
