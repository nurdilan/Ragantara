import { createClient } from "npm:@supabase/supabase-js@2.45.4";

// Menghapus akun milik pemanggil: file dulu, lalu user (tabel ikut terhapus lewat cascade).
Deno.serve(async (req) => {
  if (req.method !== "POST") return new Response("method", { status: 405 });
  const admin = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!);
  const token = req.headers.get("Authorization")?.replace("Bearer ", "") ?? "";
  const { data, error } = await admin.auth.getUser(token);
  if (error || !data.user) return new Response("unauthorized", { status: 401 });
  const id = data.user.id;
  for (const bucket of ["photos", "avatars"]) {
    for (;;) {
      const { data: files, error: listError } = await admin.storage.from(bucket).list(id, { limit: 100 });
      if (listError) return new Response("storage", { status: 500 });
      if (!files.length) break;
      const { error: removeError } = await admin.storage.from(bucket).remove(files.map((f) => `${id}/${f.name}`));
      if (removeError) return new Response("storage", { status: 500 });
    }
  }
  const { error: deleteError } = await admin.auth.admin.deleteUser(id);
  if (deleteError) return new Response("delete", { status: 500 });
  return new Response("ok");
});
