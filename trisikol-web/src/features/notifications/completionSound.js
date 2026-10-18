let context;
export function createCompletionCursor() {
  let highest = null;
  return { observe(items) {
    const next = Math.max(0, ...items.map((item) => item.id));
    if (highest === null) { highest = next; return false; }
    const completed = items.some((item) => item.id > highest && item.title === 'Trip completed');
    highest = Math.max(highest, next);
    return completed;
  } };
}
export async function unlockCompletionSound() {
  const Audio = globalThis.AudioContext || globalThis.webkitAudioContext;
  if (!Audio) throw new Error('Sound is not supported by this browser. Visual alerts remain available.');
  context ||= new Audio();
  if (context.state === 'suspended') await context.resume();
  if (context.state !== 'running') throw new Error('Tap Test sound to allow audio in this browser.');
}
export function playCompletionSound() {
  if (!context || context.state !== 'running' || globalThis.document?.visibilityState === 'hidden') return false;
  for (const [index, frequency] of [660, 880].entries()) {
    const oscillator = context.createOscillator(), gain = context.createGain();
    const start = context.currentTime + index * 0.16;
    oscillator.type = 'sine'; oscillator.frequency.value = frequency;
    gain.gain.setValueAtTime(0.0001, start);
    gain.gain.exponentialRampToValueAtTime(0.10, start + 0.02);
    gain.gain.exponentialRampToValueAtTime(0.0001, start + 0.25);
    oscillator.connect(gain); gain.connect(context.destination);
    oscillator.onended = () => { oscillator.disconnect(); gain.disconnect(); };
    oscillator.start(start); oscillator.stop(start + 0.26);
  }
  return true;
}
