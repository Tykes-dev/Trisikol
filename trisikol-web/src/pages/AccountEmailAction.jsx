import { useEffect, useState } from 'react';
import { Link, useLocation } from 'react-router-dom';
import { api } from '../services/api';
import { useAuth } from '../features/auth/AuthContext';
import { parseEmailLink } from '../features/auth/emailLinks';
import '../features/auth/profile.css';

export default function AccountEmailAction() {
  const location = useLocation();
  return <EmailActionContent key={location.hash || 'missing-link'} />;
}

function EmailActionContent() {
  const [action, setAction] = useState(() => parseEmailLink(window.location.hash));
  const [purpose] = useState(action?.purpose);
  const [password, setPassword] = useState('');
  const [confirmation, setConfirmation] = useState('');
  const [message, setMessage] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const [done, setDone] = useState(false);
  const { user, refreshProfile } = useAuth();
  useEffect(() => {
    window.history.replaceState(null, '', window.location.pathname);
    const meta = document.createElement('meta'); meta.name = 'referrer'; meta.content = 'no-referrer'; document.head.appendChild(meta);
    return () => meta.remove();
  }, []);
  async function submit(event) {
    event.preventDefault(); if (busy || !action || done) return;
    if (action.purpose === 'reset' && password !== confirmation) { setError('Passwords do not match.'); return; }
    setBusy(true); setError('');
    try {
      await api(`/auth/email/${action.purpose === 'verify' ? 'verify' : 'reset-password'}`, {
        method: 'POST', body: { token: action.token, ...(action.purpose === 'reset' ? { password } : {}) },
      });
      if (action.purpose === 'reset') window.dispatchEvent(new Event('auth-expired'));
      else if (user) await refreshProfile();
      setMessage(action.purpose === 'verify' ? 'Email verified. You can use it for account recovery.' : 'Password reset. Previous sessions are revoked; sign in with your new password.');
      setDone(true); setAction(null); setPassword(''); setConfirmation('');
    } catch (failure) { setError(failure.message); }
    finally { setBusy(false); }
  }
  return <main className="email-action-page"><section className="profile-settings email-action-card" aria-label="Email account action">
    <h1>{purpose === 'reset' ? done ? 'Password reset' : 'Reset your password' : done ? 'Email verified' : 'Verify your email'}</h1>
    {message && <p role="status" className="profile-success">{message}</p>}
    {error && <p role="alert" className="profile-error">{error}</p>}
    {!action && !done && <p role="alert">This link is missing or invalid. Request a new link from Account settings or Forgot password.</p>}
    {action && !done && <form onSubmit={submit}>
      <p>Links expire after 15 minutes and work once. Nothing changes until you confirm below. Only continue if you requested this.</p>
      {action.purpose === 'reset' && <>
        <label className="field">New password<input required type="password" autoComplete="new-password" minLength={12} maxLength={72} disabled={busy} value={password} onChange={event => setPassword(event.target.value)} /></label>
        <label className="field">Confirm new password<input required type="password" autoComplete="new-password" minLength={12} maxLength={72} disabled={busy} value={confirmation} onChange={event => setConfirmation(event.target.value)} /></label>
        <small>At least 12 characters, maximum 72 UTF-8 bytes.</small>
      </>}
      <button className="btn" type="submit" disabled={busy}>{busy ? 'Please wait…' : action.purpose === 'verify' ? 'Confirm email address' : 'Reset password'}</button>
    </form>}
    <Link to={user ? `/${user.role.toLowerCase()}` : '/login'}>{user ? 'Return to the application' : 'Back to sign in'}</Link>
    <p><small>Never share verification or recovery links. Email ownership does not verify a phone number or identity.</small></p>
  </section></main>;
}
