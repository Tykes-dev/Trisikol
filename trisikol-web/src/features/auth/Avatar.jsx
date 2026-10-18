import { useState } from 'react';
import './profile.css';
export default function Avatar({ user, size = 'small' }) {
  const [failed, setFailed] = useState(null);
  const src = user.avatarUpdatedAt ? `${import.meta.env?.VITE_API_BASE_URL || '/api'}/auth/avatar?v=${encodeURIComponent(user.avatarUpdatedAt)}` : null;
  const initials = user.name.trim().split(/\s+/).slice(0, 2).map((part) => part[0]).join('');
  return <span className={`account-avatar account-avatar--${size}`} aria-hidden="true">
    {src && failed !== src ? <img src={src} alt="" onError={() => setFailed(src)} /> : initials}
  </span>;
}
