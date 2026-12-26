import { useEffect, useRef, useState } from 'react';
import { useAuth } from '../auth/AuthContext';
import { createCompletionCursor, playCompletionSound, unlockCompletionSound } from './completionSound';
import usePolling from '../rides/usePolling';
import { api } from '../../services/api';

export default function useNotifications() {
  const { user } = useAuth();
  const soundKey = `trisikol-sound-${user.id}`;
  const [soundEnabled, setSoundEnabled] = useState(() => { try { return localStorage.getItem(soundKey) === '1'; } catch { return false; } });
  const [soundError, setSoundError] = useState('');
  const cursor = useRef(createCompletionCursor());
  const marking = useRef(false);
  const result = usePolling(['/notifications'], 5000);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const inbox = result.data?.['/notifications'];
  useEffect(() => {
    if (inbox && cursor.current.observe(inbox.items) && soundEnabled) {
      try { playCompletionSound(); } catch { /* Sound must never block trip updates. */ }
    }
  }, [inbox, soundEnabled]);
  useEffect(() => {
    // After reload browsers require another gesture, even if the preference persists.
    if (!soundEnabled) return;
    const unlock = () => { unlockCompletionSound().catch(() => {}); };
    window.addEventListener('pointerdown', unlock, { once: true });
    window.addEventListener('keydown', unlock, { once: true });
    return () => { window.removeEventListener('pointerdown', unlock); window.removeEventListener('keydown', unlock); };
  }, [soundEnabled]);
  async function setSound(enabled) {
    setSoundError('');
    try {
      if (enabled) await unlockCompletionSound();
      setSoundEnabled(enabled);
      try { localStorage.setItem(soundKey, enabled ? '1' : '0'); } catch { /* Session-only preference is still useful. */ }
      if (enabled) playCompletionSound();
    } catch (failure) { setSoundError(failure.message); }
  }
  async function testSound() {
    setSoundError('');
    try { await unlockCompletionSound(); playCompletionSound(); }
    catch (failure) { setSoundError(failure.message); }
  }
  async function mark(id) {
    if (marking.current) return;
    marking.current = true;
    setBusy(true); setError('');
    try { await api(id ? `/notifications/${id}/read` : '/notifications/read-all', { method: 'POST' }); result.refresh(); }
    catch (failure) { setError(failure.message); }
    finally { marking.current = false; setBusy(false); }
  }
  return { ...result, inbox, error: error || result.error, busy, mark, soundEnabled, soundError, setSound, testSound };
}
