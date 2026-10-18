import { useState } from 'react';
import './notifications.css';

export default function NotificationInbox({ result }) {
  const { inbox, busy, error, mark } = result;
  const [filter, setFilter] = useState('all');
  const items = inbox?.items.filter((item) => filter === 'all' || !item.readAt) || [];
  return <section className="notification-inbox" aria-label="Saved notifications">
    <div className="notification-heading"><div><h2>Your updates</h2><p>Trip activity, clearly in one place.</p></div><span className="notification-count" role="status">{inbox?.unreadCount || 0} unread</span></div>
    <div className="notification-toolbar"><div role="group" aria-label="Filter notifications"><button type="button" aria-pressed={filter === 'all'} onClick={() => setFilter('all')}>All</button><button type="button" aria-pressed={filter === 'unread'} onClick={() => setFilter('unread')}>Unread</button></div>
      <button type="button" disabled={busy || !inbox?.unreadCount} onClick={() => mark()}>Mark all read</button></div>
    <details className="notification-sound"><summary>Sound preferences · {result.soundEnabled ? 'On' : 'Off'}</summary>
      <label><input type="checkbox" checked={result.soundEnabled} onChange={(event) => result.setSound(event.target.checked)} /> Play a gentle sound when a new trip completes</label>
      <button type="button" onClick={result.testSound}>Test sound</button>
      <small>Optional, on this browser only. The app must be open; browsers may require a tap after reopening. Visual alerts always remain available.</small>
      {result.soundError && <p role="alert">{result.soundError}</p>}
    </details>
    {error && <p role="alert">{error} <button onClick={result.refresh}>Retry notifications</button></p>}
    {!inbox && !error && <p role="status">Loading notifications…</p>}
    {inbox && <><div className="notification-list">
      {!items.length && <div className="notification-empty"><span aria-hidden="true">✓</span><h3>{filter === 'unread' ? inbox.unreadCount ? 'No unread alerts in the latest 50' : 'You’re all caught up' : 'No updates yet'}</h3><p>New trip events will appear here.</p></div>}
      {items.map(item => <article className={`notification-item ${item.readAt ? '' : 'notification-item--unread'}`} key={item.id}>
        <span className="notification-symbol" aria-hidden="true">{item.title === 'Trip completed' ? '✓' : /cancel|declin|expir/i.test(item.title) ? '!' : '↗'}</span>
        <div className="notification-copy"><div className="notification-title"><h3>{item.title}</h3>{!item.readAt && <span className="notification-dot" aria-label="Unread" />}</div>
          <p>{item.message}</p><time dateTime={item.createdAt}>{new Date(item.createdAt).toLocaleString('en-PH', { timeZone: 'Asia/Manila', month: 'short', day: 'numeric', hour: 'numeric', minute: '2-digit' })}</time>
          {!item.readAt && <button type="button" disabled={busy} aria-label={`Mark ${item.title} as read`} onClick={() => mark(item.id)}>Mark as read</button>}
        </div>
      </article>)}</div><p className="notification-footnote">Latest 50 saved alerts · In-app updates only. Background push and SMS are not connected.</p></>}
  </section>;
}
