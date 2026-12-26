export function pendingFeedback(rides, pending, handledId) {
  if (!pending) return null;
  if (rides.some((ride) => ['REQUESTED', 'OFFERED', 'ACCEPTED', 'IN_PROGRESS'].includes(ride.status))) return null;
  const latest = rides.find((ride) => ride.status === 'COMPLETED');
  return pending?.rideId === latest?.id && pending?.rideId !== handledId ? pending : null;
}

export function feedbackBody(stars) {
  if (stars === null) return { stars: null, skipped: true };
  if (!Number.isInteger(stars) || stars < 1 || stars > 5) throw new Error('Choose 1–5 stars.');
  return { stars, skipped: false };
}
