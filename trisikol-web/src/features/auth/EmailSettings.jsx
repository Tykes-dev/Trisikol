import { useEffect, useState } from 'react';
import { useAuth } from './AuthContext';
import { api } from '../../services/api';

export default function EmailSettings() {
  const { user, refreshProfile } = useAuth();
  const [available, setAvailable] = useState(null);
  const [email, setEmail] = useState(user.pendingEmail || user.email || '');
  const [password, setPassword] = useState('');
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState('');
  const [error, setError] = useState('');
  useEffect(() => {
    let active = true;
    api('/auth/email-info').then(info => { if (active) setAvailable(info.available); })
      .catch(() => { if (active) setError('Unable to check email delivery.'); });
    return () => { active = false; };
  }, []);
  async function perform(resend, event) {
    event?.preventDefault(); if (busy) return;
    setBusy(true); setMessage(''); setError('');
    try {
      const result = await api(resend ? '/auth/email/resend' : '/auth/email', {
        method: resend ? 'POST' : 'PUT', ...(resend ? {} : { body: { email, currentPassword: password } }),
      });
      setPassword(''); await refreshProfile(); setMessage(result.message);
    } catch (failure) { setError(failure.message); }
    finally { setBusy(false); }
  }
  return <form className="email-settings" onSubmit={event => perform(false, event)} aria-label="Email verification and recovery">
    <h2>Email & recovery</h2>
    <p>{user.email ? `Verified recovery email: ${user.email}` : 'No verified recovery email yet.'}</p>
    {user.pendingEmail && <p>Awaiting confirmation: {user.pendingEmail}. {user.email ? 'Your current recovery address stays active until the replacement is verified.' : 'Unverified addresses cannot recover an account.'}</p>}
    {user.emailVerificationRequired && !user.email && <p role="alert">Verify your email before requesting fares or booking a ride.</p>}
    {available === null && <p>Checking email delivery availability…</p>}
    {available === false && <p>Email sending is disabled. No verification or recovery email will be sent. Existing account access is unchanged.</p>}
    {message && <p role="status" className="profile-success">{message}</p>}
    {error && <p role="alert" className="profile-error">{error}</p>}
    {user.pendingEmail && <button type="button" disabled={busy || !available} onClick={() => perform(true)}>Resend verification email</button>}
    <button type="button" disabled={busy} onClick={() => performRefresh()}>Refresh verification status</button>
    <details open={!user.pendingEmail && !user.email}><summary>Add or change recovery email</summary>
      <label className="field">Email address<input required type="email" autoComplete="email" maxLength={254} value={email} onChange={event => setEmail(event.target.value)} disabled={busy || !available} /></label>
      <label className="field">Current password to add/change email<input required type="password" autoComplete="current-password" value={password} onChange={event => setPassword(event.target.value)} disabled={busy || !available} /></label>
      <button type="submit" disabled={busy || !available}>Send verification link</button>
    </details>
    <small>Links last 15 minutes. Wait at least one minute between requests. Email changes require your current password; mobile and role stay unchanged.</small>
  </form>;
  async function performRefresh() {
    setBusy(true); setError('');
    try { await refreshProfile(); setMessage('Verification status refreshed.'); }
    catch (failure) { setError(failure.message); }
    finally { setBusy(false); }
  }
}
