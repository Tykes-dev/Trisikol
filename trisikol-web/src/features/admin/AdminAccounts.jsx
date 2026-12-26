import { useRef, useState } from 'react';
import { api } from '../../services/api';
import usePolling from '../rides/usePolling';
import { AdminButton, AdminDialog } from './AdminUi';
import { createRequestKey } from '../../services/idempotency';

function RecoveryDialog({ account, action, onClose, onBusy, onSaved }) {
  const [currentPassword, setPassword] = useState('');
  const [reason, setReason] = useState('');
  const [email, setEmail] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [result, setResult] = useState(null);
  const locked = useRef(false);
  const requestKey = useRef(null);
  const reset = action === 'reset-password';
  async function submit(event) {
    event.preventDefault(); if (locked.current) return;
    locked.current = true; setBusy(true); onBusy(true); setError('');
    try {
      if (!requestKey.current) requestKey.current = createRequestKey();
      const response = await api(`/admin/accounts/${account.id}/${action}`, {
        method: reset ? 'POST' : 'PUT', idempotencyKey: requestKey.current,
        body: { currentPassword, reason, ...(reset ? {} : { email }) },
      });
      setPassword(''); setReason(''); setEmail(''); setResult(response); onSaved();
    } catch (failure) { setPassword(''); setError(failure.message); }
    finally { locked.current = false; setBusy(false); onBusy(false); }
  }
  return <AdminDialog title={reset ? 'Reset user password' : 'Request replacement email'} busy={busy} onClose={onClose}>
    <p><strong>{account.name}</strong> · {account.role}<br />{account.mobile} · Account #{account.id}</p>
    {result ? <div role="status" className="admin-recovery-result">{reset ? <>
      <h3>Temporary password — shown once</h3><code>{result.temporaryPassword}</code>
      <p>Expires: {new Date(result.expiresAt).toLocaleString()}. Deliver privately only after confirming the user’s identity. Closing this dialog discards this display; the password cannot be retrieved later.</p>
      <p>The user must choose their own password before using the app. Previous sessions and recovery links are invalidated. Never paste this password into the audit reason or a public message.</p>
    </> : <><h3>Verification requested</h3><p>The replacement stays pending until the user confirms the inbox link. The previous verified address remains the recovery address until then. Accepted does not guarantee inbox delivery.</p></>}
      <AdminButton onClick={onClose}>Done</AdminButton>
    </div> : <form className="admin-form" onSubmit={submit}>
      <p>{reset ? 'This creates a random 30-minute temporary password. It does not delete quotes, trips or earnings.' : 'This sends a verification request, not an immediate verified-email change. Never use it to bypass identity checks.'}</p>
      <p>Confirm identity outside this app first. Finish/cancel active trips before recovery. {reset ? 'A queued driver is removed from the waiting queue with an audit record, then must rejoin after choosing a private password.' : 'Leave the driver queue before replacing an email.'} Accounts and roles of other administrators cannot be changed here.</p>
      {!reset && <label className="field">Replacement email<input type="email" required maxLength={254} autoComplete="off" disabled={busy} value={email} onChange={event => setEmail(event.target.value)} /></label>}
      <label className="field">Recovery reason / identity check<textarea required minLength={10} maxLength={250} disabled={busy} value={reason} onChange={event => setReason(event.target.value)} /><small>10–250 characters. Do not include passwords, tokens or private documents.</small></label>
      <label className="field">Your administrator password<input required type="password" autoComplete="current-password" disabled={busy} value={currentPassword} onChange={event => setPassword(event.target.value)} /></label>
      {error && <p role="alert" className="admin-notice admin-notice--error">{error} If the response was interrupted after a reset, check history before retrying; the previous password may already be invalid.</p>}
      <AdminButton type="submit" disabled={busy}>{busy ? 'Saving…' : reset ? 'Confirm password reset' : 'Send replacement verification'}</AdminButton>
    </form>}
  </AdminDialog>;
}

