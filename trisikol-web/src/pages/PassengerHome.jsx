import { useCallback, useEffect, useRef, useState } from 'react';
import { AnimatePresence, motion, useAnimation, useDragControls, useReducedMotion } from 'framer-motion';
import { useAuth } from '../features/auth/AuthContext';
import useLogout from '../features/auth/useLogout';
import { api } from '../services/api';
import Button from '../components/common/Button';
import usePolling from '../features/rides/usePolling';
import useFareQuote from '../features/rides/useFareQuote';
import { TripMap, Category, QuoteStatus, RideCard, FareBreakdown } from '../features/rides/TripUi';
import LocationPicker from '../features/rides/LocationPicker';
import { namedPoint, bookingReady, passengerPickup } from '../features/rides/bookingLocations';
import { createSubmissionLock } from '../features/rides/requestGuards.js';
import { isActive, money } from '../features/rides/format';
import '../features/rides/trips.css';
import './passenger.css';
import ProfileEditor from '../features/auth/ProfileEditor';
import useNotifications from '../features/notifications/useNotifications';
import NotificationInbox from '../features/notifications/NotificationInbox';
import TerminalSuggestions from '../features/rides/TerminalSuggestions.jsx';
import PostTripFeedback from '../features/rides/PostTripFeedback';
import { pendingFeedback } from '../features/rides/postTrip';
import Avatar from '../features/auth/Avatar';

function Icon({ name }) {
  const paths = {
    'menu-2': 'M4 6h16M4 12h16M4 18h16',
    user: 'M8 7a4 4 0 1 0 8 0a4 4 0 1 0-8 0M5 21v-2a5 5 0 0 1 5-5h4a5 5 0 0 1 5 5v2',
    x: 'M6 6l12 12M6 18L18 6',
    'arrow-left': 'M20 12H4M10 6l-6 6l6 6',
    'map-pin': 'M12 22s8-7 8-13a8 8 0 1 0-16 0c0 6 8 13 8 13M9 9a3 3 0 1 0 6 0a3 3 0 1 0-6 0',
    flag: 'M5 22V3M5 4c5-4 9 4 15 0v11c-6 4-10-4-15 0',
    'hand-click': 'M9 13V5a2 2 0 0 1 4 0v7l3-1l4 3v5l-3 3h-6l-6-7a2 2 0 0 1 3-2l1 1M3 5l2 1M6 1l1 2M18 3l-2 2',
    history: 'M3 11a9 9 0 1 1 2 7M3 4v7h7M12 7v5l3 2',
    wallet: 'M20 7V4H6a3 3 0 0 0 0 6h15v11H6a3 3 0 0 1-3-3V7M21 13h-5v5h5M18 15h.01',
    cash: 'M3 5h18v14H3zM9 12a3 3 0 1 0 6 0a3 3 0 1 0-6 0M6 12h.01M18 12h.01',
    logout: 'M9 3H4v18h5M10 12h11M17 8l4 4l-4 4',
    bell: 'M6 17h12l-2-3V8a4 4 0 0 0-8 0v6l-2 3M10 21h4',
  };
  return <i className="passenger-icon" aria-hidden="true"><svg width="1em" height="1em" viewBox="0 0 24 24"
    fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round"><path d={paths[name]} /></svg></i>;
}

function PassengerOverlay({ title, onClose, drawer = false, children }) {
  const panel = useRef(null);
  const reducedMotion = useReducedMotion();
  useEffect(() => {
    const previous = document.activeElement;
    const element = panel.current;
    element.querySelector('button')?.focus();
    function keyboard(event) {
      if (event.key === 'Escape') onClose();
      if (event.key !== 'Tab') return;
      const items = [...element.querySelectorAll('button:not(:disabled), input:not(:disabled), select:not(:disabled), a[href]')];
      const first = items[0]; const last = items[items.length - 1];
      if (event.shiftKey && document.activeElement === first) { event.preventDefault(); last?.focus(); }
      else if (!event.shiftKey && document.activeElement === last) { event.preventDefault(); first?.focus(); }
    }
    element.addEventListener('keydown', keyboard);
    return () => { element.removeEventListener('keydown', keyboard); if (previous?.isConnected) previous.focus(); };
  }, [onClose]);
  return <>
    {drawer && <motion.button className="passenger-scrim" aria-label="Close menu" tabIndex={-1}
      initial={{ opacity: 0 }} animate={{ opacity: 1 }} exit={{ opacity: 0 }} onClick={onClose} />}
    <motion.section ref={panel} id={drawer ? 'passenger-menu' : undefined} role="dialog" aria-modal="true" aria-label={title}
      className={drawer ? 'passenger-drawer' : 'passenger-page'}
      initial={{ opacity: reducedMotion ? 1 : 0, x: reducedMotion ? 0 : drawer ? '-100%' : 28 }} animate={{ opacity: 1, x: 0 }}
      exit={{ opacity: 0, x: reducedMotion ? 0 : drawer ? '-100%' : 24 }}
      transition={reducedMotion ? { duration: 0 } : { type: 'spring', stiffness: 300, damping: 32, mass: 0.8 }}>
      <header className="passenger-page-header"><button className="passenger-icon-button" onClick={onClose}
        aria-label={drawer ? 'Close menu' : 'Back to map'}><Icon name={drawer ? 'x' : 'arrow-left'} /></button><h2>{title}</h2></header>
      <div className="passenger-page-content">{children}</div>
    </motion.section>
  </>;
}

