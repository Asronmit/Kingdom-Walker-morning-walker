"use strict";

const { ANTI_CHEAT } = require("./constants");

const EARTH_RADIUS_M = 6371000.0;

function toRad(deg) {
  return (deg * Math.PI) / 180.0;
}

function haversineMeters(a, b) {
  const dLat = toRad(b.lat - a.lat);
  const dLng = toRad(b.lng - a.lng);
  const lat1 = toRad(a.lat);
  const lat2 = toRad(b.lat);
  const h =
    Math.sin(dLat / 2) * Math.sin(dLat / 2) +
    Math.cos(lat1) * Math.cos(lat2) * Math.sin(dLng / 2) * Math.sin(dLng / 2);
  return 2 * EARTH_RADIUS_M * Math.asin(Math.min(1, Math.sqrt(h)));
}

function computeRouteDistanceMeters(points) {
  if (!Array.isArray(points) || points.length < 2) return 0;
  let total = 0;
  for (let i = 1; i < points.length; i++) {
    total += haversineMeters(points[i - 1], points[i]);
  }
  return total;
}

function computePolygonAreaSqM(points) {
  if (!Array.isArray(points) || points.length < 3) return 0;
  const refLat = points[0].lat;
  const refLng = points[0].lng;
  const cosLat = Math.cos(toRad(refLat));
  const projected = points.map((p) => ({
    x: toRad(p.lng - refLng) * EARTH_RADIUS_M * cosLat,
    y: toRad(p.lat - refLat) * EARTH_RADIUS_M,
  }));
  let sum = 0;
  for (let i = 0; i < projected.length; i++) {
    const cur = projected[i];
    const next = projected[(i + 1) % projected.length];
    sum += cur.x * next.y - next.x * cur.y;
  }
  return Math.abs(sum) / 2.0;
}

function computeCentroid(points) {
  if (!Array.isArray(points) || points.length === 0) {
    return { lat: 0, lng: 0 };
  }
  let sumLat = 0;
  let sumLng = 0;
  for (const p of points) {
    sumLat += p.lat;
    sumLng += p.lng;
  }
  return { lat: sumLat / points.length, lng: sumLng / points.length };
}

function sanitizePoints(rawPoints) {
  if (!Array.isArray(rawPoints)) return [];
  const clean = [];
  for (const pt of rawPoints.slice(0, 240)) {
    const lat = Number(pt && pt.lat);
    const lng = Number(pt && pt.lng);
    if (
      Number.isFinite(lat) &&
      Number.isFinite(lng) &&
      lat >= -90 &&
      lat <= 90 &&
      lng >= -180 &&
      lng <= 180
    ) {
      clean.push({ lat, lng });
    }
  }
  return clean;
}

function validateWalkingActivity({ steps, distanceMeters, durationSeconds, maxSpeedMps, routePoints }) {
  const safeSteps = Math.max(0, Math.floor(Number(steps) || 0));
  const safeDuration = Math.max(1, Math.floor(Number(durationSeconds) || 0));
  const points = sanitizePoints(routePoints);
  const routeDistance = points.length >= 2 ? computeRouteDistanceMeters(points) : Math.max(0, Number(distanceMeters) || 0);

  const avgSpeed = routeDistance / safeDuration;
  const reportedMaxSpeed = Math.max(avgSpeed, Number(maxSpeedMps) || 0);
  const stepRate = safeSteps / safeDuration;

  const flags = [];
  if (safeSteps > ANTI_CHEAT.MAX_SESSION_STEPS) {
    flags.push("excessive_steps");
  }
  if (avgSpeed > ANTI_CHEAT.MAX_WALKING_SPEED_MPS || reportedMaxSpeed > ANTI_CHEAT.MAX_WALKING_SPEED_MPS + 1.5) {
    flags.push("speed_exceeded");
  }
  if (stepRate > ANTI_CHEAT.MAX_STEP_RATE_PER_SEC) {
    flags.push("step_cadence_exceeded");
  }
  if (routeDistance > 200 && safeSteps > 0) {
    const strideMeters = routeDistance / safeSteps;
    if (strideMeters > 2.2) {
      flags.push("unrealistic_stride");
    }
  }

  let loopClosed = false;
  let capturedAreaSqM = 0;
  if (points.length >= ANTI_CHEAT.MIN_LOOP_POINTS) {
    const closureDist = haversineMeters(points[0], points[points.length - 1]);
    if (closureDist <= ANTI_CHEAT.MAX_LOOP_CLOSURE_DISTANCE_M) {
      const area = computePolygonAreaSqM(points);
      if (area >= ANTI_CHEAT.MIN_TERRITORY_AREA_SQM && area <= ANTI_CHEAT.MAX_TERRITORY_AREA_SQM) {
        loopClosed = true;
        capturedAreaSqM = area;
      }
    }
  }

  const verified = flags.length === 0;
  return {
    verified,
    antiCheatStatus: verified ? "VERIFIED" : "FLAGGED",
    flags,
    steps: verified ? safeSteps : 0,
    distanceMeters: Math.round(routeDistance * 10) / 10,
    durationSeconds: safeDuration,
    avgSpeedMps: Math.round(avgSpeed * 100) / 100,
    maxSpeedMps: Math.round(reportedMaxSpeed * 100) / 100,
    calories: Math.round(safeSteps * 0.042),
    points,
    loopClosed: verified && loopClosed,
    capturedAreaSqM: verified && loopClosed ? Math.round(capturedAreaSqM * 10) / 10 : 0,
    centroid: computeCentroid(points),
  };
}

module.exports = {
  haversineMeters,
  computeRouteDistanceMeters,
  computePolygonAreaSqM,
  computeCentroid,
  sanitizePoints,
  validateWalkingActivity,
};
