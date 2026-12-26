import { useRef, useState } from 'react';
import { useAuth } from './AuthContext';
import { api } from '../../services/api';
import { preparePhoto } from './profilePhoto';
import Avatar from './Avatar';
import Button from '../../components/common/Button';
import EmailSettings from './EmailSettings';

export default function ProfileEditor() {
  const { user, updateProfile, refreshProfile } = useAuth();
  const [name, setName] = useState(user.name);
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState('');
  const [failure, setFailure] = useState('');
  const [currentPassword, setCurrentPassword] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [confirmation, setConfirmation] = useState('');
  const locked = useRef(false);
  async function perform(action, success) {
    if (locked.current) return;
    locked.current = true; setBusy(true); setMessage(''); setFailure('');
    try { await action(); setMessage(success); }
    catch (error) { setFailure(error.message || 'Unable to save. Please retry.'); }
    finally { locked.current = false; setBusy(false); }
  }
  async function upload(event) {
    const file = event.target.files?.[0]; event.target.value = '';
    if (!file) return;
    await perform(async () => {
      const data = new FormData(); data.append('image', await preparePhoto(file), 'profile.jpg');
      await api('/auth/avatar', { method: 'PUT', body: data }); await refreshProfile();
    }, 'Profile photo saved.');
  }
  async function password(event) {
    event.preventDefault();
    if (newPassword !== confirmation) { setFailure('New passwords do not match.'); return; }
    await perform(async () => {
      await api('/auth/password', { method: 'POST', body: { currentPassword, newPassword } });
      setCurrentPassword(''); setNewPassword(''); setConfirmation('');
      window.dispatchEvent(new Event('auth-expired'));
    }, 'Password changed. Sign in again.');
  }
  return <section className="profile-settings" aria-label="Account settings">
    <div className="profile-photo-panel"><Avatar user={user} size="large" /><div><h2>Profile photo</h2>
      <p>Use a clear photo. This is not identity verification.</p>
      <label className="profile-upload">Change photo<input aria-label="Upload profile photo" type="file" accept="image/jpeg,image/png" disabled={busy} onChange={upload} /></label>
      {user.avatarUpdatedAt && <button type="button" disabled={busy} onClick={() => perform(async () => {
        await api('/auth/avatar', { method: 'DELETE' }); await refreshProfile();
      }, 'Profile photo removed.')}>Remove photo</button>}
      <small>JPEG/PNG, up to 5 MB. Cropped to a square; image metadata is removed before storage.</small>
    </div></div>
    {message && <p className="profile-success" role="status">{message}</p>}
    {failure && <p className="profile-error" role="alert">{failure}</p>}
    <form onSubmit={(event) => { event.preventDefault(); perform(() => updateProfile(name), 'Profile saved.'); }}>
      <h2>Personal details</h2><label className="field">Display name<input required autoComplete="name" maxLength={100} disabled={busy} value={name} onChange={(event) => setName(event.target.value)} /></label>
      <label className="field">Sign-in mobile number<input readOnly value={user.mobile} aria-describedby="mobile-safety-note" /></label>
      <small id="mobile-safety-note">Mobile changes stay locked until phone verification is connected. Role and driver/vehicle details cannot be self-edited here.</small>
      <Button type="submit" disabled={busy}>Save details</Button>
    </form>
    <EmailSettings />
    <form onSubmit={password}><h2>Account security</h2>
      <p>Changing your password signs you out and revokes other sessions on their next request.</p>
      <label className="field">Current password<input required type="password" autoComplete="current-password" value={currentPassword} disabled={busy} onChange={(event) => setCurrentPassword(event.target.value)} /></label>
      <label className="field">New password<input required type="password" autoComplete="new-password" minLength={12} maxLength={72} value={newPassword} disabled={busy} onChange={(event) => setNewPassword(event.target.value)} /></label>
      <label className="field">Confirm new password<input required type="password" autoComplete="new-password" minLength={12} maxLength={72} value={confirmation} disabled={busy} onChange={(event) => setConfirmation(event.target.value)} /></label>
      <small>At least 12 characters, maximum 72 UTF-8 bytes. Use a unique password.</small>
      <Button type="submit" disabled={busy}>Change password & sign out</Button>
    </form>
    <p className="profile-safety-note">Never share OTPs or passwords with drivers. Profile photos and names are self-reported; this app does not claim identity verification or emergency-response support.</p>
  </section>;
}
