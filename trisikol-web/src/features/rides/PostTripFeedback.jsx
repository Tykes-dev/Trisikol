import { useRef, useState } from 'react';
import Modal from '../../components/common/Modal';
import Button from '../../components/common/Button';
import { api } from '../../services/api';
import { feedbackBody } from './postTrip';

export default function PostTripFeedback({ trip, onFinished }) {
  const [stars, setStars] = useState(0);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const submitting = useRef(false);
  async function finish(value) {
    if (submitting.current) return;
    submitting.current = true; setBusy(true); setError('');
    try {
      await api(`/passenger/rides/${trip.rideId}/rating`, { method: 'POST', body: feedbackBody(value) });
      onFinished(trip);
    } catch (failure) { setError(failure.message); }
    finally { submitting.current = false; setBusy(false); }
  }
  return <Modal title="Trip completed" busy={busy} onClose={() => finish(null)}>
    <div className="passenger-feedback">
      <p>Your driver confirmed cash received for trip #{trip.rideId}.</p>
      <h3>How was your ride with {trip.driverName}?</h3>
      <fieldset disabled={busy}><legend>Rate your driver from 1 to 5 stars</legend>
        <div className="passenger-stars">{[1, 2, 3, 4, 5].map((value) => <label key={value}>
          <input type="radio" name="driver-rating" value={value} checked={stars === value} onChange={() => setStars(value)} />
          <span aria-hidden="true" data-filled={value <= stars}>★</span><span className="rating-label">{value} {value === 1 ? 'star' : 'stars'}</span>
        </label>)}</div>
      </fieldset>
      {error && <p role="alert">{error} Your choice has not been confirmed. Retry the same choice if the connection was interrupted.</p>}
      <Button disabled={busy || !stars} onClick={() => finish(stars)}>{busy ? 'Saving…' : 'Submit rating'}</Button>
      <button type="button" className="passenger-clear-destination" disabled={busy} onClick={() => finish(null)}>Skip rating</button>
      <small>After submitting or skipping, the map returns to your terminal. Closing this window also skips the rating.</small>
    </div>
  </Modal>;
}