function BookingSheet({ title, subtitle, expanded, setExpanded, onInset, children }) {
  const panel = useRef(null);
  const controls = useAnimation();
  const dragControls = useDragControls();
  const reducedMotion = useReducedMotion();
  useEffect(() => {
    const element = panel.current;
    function resize() {
      const height = element.offsetHeight;
      onInset(expanded ? height : 104);
      controls.start({ y: expanded ? 0 : Math.max(0, height - 104),
        transition: reducedMotion ? { duration: 0 } : { type: 'spring', stiffness: 360, damping: 38 } });
    }
    const observer = new ResizeObserver(resize);
    observer.observe(element); resize();
    return () => observer.disconnect();
  }, [controls, expanded, onInset, reducedMotion]);
  return <motion.section ref={panel} className="passenger-sheet" aria-label="Trip booking"
    animate={controls} drag="y" dragListener={false} dragControls={dragControls}
    dragConstraints={{ top: 0, bottom: 0 }} dragElastic={.08}
    onDragEnd={(_, info) => {
      const next = info.offset.y > 40 ? false : info.offset.y < -40 ? true : expanded;
      setExpanded(next);
      controls.start({ y: next ? 0 : Math.max(0, panel.current.offsetHeight - 104) });
    }}>
    <button className="passenger-sheet-handle" aria-label={expanded ? 'Collapse booking sheet' : 'Expand booking sheet'}
      aria-expanded={expanded} aria-controls="passenger-booking-content"
      onPointerDown={(event) => dragControls.start(event)} onClick={() => setExpanded(!expanded)}><span /></button>
    <div className="passenger-sheet-heading"><h2>{title}</h2><p>{subtitle}</p></div>
    <div id="passenger-booking-content" className="passenger-sheet-content" inert={!expanded}>{children}</div>
  </motion.section>;
}

