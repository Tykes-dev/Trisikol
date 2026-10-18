import { Component } from 'react';

export default class AppErrorBoundary extends Component {
  state = { failed: false };
  static getDerivedStateFromError() { return { failed: true }; }
  render() {
    if (!this.state.failed) return this.props.children;
    return <main className="app-error" role="alert">
      <h1>We couldn’t open this screen</h1>
      <p>A connection interruption or app update may have stopped the page from loading. Reconnect, then reload.</p>
      <button type="button" onClick={() => window.location.reload()}>Reload TrisiKol</button>
      <p>Reloading does not submit a trip. Check your current trips before making another booking.</p>
    </main>;
  }
}
