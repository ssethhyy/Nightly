-- Nightly backend
-- Paste this whole file into Supabase > SQL Editor and press Run, or apply it with `supabase db push`.
--
-- How access works
--   * Every table has row level security. The app can only read and write the signed-in user's own rows.
--   * Friends' data is only reachable through the functions at the bottom. They check the friendship and
--     blank out anything the friend has hidden, so hidden data never leaves the database.
--   * Code that has to bypass row level security lives in the `private` schema, which the API does not expose.

create schema if not exists private;
revoke all on schema private from public, anon;
grant usage on schema private to authenticated;

-- ---------------------------------------------------------------------------
-- Tables
-- ---------------------------------------------------------------------------

create table public.profiles (
  id uuid primary key references auth.users (id) on delete cascade,
  display_name text not null check (char_length(btrim(display_name)) between 1 and 40),
  avatar_url text check (avatar_url is null or (char_length(avatar_url) <= 1000 and avatar_url like 'https://%')),
  friend_code text not null unique,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

-- What friends are allowed to see. The sleep score is always shared, so it has no switch.
create table public.privacy_settings (
  user_id uuid primary key references public.profiles (id) on delete cascade,
  share_duration boolean not null default true,
  share_schedule boolean not null default false,
  share_stages boolean not null default true,
  share_restlessness boolean not null default true,
  share_vitals boolean not null default false,
  share_history boolean not null default true,
  updated_at timestamptz not null default now()
);

create table public.friendships (
  requester_id uuid not null references public.profiles (id) on delete cascade,
  addressee_id uuid not null references public.profiles (id) on delete cascade,
  status text not null default 'pending' check (status in ('pending', 'accepted')),
  created_at timestamptz not null default now(),
  responded_at timestamptz,
  primary key (requester_id, addressee_id),
  check (requester_id <> addressee_id)
);

-- One row per pair of people, whichever of them asked first.
create unique index friendships_pair_key
  on public.friendships (least(requester_id, addressee_id), greatest(requester_id, addressee_id));
create index friendships_addressee_idx on public.friendships (addressee_id);

-- `night` is the local date the person woke up on.
create table public.sleep_sessions (
  user_id uuid not null references public.profiles (id) on delete cascade,
  night date not null,
  score smallint not null check (score between 0 and 100),
  score_source text not null check (score_source in ('garmin', 'nightly')),
  source text not null check (source in ('garmin', 'health_connect')),
  started_at timestamptz not null,
  ended_at timestamptz not null,
  utc_offset_minutes smallint not null default 0 check (utc_offset_minutes between -1080 and 1080),
  asleep_seconds integer not null check (asleep_seconds between 0 and 172800),
  deep_seconds integer check (deep_seconds between 0 and 172800),
  light_seconds integer check (light_seconds between 0 and 172800),
  rem_seconds integer check (rem_seconds between 0 and 172800),
  awake_seconds integer check (awake_seconds between 0 and 172800),
  awake_count smallint check (awake_count between 0 and 1000),
  restlessness text check (restlessness in ('calm', 'some', 'restless')),
  avg_heart_rate real check (avg_heart_rate between 20 and 250),
  avg_spo2 real check (avg_spo2 between 50 and 100),
  avg_respiration real check (avg_respiration between 1 and 80),
  -- [{"stage":"deep","start":<epoch seconds>,"end":<epoch seconds>}, ...]
  stages jsonb not null default '[]'::jsonb
    check (jsonb_typeof(stages) = 'array' and pg_column_size(stages) < 65536),
  synced_at timestamptz not null default now(),
  primary key (user_id, night),
  check (ended_at > started_at and ended_at - started_at <= interval '48 hours')
);

-- ---------------------------------------------------------------------------
-- Row level security and grants
-- ---------------------------------------------------------------------------

alter table public.profiles enable row level security;
alter table public.privacy_settings enable row level security;
alter table public.friendships enable row level security;
alter table public.sleep_sessions enable row level security;

revoke all on public.profiles, public.privacy_settings, public.friendships, public.sleep_sessions
  from anon, authenticated;

grant select on public.profiles to authenticated;
grant update (display_name, avatar_url) on public.profiles to authenticated;
grant select on public.privacy_settings to authenticated;
grant update (share_duration, share_schedule, share_stages, share_restlessness, share_vitals, share_history)
  on public.privacy_settings to authenticated;
grant select, insert, update, delete on public.sleep_sessions to authenticated;
-- friendships has no grants on purpose: it is only changed through the functions below.

create policy "Read own profile" on public.profiles
  for select to authenticated using ((select auth.uid()) = id);
create policy "Update own profile" on public.profiles
  for update to authenticated using ((select auth.uid()) = id) with check ((select auth.uid()) = id);

create policy "Read own privacy settings" on public.privacy_settings
  for select to authenticated using ((select auth.uid()) = user_id);
create policy "Update own privacy settings" on public.privacy_settings
  for update to authenticated using ((select auth.uid()) = user_id) with check ((select auth.uid()) = user_id);

create policy "Read own friendships" on public.friendships
  for select to authenticated using ((select auth.uid()) in (requester_id, addressee_id));

create policy "Read own sleep" on public.sleep_sessions
  for select to authenticated using ((select auth.uid()) = user_id);
create policy "Add own sleep" on public.sleep_sessions
  for insert to authenticated with check ((select auth.uid()) = user_id);
create policy "Update own sleep" on public.sleep_sessions
  for update to authenticated using ((select auth.uid()) = user_id) with check ((select auth.uid()) = user_id);
create policy "Delete own sleep" on public.sleep_sessions
  for delete to authenticated using ((select auth.uid()) = user_id);

-- ---------------------------------------------------------------------------
-- Triggers
-- ---------------------------------------------------------------------------

create function private.touch_updated_at()
returns trigger language plpgsql set search_path = '' as $$
begin
  new.updated_at := now();
  return new;
end;
$$;

create trigger profiles_touch before update on public.profiles
  for each row execute function private.touch_updated_at();
create trigger privacy_settings_touch before update on public.privacy_settings
  for each row execute function private.touch_updated_at();

create function private.touch_synced_at()
returns trigger language plpgsql set search_path = '' as $$
begin
  new.synced_at := now();
  return new;
end;
$$;

create trigger sleep_sessions_touch before insert or update on public.sleep_sessions
  for each row execute function private.touch_synced_at();

-- Eight characters with no look-alikes (no 0/O or 1/I/L).
create function private.new_friend_code()
returns text language sql volatile set search_path = '' as $$
  select string_agg(
    substr('ABCDEFGHJKMNPQRSTUVWXYZ23456789', 1 + (get_byte(b.bytes, i) % 31), 1), '' order by i)
  from (select decode(replace(gen_random_uuid()::text, '-', ''), 'hex') as bytes) b,
       -- bytes 6 and 8 of a v4 UUID hold fixed bits, so they are skipped
       unnest(array[0, 1, 2, 3, 4, 5, 9, 10]) as i;
$$;

-- Creates the profile the first time someone signs in.
create function private.handle_new_user()
returns trigger language plpgsql security definer set search_path = '' as $$
declare
  v_name text := left(btrim(coalesce(
    nullif(btrim(new.raw_user_meta_data ->> 'full_name'), ''),
    nullif(btrim(new.raw_user_meta_data ->> 'name'), ''),
    'Sleeper')), 40);
  v_avatar text := coalesce(new.raw_user_meta_data ->> 'avatar_url', new.raw_user_meta_data ->> 'picture');
begin
  if v_avatar is not null and (v_avatar not like 'https://%' or char_length(v_avatar) > 1000) then
    v_avatar := null;
  end if;
  loop
    begin
      insert into public.profiles (id, display_name, avatar_url, friend_code)
      values (new.id, v_name, v_avatar, private.new_friend_code());
      exit;
    exception when unique_violation then
      -- The friend code was taken. Try another one, unless the profile itself already exists.
      if exists (select 1 from public.profiles where id = new.id) then exit; end if;
    end;
  end loop;
  insert into public.privacy_settings (user_id) values (new.id) on conflict do nothing;
  return new;
end;
$$;

create trigger on_auth_user_created after insert on auth.users
  for each row execute function private.handle_new_user();

-- Covers accounts that signed up before this file was run.
do $$
declare u record;
begin
  for u in select id, raw_user_meta_data from auth.users loop
    insert into public.profiles (id, display_name, friend_code)
    values (u.id, left(coalesce(nullif(btrim(u.raw_user_meta_data ->> 'full_name'), ''), 'Sleeper'), 40),
            private.new_friend_code())
    on conflict (id) do nothing;
    insert into public.privacy_settings (user_id) values (u.id) on conflict do nothing;
  end loop;
end;
$$;

-- ---------------------------------------------------------------------------
-- Private implementations (these bypass row level security, so each one checks auth.uid())
-- ---------------------------------------------------------------------------

create function private.require_user()
returns uuid language plpgsql stable set search_path = '' as $$
begin
  if auth.uid() is null then
    raise exception 'Sign in first' using errcode = '28000';
  end if;
  return auth.uid();
end;
$$;

create function private.visible_user_ids(p_me uuid)
returns setof uuid language sql stable set search_path = '' as $$
  select p_me
  union all
  select f.addressee_id from public.friendships f where f.requester_id = p_me and f.status = 'accepted'
  union all
  select f.requester_id from public.friendships f where f.addressee_id = p_me and f.status = 'accepted';
$$;

-- Local dates run up to a day behind UTC, so yesterday (UTC) can still be someone's "last night".
create function private.is_latest_night(p_night date)
returns boolean language sql stable set search_path = '' as $$
  select p_night >= (now() at time zone 'utc')::date - 1;
$$;

create function private.leaderboard(p_night date, p_days integer)
returns table (
  user_id uuid, display_name text, avatar_url text, is_me boolean,
  score integer, nights integer, asleep_seconds integer
)
language plpgsql stable security definer set search_path = '' as $$
declare
  v_me uuid := private.require_user();
  v_days integer := least(greatest(coalesce(p_days, 1), 1), 31);
begin
  return query
  select p.id, p.display_name, p.avatar_url, p.id = v_me,
         s.avg_score, coalesce(s.night_count, 0),
         case when p.id = v_me or ps.share_duration then s.avg_asleep end
  from private.visible_user_ids(v_me) as v(id)
  join public.profiles p on p.id = v.id
  join public.privacy_settings ps on ps.user_id = p.id
  left join lateral (
    select round(avg(x.score))::integer as avg_score,
           count(*)::integer as night_count,
           round(avg(x.asleep_seconds))::integer as avg_asleep
    from public.sleep_sessions x
    where x.user_id = p.id
      and x.night > p_night - v_days
      and x.night <= p_night
      -- Without shared history, friends only ever see the most recent night.
      and (p.id = v_me or ps.share_history or (v_days = 1 and private.is_latest_night(x.night)))
  ) s on true
  order by s.avg_score desc nulls last, lower(p.display_name), p.id;
end;
$$;

create function private.sleep_detail(p_user uuid, p_night date)
returns jsonb language plpgsql stable security definer set search_path = '' as $$
declare
  v_me uuid := private.require_user();
  v_own boolean := p_user = v_me;
  v_profile public.profiles;
  v_privacy public.privacy_settings;
  s public.sleep_sessions;
  v_sleep jsonb;
  v_history jsonb := '[]'::jsonb;
begin
  if not exists (select 1 from private.visible_user_ids(v_me) as v(id) where v.id = p_user) then
    raise exception 'You can only see the sleep of your friends' using errcode = '42501';
  end if;
  select * into v_profile from public.profiles where id = p_user;
  select * into v_privacy from public.privacy_settings where user_id = p_user;
  if v_own or v_privacy.share_history or private.is_latest_night(p_night) then
    select * into s from public.sleep_sessions where user_id = p_user and night = p_night;
  end if;

  if s.user_id is not null then
    v_sleep := jsonb_build_object(
      'night', s.night, 'score', s.score, 'score_source', s.score_source, 'source', s.source);
    if v_own or v_privacy.share_duration then
      v_sleep := v_sleep || jsonb_build_object('asleep_seconds', s.asleep_seconds);
    end if;
    if v_own or v_privacy.share_schedule then
      v_sleep := v_sleep || jsonb_build_object('started_at', s.started_at, 'ended_at', s.ended_at,
        'utc_offset_minutes', s.utc_offset_minutes);
    end if;
    if v_own or v_privacy.share_stages then
      v_sleep := v_sleep || jsonb_build_object(
        'deep_seconds', s.deep_seconds, 'light_seconds', s.light_seconds,
        'rem_seconds', s.rem_seconds, 'awake_seconds', s.awake_seconds,
        -- Real clock times would give away the hidden bedtime, so the timeline is shifted to start at zero.
        'stages', case when v_own or v_privacy.share_schedule then s.stages else (
          select coalesce(jsonb_agg(jsonb_build_object(
              'stage', e ->> 'stage',
              'start', (e ->> 'start')::bigint - extract(epoch from s.started_at)::bigint,
              'end', (e ->> 'end')::bigint - extract(epoch from s.started_at)::bigint) order by n), '[]'::jsonb)
          from jsonb_array_elements(s.stages) with ordinality as t(e, n)) end);
    end if;
    if v_own or v_privacy.share_restlessness then
      v_sleep := v_sleep || jsonb_build_object('restlessness', s.restlessness, 'awake_count', s.awake_count);
    end if;
    if v_own or v_privacy.share_vitals then
      v_sleep := v_sleep || jsonb_build_object('avg_heart_rate', s.avg_heart_rate, 'avg_spo2', s.avg_spo2,
        'avg_respiration', s.avg_respiration);
    end if;
  end if;

  if v_own or v_privacy.share_history then
    select coalesce(jsonb_agg(jsonb_build_object('night', h.night, 'score', h.score) order by h.night), '[]'::jsonb)
      into v_history
      from public.sleep_sessions h
      where h.user_id = p_user and h.night > p_night - 7 and h.night <= p_night;
  end if;

  return jsonb_build_object(
    'user_id', v_profile.id, 'display_name', v_profile.display_name, 'avatar_url', v_profile.avatar_url,
    'is_me', v_own, 'sleep', v_sleep, 'history', v_history,
    'shares', jsonb_build_object(
      'duration', v_own or v_privacy.share_duration, 'schedule', v_own or v_privacy.share_schedule,
      'stages', v_own or v_privacy.share_stages, 'restlessness', v_own or v_privacy.share_restlessness,
      'vitals', v_own or v_privacy.share_vitals, 'history', v_own or v_privacy.share_history));
end;
$$;

create function private.friends()
returns table (user_id uuid, display_name text, avatar_url text, state text)
language plpgsql stable security definer set search_path = '' as $$
declare v_me uuid := private.require_user();
begin
  return query
  select p.id, p.display_name, p.avatar_url,
         case when f.status = 'accepted' then 'friend'
              when f.requester_id = v_me then 'sent'
              else 'received' end
  from public.friendships f
  join public.profiles p
    on p.id = case when f.requester_id = v_me then f.addressee_id else f.requester_id end
  where v_me in (f.requester_id, f.addressee_id)
  order by lower(p.display_name), p.id;
end;
$$;

-- Returns 'sent', or 'accepted' when the other person had already asked you.
create function private.request_friend(p_code text)
returns text language plpgsql security definer set search_path = '' as $$
declare
  v_me uuid := private.require_user();
  v_them uuid;
begin
  select id into v_them from public.profiles
    where friend_code = upper(regexp_replace(coalesce(p_code, ''), '[^A-Za-z0-9]', '', 'g'));
  if v_them is null then
    raise exception 'No one has that friend code' using errcode = 'P0002';
  end if;
  if v_them = v_me then
    raise exception 'That is your own friend code' using errcode = '22023';
  end if;
  if (select count(*) from public.friendships where requester_id = v_me and status = 'pending') >= 50 then
    raise exception 'You have too many requests waiting for an answer' using errcode = '54000';
  end if;

  update public.friendships set status = 'accepted', responded_at = now()
    where requester_id = v_them and addressee_id = v_me and status = 'pending';
  if found then return 'accepted'; end if;

  insert into public.friendships (requester_id, addressee_id) values (v_me, v_them) on conflict do nothing;
  if not found then
    if exists (select 1 from public.friendships
               where status = 'accepted'
                 and least(requester_id, addressee_id) = least(v_me, v_them)
                 and greatest(requester_id, addressee_id) = greatest(v_me, v_them)) then
      raise exception 'You are already friends' using errcode = '23505';
    end if;
    raise exception 'You already sent a request' using errcode = '23505';
  end if;
  return 'sent';
end;
$$;

create function private.accept_friend(p_user uuid)
returns void language plpgsql security definer set search_path = '' as $$
declare v_me uuid := private.require_user();
begin
  update public.friendships set status = 'accepted', responded_at = now()
    where requester_id = p_user and addressee_id = v_me and status = 'pending';
  if not found then
    raise exception 'That request is no longer there' using errcode = 'P0002';
  end if;
end;
$$;

-- Declines a request, cancels one you sent, or ends a friendship.
create function private.remove_friend(p_user uuid)
returns void language plpgsql security definer set search_path = '' as $$
declare v_me uuid := private.require_user();
begin
  delete from public.friendships
    where (requester_id = v_me and addressee_id = p_user)
       or (requester_id = p_user and addressee_id = v_me);
end;
$$;

-- Removes the login; everything else follows through `on delete cascade`.
create function private.delete_account()
returns void language plpgsql security definer set search_path = '' as $$
declare v_me uuid := private.require_user();
begin
  delete from auth.users where id = v_me;
end;
$$;

-- ---------------------------------------------------------------------------
-- Public API: thin wrappers the app calls
-- ---------------------------------------------------------------------------

create function public.get_leaderboard(p_night date, p_days integer default 1)
returns table (
  user_id uuid, display_name text, avatar_url text, is_me boolean,
  score integer, nights integer, asleep_seconds integer
)
language sql stable set search_path = '' as $$ select * from private.leaderboard(p_night, p_days); $$;

create function public.get_sleep_detail(p_user uuid, p_night date)
returns jsonb language sql stable set search_path = '' as $$ select private.sleep_detail(p_user, p_night); $$;

create function public.get_friends()
returns table (user_id uuid, display_name text, avatar_url text, state text)
language sql stable set search_path = '' as $$ select * from private.friends(); $$;

create function public.request_friend(p_code text)
returns text language sql set search_path = '' as $$ select private.request_friend(p_code); $$;

create function public.accept_friend(p_user uuid)
returns void language sql set search_path = '' as $$ select private.accept_friend(p_user); $$;

create function public.remove_friend(p_user uuid)
returns void language sql set search_path = '' as $$ select private.remove_friend(p_user); $$;

create function public.delete_account()
returns void language sql set search_path = '' as $$ select private.delete_account(); $$;

revoke execute on all functions in schema private from public, anon, authenticated;
revoke execute on function
  public.get_leaderboard(date, integer), public.get_sleep_detail(uuid, date), public.get_friends(),
  public.request_friend(text), public.accept_friend(uuid), public.remove_friend(uuid), public.delete_account()
  from public, anon;

grant execute on function
  private.leaderboard(date, integer), private.sleep_detail(uuid, date), private.friends(),
  private.request_friend(text), private.accept_friend(uuid), private.remove_friend(uuid), private.delete_account()
  to authenticated;
grant execute on function
  public.get_leaderboard(date, integer), public.get_sleep_detail(uuid, date), public.get_friends(),
  public.request_friend(text), public.accept_friend(uuid), public.remove_friend(uuid), public.delete_account()
  to authenticated;

-- ---------------------------------------------------------------------------
-- Profile pictures: public to view by link, and each person can only write inside their own folder
-- ---------------------------------------------------------------------------

insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('avatars', 'avatars', true, 2097152, array['image/jpeg', 'image/png', 'image/webp'])
on conflict (id) do nothing;

create policy "Read own avatar files" on storage.objects for select to authenticated
  using (bucket_id = 'avatars' and (storage.foldername(name))[1] = (select auth.uid())::text);
create policy "Add own avatar files" on storage.objects for insert to authenticated
  with check (bucket_id = 'avatars' and (storage.foldername(name))[1] = (select auth.uid())::text);
create policy "Replace own avatar files" on storage.objects for update to authenticated
  using (bucket_id = 'avatars' and (storage.foldername(name))[1] = (select auth.uid())::text)
  with check (bucket_id = 'avatars' and (storage.foldername(name))[1] = (select auth.uid())::text);
create policy "Delete own avatar files" on storage.objects for delete to authenticated
  using (bucket_id = 'avatars' and (storage.foldername(name))[1] = (select auth.uid())::text);
