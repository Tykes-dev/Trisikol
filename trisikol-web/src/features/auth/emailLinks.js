// Bearer tokens use the fragment, not a query string sent to servers/referrers.
export function parseEmailLink(fragment) {
  const params = new URLSearchParams(fragment.replace(/^#/, ''));
  const purpose = params.get('purpose');
  const token = params.get('token');
  if (!['verify', 'reset'].includes(purpose) || !/^[A-Za-z0-9_-]{43}$/.test(token || '') ||
      params.getAll('token').length !== 1 || params.getAll('purpose').length !== 1) return null;
  return { purpose, token };
}
