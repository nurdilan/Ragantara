-- RAGANTARA: skema awal (Supabase, Postgres 15+). Akses diatur dengan RLS.
create schema if not exists private;

create table profiles (
  id uuid primary key references auth.users(id) on delete cascade,
  name text not null default '' check (char_length(name) <= 80),
  avatar_path text,
  city text,
  locale text not null default 'id' check (locale in ('id','en')),
  units text not null default 'metric' check (units in ('metric','imperial')),
  is_private boolean not null default false,
  weekly_goal_m integer check (weekly_goal_m > 0),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create table follows (
  follower_id uuid not null references profiles(id) on delete cascade,
  followee_id uuid not null references profiles(id) on delete cascade,
  status text not null default 'pending' check (status in ('pending','accepted')),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  primary key (follower_id, followee_id),
  check (follower_id <> followee_id)
);
create index on follows (followee_id, status);

create table blocks (
  blocker_id uuid not null references profiles(id) on delete cascade,
  blocked_id uuid not null references profiles(id) on delete cascade,
  created_at timestamptz not null default now(),
  primary key (blocker_id, blocked_id),
  check (blocker_id <> blocked_id)
);
create index on blocks (blocked_id);

create table gear (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references profiles(id) on delete cascade,
  kind text not null check (kind in ('shoe','bike')),
  name text not null,
  retired boolean not null default false,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  unique (id, user_id)
);
create index on gear (user_id);

-- id dibuat di ponsel, supaya unggah ulang tidak menggandakan aktivitas
create table activities (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references profiles(id) on delete cascade,
  sport text not null check (sport in ('run','ride','walk','hike','workout')),
  title text not null check (char_length(title) between 1 and 120),
  description text check (char_length(description) <= 2000),
  started_at timestamptz not null,
  timezone text not null default 'Asia/Jakarta',
  moving_s integer not null check (moving_s >= 0),
  elapsed_s integer not null,
  distance_m integer not null default 0 check (distance_m >= 0),
  elevation_gain_m integer not null default 0 check (elevation_gain_m >= 0),
  public_polyline text,  -- sudah dipotong zona privasi; hanya diisi server
  visibility text not null default 'followers' check (visibility in ('everyone','followers','only_me')),
  gear_id uuid,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  check (elapsed_s >= moving_s),
  foreign key (gear_id, user_id) references gear(id, user_id) on delete set null (gear_id)
);
create index on activities (user_id, started_at desc);
create index on activities (started_at desc);
create index on activities (gear_id);

-- jalur GPS mentah: hanya pemilik
create table activity_tracks (
  activity_id uuid primary key references activities(id) on delete cascade,
  user_id uuid not null references profiles(id) on delete cascade,
  points jsonb not null,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);
create index on activity_tracks (user_id);

create table activity_photos (
  id uuid primary key default gen_random_uuid(),
  activity_id uuid not null references activities(id) on delete cascade,
  user_id uuid not null references profiles(id) on delete cascade,
  path text not null unique,
  created_at timestamptz not null default now()
);
create index on activity_photos (activity_id);
create index on activity_photos (user_id);

create table kudos (
  activity_id uuid not null references activities(id) on delete cascade,
  user_id uuid not null references profiles(id) on delete cascade,
  created_at timestamptz not null default now(),
  primary key (activity_id, user_id)
);
create index on kudos (user_id);

create table comments (
  id uuid primary key default gen_random_uuid(),
  activity_id uuid not null references activities(id) on delete cascade,
  user_id uuid not null references profiles(id) on delete cascade,
  body text not null check (char_length(body) between 1 and 500),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);
create index on comments (activity_id, created_at);
create index on comments (user_id);

create table privacy_zones (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references profiles(id) on delete cascade,
  lat double precision not null check (lat between -90 and 90),
  lng double precision not null check (lng between -180 and 180),
  radius_m integer not null check (radius_m between 100 and 1600),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);
create index on privacy_zones (user_id);

create table routes (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references profiles(id) on delete cascade,
  name text not null,
  sport text not null check (sport in ('run','ride','walk','hike')),
  polyline text not null,
  distance_m integer not null check (distance_m > 0),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);
create index on routes (user_id);

create table clubs (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references profiles(id) on delete cascade,
  name text not null check (char_length(name) between 3 and 60),
  description text,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);
create index on clubs (user_id);

create table club_members (
  club_id uuid not null references clubs(id) on delete cascade,
  user_id uuid not null references profiles(id) on delete cascade,
  role text not null default 'member' check (role in ('owner','member')),
  created_at timestamptz not null default now(),
  primary key (club_id, user_id)
);
create index on club_members (user_id);

create table challenges (
  id uuid primary key default gen_random_uuid(),
  title text not null,
  sport text not null check (sport in ('run','ride','walk','hike')),
  target_m integer not null check (target_m > 0),
  starts_at timestamptz not null,
  ends_at timestamptz not null check (ends_at > starts_at),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);
create index on challenges (ends_at);

create table challenge_participants (
  challenge_id uuid not null references challenges(id) on delete cascade,
  user_id uuid not null references profiles(id) on delete cascade,
  created_at timestamptz not null default now(),
  primary key (challenge_id, user_id)
);
create index on challenge_participants (user_id);

create table notifications (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references profiles(id) on delete cascade,
  actor_id uuid not null references profiles(id) on delete cascade,
  kind text not null check (kind in ('kudos','comment','follow')),
  activity_id uuid references activities(id) on delete cascade,
  read_at timestamptz,
  created_at timestamptz not null default now()
);
create index on notifications (user_id, created_at desc);
create index on notifications (actor_id);
create index on notifications (activity_id);

create table device_tokens (
  token text primary key,
  user_id uuid not null references profiles(id) on delete cascade,
  created_at timestamptz not null default now()
);
create index on device_tokens (user_id);

create table beacon_sessions (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references profiles(id) on delete cascade,
  share_token uuid not null unique default gen_random_uuid(),
  last_lat double precision,
  last_lng double precision,
  expires_at timestamptz not null default now() + interval '12 hours',
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);
create index on beacon_sessions (user_id);

create table reports (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references profiles(id) on delete cascade,
  target_user_id uuid not null references profiles(id) on delete cascade,
  activity_id uuid references activities(id) on delete set null,
  reason text not null check (char_length(reason) between 3 and 500),
  created_at timestamptz not null default now()
);
create index on reports (user_id);
create index on reports (target_user_id);
create index on reports (activity_id);

-- fungsi bantu (security definer agar kebijakan tidak rekursif)
create function private.blocked(other uuid) returns boolean
language sql stable security definer set search_path = '' as $$
  select exists (select 1 from public.blocks
    where (blocker_id = auth.uid() and blocked_id = other)
       or (blocker_id = other and blocked_id = auth.uid()))
$$;

create function private.can_view(a uuid) returns boolean
language sql stable security definer set search_path = '' as $$
  select exists (select 1 from public.activities x where x.id = a and (
    x.user_id = auth.uid() or (
      not private.blocked(x.user_id) and (
        (x.visibility = 'everyone' and not (select is_private from public.profiles where id = x.user_id))
        or (x.visibility <> 'only_me' and exists (select 1 from public.follows f
              where f.follower_id = auth.uid() and f.followee_id = x.user_id and f.status = 'accepted'))))))
$$;

create function private.touch() returns trigger language plpgsql as $$
begin new.updated_at := now(); return new; end $$;

create function private.new_user() returns trigger
language plpgsql security definer set search_path = '' as $$
begin insert into public.profiles (id, name) values (new.id, left(coalesce(new.raw_user_meta_data->>'name', ''), 80));
  return new; end $$;
create trigger on_auth_user after insert on auth.users for each row execute function private.new_user();

-- status follow ditentukan server
create function private.follow_status() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
  new.status := case when (select is_private from public.profiles where id = new.followee_id)
                     then 'pending' else 'accepted' end;
  return new;
end $$;
create trigger follow_status before insert on follows for each row execute function private.follow_status();

create function private.block_cleanup() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
  delete from public.follows where (follower_id = new.blocker_id and followee_id = new.blocked_id)
                                or (follower_id = new.blocked_id and followee_id = new.blocker_id);
  return new;
end $$;
create trigger block_cleanup after insert on blocks for each row execute function private.block_cleanup();

create function private.club_owner() returns trigger
language plpgsql security definer set search_path = '' as $$
begin insert into public.club_members values (new.id, new.user_id, 'owner'); return new; end $$;
create trigger club_owner after insert on clubs for each row execute function private.club_owner();

create function private.notify() returns trigger
language plpgsql security definer set search_path = '' as $$
declare target uuid; actor uuid; act uuid;
begin
  if tg_table_name = 'follows' then
    target := new.followee_id; actor := new.follower_id;
  else
    act := new.activity_id; actor := new.user_id;
    select user_id into target from public.activities where id = act;
  end if;
  if target <> actor then
    insert into public.notifications (user_id, actor_id, kind, activity_id)
    values (target, actor, case tg_table_name when 'follows' then 'follow' when 'kudos' then 'kudos' else 'comment' end, act);
  end if;
  return new;
end $$;
create trigger n_kudos after insert on kudos for each row execute function private.notify();
create trigger n_comment after insert on comments for each row execute function private.notify();
create trigger n_follow after insert on follows for each row execute function private.notify();

do $$ declare t text; begin
  for t in select table_name from information_schema.columns
           where table_schema = 'public' and column_name = 'updated_at' loop
    execute format('create trigger touch before update on public.%I for each row execute function private.touch()', t);
  end loop;
  for t in select tablename from pg_tables where schemaname = 'public' loop
    execute format('alter table public.%I enable row level security', t);
    execute format('revoke all on public.%I from anon, authenticated', t);
    execute format('grant all on public.%I to service_role', t);
  end loop;
end $$;

-- hak tabel dan kolom
grant select, insert, update, delete on gear, activity_tracks, comments, privacy_zones, routes,
  clubs, beacon_sessions, device_tokens to authenticated;
grant select, insert, delete on activity_photos, kudos, blocks, club_members, challenge_participants to authenticated;
grant select, update on profiles to authenticated;
grant select, insert, delete on follows to authenticated;
grant update (status) on follows to authenticated;
grant select, delete on activities to authenticated;
grant insert (id, user_id, sport, title, description, started_at, timezone, moving_s, elapsed_s,
  distance_m, elevation_gain_m, visibility, gear_id) on activities to authenticated;
grant update (sport, title, description, visibility, gear_id) on activities to authenticated;
grant select on challenges to authenticated;
grant select on notifications to authenticated;
grant update (read_at) on notifications to authenticated;
grant insert on reports to authenticated;
grant usage on schema private to authenticated;

-- kebijakan
create policy own on gear to authenticated using (user_id = auth.uid()) with check (user_id = auth.uid());
create policy own on privacy_zones to authenticated using (user_id = auth.uid()) with check (user_id = auth.uid());
create policy own on beacon_sessions to authenticated using (user_id = auth.uid()) with check (user_id = auth.uid());
create policy own on device_tokens to authenticated using (user_id = auth.uid()) with check (user_id = auth.uid());
create policy own on activity_tracks to authenticated using (user_id = auth.uid())
  with check (user_id = auth.uid() and exists (select 1 from activities a where a.id = activity_id and a.user_id = auth.uid()));

create policy read on profiles for select to authenticated using (not private.blocked(id));
create policy edit on profiles for update to authenticated using (id = auth.uid()) with check (id = auth.uid());

create policy read on follows for select to authenticated using (auth.uid() in (follower_id, followee_id));
create policy add on follows for insert to authenticated with check (follower_id = auth.uid() and not private.blocked(followee_id));
create policy approve on follows for update to authenticated using (followee_id = auth.uid()) with check (followee_id = auth.uid());
create policy remove on follows for delete to authenticated using (auth.uid() in (follower_id, followee_id));

create policy own on blocks to authenticated using (blocker_id = auth.uid()) with check (blocker_id = auth.uid());

-- pemilik ditulis langsung supaya insert ... returning lolos
create policy read on activities for select to authenticated using (user_id = auth.uid() or private.can_view(id));
create policy add on activities for insert to authenticated with check (user_id = auth.uid());
create policy edit on activities for update to authenticated using (user_id = auth.uid()) with check (user_id = auth.uid());
create policy remove on activities for delete to authenticated using (user_id = auth.uid());

create policy read on activity_photos for select to authenticated using (private.can_view(activity_id));
create policy add on activity_photos for insert to authenticated with check (user_id = auth.uid()
  and path like auth.uid()::text || '/%'
  and exists (select 1 from activities a where a.id = activity_id and a.user_id = auth.uid()));
create policy remove on activity_photos for delete to authenticated using (user_id = auth.uid());

create policy read on kudos for select to authenticated using (private.can_view(activity_id) and not private.blocked(user_id));
create policy add on kudos for insert to authenticated with check (user_id = auth.uid() and private.can_view(activity_id));
create policy remove on kudos for delete to authenticated using (user_id = auth.uid());

create policy read on comments for select to authenticated using (private.can_view(activity_id) and not private.blocked(user_id));
create policy add on comments for insert to authenticated with check (user_id = auth.uid() and private.can_view(activity_id));
create policy edit on comments for update to authenticated using (user_id = auth.uid()) with check (user_id = auth.uid() and private.can_view(activity_id));
create policy remove on comments for delete to authenticated using (user_id = auth.uid()
  or exists (select 1 from activities a where a.id = activity_id and a.user_id = auth.uid()));

create policy own on routes to authenticated using (user_id = auth.uid()) with check (user_id = auth.uid());

create policy read on clubs for select to authenticated using (user_id = auth.uid() or not private.blocked(user_id));
create policy add on clubs for insert to authenticated with check (user_id = auth.uid());
create policy edit on clubs for update to authenticated using (user_id = auth.uid()) with check (user_id = auth.uid());
create policy remove on clubs for delete to authenticated using (user_id = auth.uid());

create policy read on club_members for select to authenticated using (not private.blocked(user_id));
create policy add on club_members for insert to authenticated with check (user_id = auth.uid() and role = 'member');
create policy remove on club_members for delete to authenticated using (user_id = auth.uid() and role = 'member');

create policy read on challenges for select to authenticated using (true);
create policy own on challenge_participants to authenticated using (user_id = auth.uid()) with check (user_id = auth.uid());

create policy read on notifications for select to authenticated using (user_id = auth.uid() and not private.blocked(actor_id));
create policy mark on notifications for update to authenticated using (user_id = auth.uid()) with check (user_id = auth.uid());
create policy add on reports for insert to authenticated with check (user_id = auth.uid());

-- foto: bucket privat, folder pertama = id pemilik
insert into storage.buckets (id, name, public) values ('photos','photos',false) on conflict do nothing;
create policy photo_add on storage.objects for insert to authenticated
  with check (bucket_id = 'photos' and (storage.foldername(name))[1] = auth.uid()::text);
create policy photo_read on storage.objects for select to authenticated
  using (bucket_id = 'photos' and ((storage.foldername(name))[1] = auth.uid()::text
    or exists (select 1 from public.activity_photos p where p.path = name)));
create policy photo_remove on storage.objects for delete to authenticated
  using (bucket_id = 'photos' and (storage.foldername(name))[1] = auth.uid()::text);

-- avatar: bucket publik, hanya pemilik yang menulis
insert into storage.buckets (id, name, public) values ('avatars','avatars',true) on conflict do nothing;
create policy avatar_write on storage.objects to authenticated
  using (bucket_id = 'avatars' and (storage.foldername(name))[1] = auth.uid()::text)
  with check (bucket_id = 'avatars' and (storage.foldername(name))[1] = auth.uid()::text);
