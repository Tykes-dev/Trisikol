export function createLatestRequest() {
  let revision = 0;
  return { begin: () => ++revision, invalidate: () => { revision++; }, isCurrent: (token) => token === revision };
}

// Synchronous: React busy state alone cannot block two events before the next render.
export function createSubmissionLock() {
  let locked = false;
  return { acquire() { if (locked) return false; locked = true; return true; }, release() { locked = false; } };
}
