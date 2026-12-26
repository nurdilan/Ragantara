-- Profil yang diblokir tidak terbaca lewat RLS, jadi daftar blokir diambil lewat fungsi ini.
create function public.my_blocks() returns table (id uuid, name text)
language sql stable security definer set search_path = '' as $$
  select p.id, p.name from public.blocks b join public.profiles p on p.id = b.blocked_id
  where b.blocker_id = auth.uid() order by p.name
$$;
create function public.set_private(value boolean) returns void
language sql security invoker set search_path = '' as $$
  update public.profiles set is_private = value where id = auth.uid()
$$;
create function public.accept_follow(follower uuid) returns void
language sql security invoker set search_path = '' as $$
  update public.follows set status = 'accepted' where follower_id = follower and followee_id = auth.uid()
$$;
revoke execute on function public.my_blocks(), public.set_private(boolean), public.accept_follow(uuid) from public, anon;
grant execute on function public.my_blocks(), public.set_private(boolean), public.accept_follow(uuid) to authenticated;
