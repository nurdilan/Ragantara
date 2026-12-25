-- Zona baru atau diubah: sembunyikan semua rute publik sampai dihitung ulang (gagal = tertutup).
create function private.zone_changed() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
  update public.activities set public_polyline = null where user_id = new.user_id;
  return new;
end $$;
create trigger zone_changed after insert or update on public.privacy_zones
  for each row execute function private.zone_changed();

-- Ubah visibilitas aktivitas sendiri (RLS dan hak kolom tetap berlaku).
create function public.set_visibility(activity uuid, value text) returns void
language sql security invoker set search_path = '' as $$
  update public.activities set visibility = value where id = activity and user_id = auth.uid()
$$;
revoke execute on function public.set_visibility(uuid, text) from public, anon;
grant execute on function public.set_visibility(uuid, text) to authenticated;
