import React from 'react'
import ReactDOM from 'react-dom/client'
import App from './App.jsx'
import '@tabler/icons-webfont/dist/tabler-icons.min.css'
if (import.meta.env.PROD && 'serviceWorker' in navigator) {
  window.addEventListener('load', () => { navigator.serviceWorker.register('/sw.js').catch(() => {}); });
}
// Removed the broken index.css import!

ReactDOM.createRoot(document.getElementById('root')).render(
  <React.StrictMode>
    <App />
  </React.StrictMode>,
)
