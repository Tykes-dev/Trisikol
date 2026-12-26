import { useRef, useState } from 'react';
import { useAuth } from './AuthContext';
import { api } from '../../services/api';
import './profile.css';

export default function PasswordChangeGate() {
  const { signOut } = useAuth();
  const [currentPassword, setCurrent] = useState('');
  const [newPassword, setNew] = useState('');
  const [confirmation, setConfirmation] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const locked = useRef(false);
  async function submit(event) {
    event.preventDefault(); if (locked.current) return;
    if (newPassword !== confirmation) { setError('New passwords do not match.'); return; }
    locked.current = true; setBusy(true); setError('');
    try {
      await api('/auth/password', { method: 'POST', body: { currentPassword, newPassword } });
      setCurrent(''); setNew(''); setConfirmation('');
      window.dispatchEvent(new Event('auth-expired'));
    } catch (failure) { setError(failure.message); }
    finally { locked.current = false; setBusy(false); }
  }
  return <main className="email-action-page"><section className="profile-settings" aria-label="Change temporary password">
    <h1>Choose your own password</h1><p>Your administrator reset this account. The temporary password expires after 30 minutes and cannot be used for trips or account edits. Choose a private password, then sign in again.</p>
    <form onSubmit={submit}>
      <label className="field">Temporary password<input required type="password" autoComplete="current-password" value={currentPassword} disabled={busy} onChange={event => setCurrent(event.target.value)} /></label>
      <label className="field">New password<input required type="password" autoComplete="new-password" minLength={12} maxLength={72} value={newPassword} disabled={busy} onChange={event => setNew(event.target.value)} /></label>
      <label className="field">Confirm new password<input required type="password" autoComplete="new-password" minLength={12} maxLength={72} value={confirmation} disabled={busy} onChange={event => setConfirmation(event.target.value)} /></label>
      <p>Use at least 12 characters, at most 72 UTF-8 bytes, and a different password from the temporary one.</p>
      {error && <p role="alert">{error}</p>}
      <button type="submit" disabled={busy}>{busy ? 'Saving…' : 'Save password & sign out'}</button>
    </form><button type="button" disabled={busy} onClick={() => signOut().catch(failure => setError(failure.message))}>Sign out</button>
  </section></main>;
}
