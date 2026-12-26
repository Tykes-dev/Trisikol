import { useAuth } from './AuthContext';
import EmailSettings from './EmailSettings';
import './profile.css';

export default function EmailVerificationGate() {
  const { signOut } = useAuth();
  return <main className="email-action-page"><section className="profile-settings" aria-label="Verify email before booking">
    <header><h1>One more step before your first ride</h1>
      <p>Confirm the link sent to your email, then refresh the verification status below. Phone-number sign-in remains unchanged.</p>
      <button type="button" onClick={() => signOut().catch(() => {})}>Sign out</button></header>
    <EmailSettings />
  </section></main>;
}
