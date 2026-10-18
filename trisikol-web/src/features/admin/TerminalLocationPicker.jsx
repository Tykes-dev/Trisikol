import { useEffect, useRef } from 'react';
import { DomEvent } from 'leaflet';
import { CircleMarker, MapContainer, Popup, useMap, useMapEvents } from 'react-leaflet';
import MapTiles from '../../components/common/MapTiles';
import { terminalPoint } from './terminalLocation';
import 'leaflet/dist/leaflet.css';

function PickLocation({ point, onChange, disabled }) {
  const map = useMapEvents({
    click(event) {
      if (!disabled) onChange(terminalPoint(event.latlng.lat, event.latlng.lng));
    },
  });
  const lat = point?.latitude, lng = point?.longitude;
  useEffect(() => {
    // Leaflet is mounted inside a dialog; refresh its dimensions after layout.
    map.invalidateSize();
    if (lat != null && lng != null) map.panTo([lat, lng]);
  }, [map, lat, lng]);
  return null;
}

function UseMapCentre({ disabled, onChange }) {
  const map = useMap();
  const control = useRef(null);
  useEffect(() => { DomEvent.disableClickPropagation(control.current); }, []);
  return <div ref={control} className="terminal-map-action"><button type="button" className="admin-button admin-button--secondary" disabled={disabled}
    onClick={() => { const centre = map.getCenter(); onChange(terminalPoint(centre.lat, centre.lng)); }}>
    Use map centre as pickup
  </button></div>;
}

export default function TerminalLocationPicker({ latitude, longitude, onChange, disabled }) {
  const point = terminalPoint(latitude, longitude);
  return <section className="terminal-location-picker" aria-label="Terminal pickup location">
    <p id="terminal-map-help">Tap the map to place the terminal pickup pin beside an accessible road. You can also pan and zoom, then choose “Use map centre as pickup”. Changes are saved only when you save the terminal.</p>
    <MapContainer center={point ? [point.latitude, point.longitude] : [15.07, 120.65]} zoom={14}
      className="terminal-location-map" attributionControl={false} aria-describedby="terminal-map-help">
      <MapTiles />
      <PickLocation point={point} onChange={onChange} disabled={disabled} />
      <div className="terminal-map-centre" aria-hidden="true">+</div>
      {point && <CircleMarker center={[point.latitude, point.longitude]} radius={10}
        bubblingMouseEvents={false} pathOptions={{ color: '#5C1A1A', fillOpacity: 0.7 }}>
        <Popup>Terminal pickup point</Popup>
      </CircleMarker>}
      <UseMapCentre disabled={disabled} onChange={onChange} />
    </MapContainer>
    <p aria-live="polite" className="admin-muted">{point
      ? `Selected pickup: ${point.latitude.toFixed(7)}, ${point.longitude.toFixed(7)}`
      : 'Choose a pickup point on the map.'}</p>
    <small>The map does not verify road access or official terminal approval. Confirm the actual roadside pickup point before saving.</small>
  </section>;
}