export default function PassengerHome() {
  const { user } = useAuth();
  const logout = useLogout();
  const notifications = useNotifications();
  const [tab, setTab] = useState('Book');
  const [menuOpen, setMenuOpen] = useState(false);
  const [expanded, setExpanded] = useState(true);
  const [bottomInset, setBottomInset] = useState(0);
  const [picker, setPicker] = useState(null);
  const [pinMode, setPinMode] = useState(null);
  const [reviewQuoteId, setReviewQuoteId] = useState(null);
  const [cancelRideId, setCancelRideId] = useState(null);
  const [online, setOnline] = useState(() => navigator.onLine);
  useEffect(() => {
    const update = () => { setOnline(navigator.onLine); setReviewQuoteId(null); };
    window.addEventListener('online', update); window.addEventListener('offline', update);
    return () => { window.removeEventListener('online', update); window.removeEventListener('offline', update); };
  }, []);
  const closePage = useCallback(() => setTab('Book'), []);
  const closeMenu = useCallback(() => setMenuOpen(false), []);
  const [chosenPickup, setPickup] = useState(null);
  const [dropoff, setDropoff] = useState(null);
  const [selected, setSelected] = useState(null);
  const [category, setCategory] = useState('REGULAR');
  const [terminalId, setTerminalId] = useState(1);
  const [busy, setBusy] = useState(false);
  const submission = useRef(createSubmissionLock());
  const [error, setError] = useState('');
  const [handledFeedbackId, setHandledFeedbackId] = useState(null);
  const result = usePolling(['/passenger/rides', '/terminals']);
  const feedbackResult = usePolling(['/passenger/ratings/pending']);
  const terminals = result.data?.['/terminals'] || [];
  const terminal = terminals.find((item) => item.id === terminalId);
  const pickup = passengerPickup(terminal, chosenPickup);
  const rides = result.data?.['/passenger/rides'] || [];
  const active = rides.find(isActive);
  const feedback = pendingFeedback(rides, feedbackResult.data?.['/passenger/ratings/pending']?.[0], handledFeedbackId);
  const quote = useFareQuote(active || feedback ? null : pickup, dropoff, category, false, rides[0]?.id || 0, terminalId);
  function finishFeedback(trip) {
    setHandledFeedbackId(trip.rideId);
    setPickup(null); setDropoff(null); setSelected(null); setPinMode(null);
    setReviewQuoteId(null); setCancelRideId(null); setPicker(null); setError('');
    if (terminals.some((item) => item.id === trip.terminalId)) setTerminalId(trip.terminalId);
    setTab('Book'); setMenuOpen(false); setExpanded(true);
    feedbackResult.refresh(); result.refresh();
  }
  const closePicker = useCallback(() => setPicker(null), []);
  const closeReview = useCallback(() => setReviewQuoteId(null), []);
  const closeCancellation = useCallback(() => setCancelRideId(null), []);
  function choosePoint(kind, point) {
    const next = namedPoint(point, point.label || `Pinned ${kind === 'pickup' ? 'pickup' : 'drop-off'}`);
    if (kind === 'pickup') setPickup(next); else setDropoff(next);
    setPicker(null); setPinMode(null); setSelected(null); setReviewQuoteId(null); setError(''); setExpanded(true);
  }
  const canConfirm = bookingReady({ online, busy, dataReady: !!result.data && !result.stale, pollingError: result.error,
    quoteStatus: quote.status, reviewQuoteId, quoteId: quote.quote?.quoteId });
  function changeTerminal(id) {
    const next = terminals.find((item) => item.id === Number(id));
    if (!next) return;
    // Keep explicit passenger pins; an untouched starting suggestion follows the TODA.
    // useFareQuote invalidates the previous quote when terminalId changes.
    setTerminalId(next.id); setSelected(null); setError('');
  }
  async function book() {
    if (!canConfirm || !submission.current.acquire()) return;
    setBusy(true); setError('');
    try {
      await api('/passenger/rides', { method: 'POST', body: { quoteId: quote.quote.quoteId } });
      setReviewQuoteId(null); result.refresh();
    } catch (failure) { setError(failure.message); setReviewQuoteId(null); result.refresh(); }
    finally { submission.current.release(); setBusy(false); }
  }
  async function cancel(id) {
    if (!online || result.stale || !submission.current.acquire()) return;
    setBusy(true); setError('');
    try { await api('/passenger/rides/' + id + '/cancel', { method: 'POST' }); result.refresh(); quote.retry(); }
    catch (failure) { setError(failure.message); result.refresh(); }
    finally { submission.current.release(); setBusy(false); setCancelRideId(null); }
  }
  const fare = active?.fare || quote.quote;
  function openPage(name) { setMenuOpen(false); setTab(name); }
  return <div className="workspace-shell passenger-shell">
    {feedback && <PostTripFeedback key={feedback.rideId} trip={feedback} onFinished={finishFeedback} />}
    <main className="passenger-map-layer" aria-label="Pickup and drop-off map" inert={menuOpen || tab !== 'Book' || !!picker || !!reviewQuoteId || !!cancelRideId}>
        <TripMap presentation="fullscreen" bottomInset={bottomInset} pickup={active ? active.fare.pickup : pickup} dropoff={active ? active.fare.dropoff : dropoff}
          positions={fare?.positions} selected={active ? null : selected} onSelect={active || busy ? undefined : (point) => pinMode ? choosePoint(pinMode, point) : setSelected(point)}
          setPickup={(point) => choosePoint('pickup', point)} setDropoff={(point) => choosePoint('dropoff', point)} />
    </main>
    <header className="passenger-topbar" inert={menuOpen || tab !== 'Book' || !!picker || !!reviewQuoteId || !!cancelRideId}>
      <button className="passenger-floating-button" aria-label="Open menu" aria-expanded={menuOpen} aria-controls="passenger-menu" onClick={() => setMenuOpen(true)}><Icon name="menu-2" /></button>
      <h1>TrisiKol</h1>
      <button className="passenger-floating-button" aria-label="Open profile" onClick={() => openPage('Profile')}><Avatar user={user} /></button>
    </header>
    {tab === 'Book' && !menuOpen && !picker && !reviewQuoteId && !cancelRideId && notifications.inbox?.unreadCount > 0 && <button
      className="passenger-notification-alert" onClick={() => openPage('Notifications')}>
      <Icon name="bell" /><span>Updates</span><strong aria-label={`${notifications.inbox.unreadCount} unread notifications`}>{notifications.inbox.unreadCount > 99 ? '99+' : notifications.inbox.unreadCount}</strong>
    </button>}
    {pinMode && <div className="passenger-pin-mode" role="status"><span>Tap the map for your {pinMode === 'pickup' ? 'pickup' : 'destination'}</span><button type="button" onClick={() => { setPinMode(null); setExpanded(true); }}>Cancel</button></div>}
    <div inert={menuOpen || tab !== 'Book' || !!picker || !!reviewQuoteId || !!cancelRideId}>
      <BookingSheet expanded={expanded} setExpanded={setExpanded} onInset={setBottomInset}
        title={active ? 'Your current trip' : 'Where to, Commuter?'}
        subtitle={active ? 'Live trip updates · cash payment' : terminal?.name || 'Choose your pickup and destination'}>
          {(error || result.error) && <div className="workspace-alert" role="alert">{error || result.error} <button onClick={result.refresh}>Refresh</button></div>}
          {!online && <p className="workspace-alert" role="alert">You’re offline. No booking can be confirmed. Reconnect, then refresh your trips and quote.</p>}
          {!result.data && !result.error && <p role="status">Loading your trips…</p>}
          {result.data && result.stale && online && !result.error && <p role="status">Checking your latest trip status before booking…</p>}
          {active ? <><RideCard ride={active} busy={busy || !online || result.stale || !!result.error}
            actions={active.status === 'IN_PROGRESS' ? [] : ['cancel']} onAction={(id) => setCancelRideId(id)} /><p>Status updates automatically. Pay the displayed cash fare at completion.</p></>
            : <><details className="passenger-options"><summary>TODA · {terminal?.name || 'Choose terminal'}</summary>
              <label className="field">Booking terminal<select value={terminalId} onChange={(event) => changeTerminal(event.target.value)} disabled={busy || !result.data || !!result.error}>
                {terminals.map((item) => <option key={item.id} value={item.id}>{item.name}</option>)}
              </select><small>Changing TODA keeps pickups you chose yourself and your destination. The initial suggested pickup follows the selected TODA. Confirm your actual pickup before booking. Service areas are not verified.</small></label>
              <TerminalSuggestions pickup={pickup} terminals={terminals} selectedId={terminalId} onSelect={changeTerminal} disabled={busy || !result.data || !!result.error} />
            </details><div className="passenger-location-fields">
              <button type="button" disabled={busy} onClick={() => setPicker('pickup')}><Icon name="map-pin" /><span><small>Pickup location</small><strong>{pickup?.label || 'Choose your pickup'}</strong><small>{pickup ? `${pickup.lat.toFixed(5)}, ${pickup.lng.toFixed(5)}` : 'Choose a saved TODA or map pin'}</small></span><span className="location-edit">Change</span></button>
              <button type="button" disabled={busy} onClick={() => setPicker('dropoff')}><Icon name="flag" /><span><small>Destination</small><strong>{dropoff?.label || 'Where would you like to go?'}</strong><small>{dropoff ? `${dropoff.lat.toFixed(5)}, ${dropoff.lng.toFixed(5)}` : 'Choose a saved TODA or map pin'}</small></span><span className="location-edit">Choose</span></button>
            </div>
              {dropoff && <button className="passenger-clear-destination" disabled={busy} onClick={() => { setDropoff(null); setReviewQuoteId(null); }}>Clear destination</button>}
              <p className="passenger-map-hint"><Icon name="hand-click" /> Tap the map to set a pickup or drop-off pin.</p>
              <div className="passenger-fare-preview" aria-live="polite"><span>Est. cash fare</span><strong>{quote.status === 'ready' ? money(quote.quote.totalFare) : '—'}</strong></div>
              <Button disabled={busy || !online || !result.data || result.stale || !!result.error || quote.status !== 'ready'} onClick={() => setReviewQuoteId(quote.quote.quoteId)}>Review trip & fare</Button>
              <details className="passenger-options"><summary>Passenger category · {({ REGULAR: 'Regular', STUDENT: 'Student', SENIOR: 'Senior citizen', PWD: 'PWD' })[category]}</summary><Category value={category} onChange={setCategory} disabled={busy} /></details>
              <details className="passenger-options" open={['loading', 'error', 'expired'].includes(quote.status)}><summary>Fare details & routing</summary><QuoteStatus result={quote} /></details>
              <p className="passenger-policy-note"><small>Cash only. Drivers are assigned in terminal queue order, not by nearest vehicle. Electronic payments are not supported.</small></p></>}
      </BookingSheet>
    </div>
    <AnimatePresence>
      {cancelRideId && <PassengerOverlay key="cancel-trip" title="Cancel this trip?" onClose={closeCancellation}>
        <p>Your trip stays active until the server confirms cancellation.</p>
        <Button disabled={busy || !online || result.stale || !!result.error} onClick={() => cancel(cancelRideId)}>{busy ? 'Cancelling trip…' : 'Yes, cancel trip'}</Button>
        <button type="button" className="passenger-clear-destination" disabled={busy} onClick={closeCancellation}>Keep my trip</button>
        {(error || !online) && <p role="alert">{error || 'Reconnect before cancelling.'}</p>}
      </PassengerOverlay>}
      {picker && <PassengerOverlay key="location-picker" title={picker === 'pickup' ? 'Choose pickup' : 'Choose destination'} onClose={closePicker}>
        <LocationPicker kind={picker} current={picker === 'pickup' ? pickup : dropoff} terminals={terminals}
          onChoose={(point) => choosePoint(picker, point)} onMap={() => { setPinMode(picker); setPicker(null); setExpanded(false); setSelected(null); }} />
      </PassengerOverlay>}
      {reviewQuoteId && <PassengerOverlay key="review-trip" title="Review your trip" onClose={closeReview}>
        <div className="passenger-review"><p><strong>Pickup:</strong> {pickup?.label || 'Pinned pickup'}</p><p><strong>Destination:</strong> {dropoff?.label || 'Pinned drop-off'}</p>
          <p><strong>TODA:</strong> {terminal?.name}</p><p>Payment: cash · Driver assigned from this terminal’s queue.</p>
          {quote.status === 'ready' && reviewQuoteId === quote.quote.quoteId ? <FareBreakdown fare={quote.quote} /> : <p role="alert">Your quote changed or expired. Go back to review a fresh quote.</p>}
          {(error || !online) && <p role="alert">{error || 'You’re offline. Reconnect before confirming.'}</p>}
          <Button disabled={!canConfirm} onClick={book}>{busy ? 'Sending booking…' : 'Confirm cash booking'}</Button>
          <button type="button" className="passenger-clear-destination" disabled={busy} onClick={closeReview}>Back to map</button>
          <p className="passenger-policy-note">Do not retry blindly after a connection error: refresh your trips first to check whether the request was saved.</p>
        </div>
      </PassengerOverlay>}
      {menuOpen && <PassengerOverlay key="menu" title="Menu" onClose={closeMenu} drawer>
        <div className="passenger-menu-account"><Avatar user={user} size="large" /><strong>{user.name}</strong><span>{user.mobile}</span></div>
        <nav aria-label="Passenger navigation"><button onClick={() => openPage('History')}><Icon name="history" /> Ride History</button>
          <button onClick={() => openPage('Notifications')}><Icon name="bell" /> Notifications ({notifications.inbox?.unreadCount || 0})</button>
          <button onClick={() => openPage('Payments')}><Icon name="wallet" /> Payments</button>
          <button onClick={() => openPage('Profile')}><Icon name="user" /> My Profile</button></nav>
        <button className="passenger-logout" onClick={logout}><Icon name="logout" /> Log Out</button>
      </PassengerOverlay>}
      {tab === 'History' && <PassengerOverlay key="history" title="Ride History" onClose={closePage}>
        {result.error && <div className="workspace-alert" role="alert">{result.error} <button onClick={result.refresh}>Refresh</button></div>}
        {rides.length === 0 && <p>No saved trips yet.</p>}{rides.map((ride) => <RideCard key={ride.id} ride={ride} />)}
      </PassengerOverlay>}
      {tab === 'Profile' && <PassengerOverlay key="profile" title="My Profile" onClose={closePage}>
        <div className="passenger-profile-intro"><h3>{user.name}</h3><p>{user.mobile}</p></div>
        <ProfileEditor /><p>Completed trips in recent history: {rides.filter((ride) => ride.status === 'COMPLETED').length} · Payment method: cash.</p>
      </PassengerOverlay>}
      {tab === 'Payments' && <PassengerOverlay key="payments" title="Payment Methods" onClose={closePage}>
        <h3 className="passenger-eyebrow">Selected method</h3><div className="passenger-cash-method"><Icon name="cash" /><strong>Cash</strong><span>Selected</span></div>
        <p>Pay the displayed cash fare to your driver at completion. Electronic payments and e-wallet linking are not available.</p>
      </PassengerOverlay>}
      {tab === 'Notifications' && <PassengerOverlay key="notifications" title="Notifications" onClose={closePage}>
        <NotificationInbox result={notifications} />
      </PassengerOverlay>}
    </AnimatePresence>
  </div>;
}
