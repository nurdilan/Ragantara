import { createClient } from "npm:@supabase/supabase-js@2.45.4";
import { encode, publicRoute } from "./trim.ts";

// Mengisi public_polyline milik pemanggil. Tanpa activity_id: semua aktivitasnya.
Deno.serve(async (req) => {
  if (req.method !== "POST") return new Response("method", { status: 405 });
  const admin = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!);
  const token = req.headers.get("Authorization")?.replace("Bearer ", "") ?? "";
  const { data: auth, error } = await admin.auth.getUser(token);
  if (error || !auth.user) return new Response("unauthorized", { status: 401 });
  const user = auth.user.id;
  const body = await req.json().catch(() => ({}));

  const zones = await admin.from("privacy_zones").select("lat,lng,radius_m").eq("user_id", user);
  if (zones.error) return new Response("zones", { status: 500 });

  for (let from = 0;; from += 100) {
    let query = admin.from("activity_tracks").select("activity_id,points").eq("user_id", user)
      .order("activity_id").range(from, from + 99);
    if (typeof body.activity_id === "string") query = query.eq("activity_id", body.activity_id);
    const tracks = await query;
    if (tracks.error) return new Response("tracks", { status: 500 });
    for (const track of tracks.data) {
      const line = encode(publicRoute(track.points, zones.data));
      const update = await admin.from("activities").update({ public_polyline: line })
        .eq("id", track.activity_id).eq("user_id", user);
      if (update.error) return new Response("update", { status: 500 });
    }
    if (tracks.data.length < 100) break;
  }
  return new Response("ok");
});