function SecurityHistory({ account, onClose }) {
  const path = `/admin/accounts/${account.id}/security-events`;
  const result = usePolling([path], 15000);
  return <AdminDialog title="Account recovery audit" onClose={onClose}>
    <p>{account.name} · {account.mobile} · latest 50 actions</p>
    {result.error && <p role="alert">{result.error}<AdminButton onClick={result.refresh}>Retry</AdminButton></p>}
    {!result.data && !result.error && <p role="status">Loading audit…</p>}
    {result.data && !result.data[path].length && <p>No administrator recovery actions recorded.</p>}
    {result.data?.[path].map(event => <article className="admin-audit" key={event.id}><h3>{event.eventType.replaceAll('_', ' ')}</h3><p>{event.reason}</p><small>Admin #{event.actorId} · {new Date(event.occurredAt).toLocaleString()}</small></article>)}
  </AdminDialog>;
}

export default function AdminAccounts({ onBusyChange }) {
  const [search, setSearch] = useState('');
  const [role, setRole] = useState('ALL');
  const [query, setQuery] = useState({ search: '', role: 'ALL', page: 0 });
  const [dialog, setDialog] = useState(null);
  const [busy, setBusy] = useState(false);
  const path = `/admin/accounts?${new URLSearchParams(query)}`;
  const result = usePolling([path], 15000);
  const page = result.data?.[path];
  const writable = !!page && !result.stale && !result.error && !busy;
  function busyChanged(value) { setBusy(value); onBusyChange(value); }
  return <section className="admin-panel">
    <div className="admin-panel-heading"><div><h2>Passenger & driver accounts</h2><p>Administrator-assisted recovery · paged results · no password lookup or role/mobile changes</p></div></div>
    <form className="admin-account-search" onSubmit={event => { event.preventDefault(); setQuery({ search: search.trim(), role, page: 0 }); result.refresh(); }}>
      <label className="field">Name or mobile<input type="search" maxLength={100} disabled={busy} value={search} onChange={event => setSearch(event.target.value)} /></label>
      <label className="field">Account role<select disabled={busy} value={role} onChange={event => setRole(event.target.value)}><option value="ALL">Passengers & drivers</option><option value="PASSENGER">Passengers</option><option value="DRIVER">Drivers</option></select></label>
      <AdminButton type="submit" disabled={busy}>Search / refresh</AdminButton>
    </form>
    {result.error && <p role="alert" className="admin-notice admin-notice--error">{result.error}</p>}
    {!page && !result.error && <p role="status">Loading accounts…</p>}
    {page && result.stale && <p role="status">Waiting for current account information before allowing changes…</p>}
    {page && !page.accounts.length && <p>No matching passenger or driver accounts.</p>}
    <div className="admin-account-grid">{page?.accounts.map(account => <article className="admin-driver-card" key={account.id}>
      <h3>{account.name}</h3><p>{account.role} · {account.mobile} · #{account.id}</p>
      <p className="admin-account-email">Verified email: {account.email || 'Not set'}<br />Pending email: {account.pendingEmail || 'None'}</p>
      {account.passwordChangeRequired && <p className="admin-notice">Password change required; request a new reset if the temporary password expired.</p>}
      <div className="admin-account-actions"><AdminButton disabled={!writable} onClick={() => setDialog({ account, action: 'reset-password' })}>Reset password</AdminButton>
        <AdminButton variant="secondary" disabled={!writable || account.passwordChangeRequired} onClick={() => setDialog({ account, action: 'email' })}>Replace email</AdminButton>
        <AdminButton variant="secondary" disabled={busy} onClick={() => setDialog({ account, action: 'history' })}>Recovery history</AdminButton></div>
    </article>)}</div>
    {page && <div className="admin-account-actions"><AdminButton disabled={busy || query.page === 0} onClick={() => setQuery({ ...query, page: query.page - 1 })}>Previous</AdminButton><span>Page {query.page + 1}</span><AdminButton disabled={busy || !page.hasNext} onClick={() => setQuery({ ...query, page: query.page + 1 })}>Next</AdminButton></div>}
    {dialog && (dialog.action === 'history' ? <SecurityHistory account={dialog.account} onClose={() => setDialog(null)} /> : <RecoveryDialog key={`${dialog.account.id}-${dialog.action}`} {...dialog} onClose={() => setDialog(null)} onBusy={busyChanged} onSaved={result.refresh} />)}
  </section>;
}
