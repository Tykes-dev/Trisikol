import { useEffect, useRef, useState } from 'react';
import { catalogueLocations, namedPoint } from './bookingLocations';
import { createLatestRequest } from './requestGuards.js';

export default function LocationPicker({ kind, current, terminals, onChoose, onMap }) {
  const [search, setSearch] = useState('');
  const [draft, setDraft] = useState(current);
  const [label, setLabel] = useState(current?.label || '');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [accuracy, setAccuracy] = useState(null);
  const latest = useRef(createLatestRequest());
  useEffect(() => { const requests = latest.current; return () => requests.invalidate(); }, []);
  function locate() {
    if (!navigator.geolocation) { setError('Location is unavailable. Choose a saved TODA or a map pin instead.'); return; }
    const request = latest.current.begin();
    setBusy(true); setError('');
    navigator.geolocation.getCurrentPosition((position) => {
      if (!latest.current.isCurrent(request)) return;
      try {
        setDraft(namedPoint({ lat: position.coords.latitude, lng: position.coords.longitude }, 'My current location'));
        setLabel('My current location'); setAccuracy(Number.isFinite(position.coords.accuracy) && position.coords.accuracy >= 0 ? Math.round(position.coords.accuracy) : 'unknown');
      } catch { setError('Your device returned an invalid location. Choose a map pin instead.'); }
      setBusy(false);
    }, (failure) => {
      if (!latest.current.isCurrent(request)) return;
      setError(failure.code === 1 ? 'Location permission was declined. You can still choose a map pin or saved TODA.' :
        'Could not get a fresh location. Try again or choose a map pin.'); setBusy(false);
    }, { enableHighAccuracy: true, timeout: 10000, maximumAge: 0 });
  }
  const places = catalogueLocations(terminals, search);
  return <section className="location-picker">
    <p>Choose your {kind === 'pickup' ? 'pickup' : 'destination'} pin. Saved TODA names are searchable; this is not a general address lookup.</p>
    <div className="location-picker-actions"><button type="button" onClick={onMap}>Choose on map</button>
      <button type="button" disabled={busy} onClick={locate}>{busy ? 'Getting location…' : 'Use my location'}</button></div>
    <p className="location-privacy">Location is requested only when you tap the button. Trip pins go to the routing provider after you confirm; GPS is not live tracking.</p>
    {error && <p className="workspace-alert" role="alert">{error}</p>}
    <label className="field">Search saved TODA locations<input type="search" value={search} onChange={(event) => setSearch(event.target.value)} autoComplete="off" placeholder="Search TODA name" /></label>
    <ul className="location-results">{places.map((place) => <li key={place.id}><button type="button" onClick={() => {
      latest.current.invalidate(); setBusy(false); setError('');
      setDraft(namedPoint({ lat: Number(place.latitude), lng: Number(place.longitude) }, place.name)); setLabel(place.name); setAccuracy(null);
    }} aria-pressed={draft?.label === place.name && draft?.lat === Number(place.latitude) && draft?.lng === Number(place.longitude)}>
      <strong>{place.name}</strong><span>Saved TODA location</span></button></li>)}</ul>
    {!places.length && <p>No matching saved TODA. Choose a map pin instead.</p>}
    {draft && <div className="location-selection"><h3>Selected pin</h3><p>{draft.lat.toFixed(5)}, {draft.lng.toFixed(5)}</p>
      {accuracy !== null && <p>Device accuracy: {accuracy === 'unknown' ? 'unknown' : `approximately ${accuracy} m`}. Check the pin before confirming.</p>}
      {(accuracy === 'unknown' || typeof accuracy === 'number' && accuracy > 100) && <p role="alert">This location may be imprecise. Choose a map pin if it is not your intended entrance.</p>}
      <label className="field">Landmark or location name (optional)<input value={label} maxLength={150} onChange={(event) => setLabel(event.target.value)} placeholder="For example: entrance beside the gate" /></label>
      <small>This label helps identify the pin; typing a name does not move it or verify the address.</small>
      <button className="location-confirm" type="button" disabled={busy} onClick={() => onChoose(namedPoint(draft, label || `Pinned ${kind}`))}>Use this {kind === 'pickup' ? 'pickup' : 'destination'}</button>
    </div>}
  </section>;
}
