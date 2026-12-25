// Samakan dengan app/src/main/java/id/ragantara/track/Privacy.kt
export const END_RADIUS_M = 200;
export type Zone = { lat: number; lng: number; radius_m: number };
type Point = [number, number, number, number]; // t, lat, lng, seg

function meters(aLat: number, aLng: number, bLat: number, bLng: number): number {
  const rad = Math.PI / 180;
  const h = Math.sin(((bLat - aLat) * rad) / 2) ** 2 +
    Math.cos(aLat * rad) * Math.cos(bLat * rad) * Math.sin(((bLng - aLng) * rad) / 2) ** 2;
  return 2 * 6371000 * Math.asin(Math.min(1, Math.sqrt(h)));
}

export function publicRoute(points: Point[], zones: Zone[]): [number, number][][] {
  if (!points.length) return [];
  const ends = [points[0], points[points.length - 1]].map((p) => ({ lat: p[1], lng: p[2], radius_m: END_RADIUS_M }));
  const circles = [...ends, ...zones];
  const segments: [number, number][][] = [[]];
  let lastSeg = points[0][3];
  for (const [, lat, lng, seg] of points) {
    const hidden = circles.some((z) => meters(lat, lng, z.lat, z.lng) <= z.radius_m);
    if ((hidden || seg !== lastSeg) && segments[segments.length - 1].length) segments.push([]);
    lastSeg = seg;
    if (!hidden) segments[segments.length - 1].push([lat, lng]);
  }
  return segments.filter((s) => s.length > 1);
}

/** Encoded polyline (presisi 5). Segmen dipisah spasi; null bila tidak ada yang boleh tampil. */
export function encode(segments: [number, number][][]): string | null {
  const value = (n: number) => {
    let v = n < 0 ? ~(n << 1) : n << 1;
    let out = "";
    while (v >= 0x20) { out += String.fromCharCode((0x20 | (v & 0x1f)) + 63); v >>= 5; }
    return out + String.fromCharCode(v + 63);
  };
  const lines = segments.map((segment) => {
    let lat = 0, lng = 0;
    return segment.map(([a, b]) => {
      const y = Math.round(a * 1e5), x = Math.round(b * 1e5);
      const out = value(y - lat) + value(x - lng);
      lat = y; lng = x;
      return out;
    }).join("");
  });
  return lines.length ? lines.join(" ") : null;
}
