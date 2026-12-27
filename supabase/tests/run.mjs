// Runs the migration on a throwaway in-memory Postgres and checks who can see what.
//   npm install --no-save @electric-sql/pglite && node supabase/tests/run.mjs
import { readFileSync, readdirSync } from 'node:fs'
import { createRequire } from 'node:module'
import { pathToFileURL } from 'node:url'
import path from 'node:path'

const require = createRequire(path.join(process.cwd(), 'x.js'))
const { PGlite } = await import(pathToFileURL(require.resolve('@electric-sql/pglite')))
const root = path.resolve(import.meta.dirname, '../migrations')
const db = new PGlite()

// The parts of a Supabase project the migration relies on.
await db.exec(`
  create role anon; create role authenticated; create role service_role;
  create schema auth; create schema storage;
  create table auth.users (id uuid primary key, raw_user_meta_data jsonb);
  create function auth.uid() returns uuid language sql stable as
    $$ select nullif(current_setting('request.uid', true), '')::uuid $$;
  grant usage on schema auth, public, storage to anon, authenticated;
  alter default privileges in schema public grant all on tables to anon, authenticated;
  create table storage.buckets (id text primary key, name text, public boolean, file_size_limit bigint, allowed_mime_types text[]);
  create table storage.objects (id uuid default gen_random_uuid(), bucket_id text, name text);
  alter table storage.objects enable row level security;
  grant all on storage.objects to authenticated;
  create function storage.foldername(name text) returns text[] language sql as $$ select (string_to_array(name, '/'))[1:1] $$;
`)
const [ann, ben, cat] = ['a', 'b', 'c'].map(c => `${c.repeat(8)}-0000-4000-8000-000000000000`)
await db.query(`insert into auth.users values ($1, '{"full_name":"Ann"}')`, [ann])
for (const f of readdirSync(root).sort()) await db.exec(readFileSync(path.join(root, f), 'utf8'))
await db.query(`insert into auth.users values ($1, '{"full_name":"Ben","avatar_url":"https://x/y.png"}'), ($2, '{"avatar_url":"http://bad"}')`, [ben, cat])

const day = n => new Date(Date.now() - n * 864e5).toISOString().slice(0, 10)
const today = day(0)

let failed = 0
const check = (name, ok) => { console.log(`${ok ? 'ok  ' : 'FAIL'} ${name}`); if (!ok) failed++ }
const as = async (uid, sql, args = [], role = 'authenticated') => {
  await db.exec(`set role ${role}; select set_config('request.uid', '${uid ?? ''}', false)`)
  try { return (await db.query(sql, args)).rows } finally { await db.exec('reset role') }
}
const denied = async (name, ...a) => {
  try { await as(...a); check(name, false) } catch (e) { check(`${name} (${e.message})`, true) }
}
const board = (u, days = 1) => as(u, `select * from get_leaderboard('${today}', ${days})`)
const detail = async (u, who, night = today) => (await as(u, `select get_sleep_detail($1, $2) d`, [who, night]))[0].d
const addSleep = (u, night, score) => as(u, `insert into sleep_sessions
  (user_id, night, score, score_source, source, started_at, ended_at, asleep_seconds, deep_seconds, avg_heart_rate, restlessness, stages)
  values ($1, $2::date, $3, 'garmin', 'garmin', $2::date - interval '1 hour', $2::date + interval '7 hours', 27000, 5000, 52, 'calm',
  jsonb_build_array(jsonb_build_object('stage','deep','start',extract(epoch from $2::date - interval '1 hour')::bigint,'end',extract(epoch from $2::date)::bigint)))`, [u, night, score])

const code = async u => (await as(u, 'select friend_code from profiles'))[0].friend_code
const [annCode, benCode] = [await code(ann), await code(ben)]
check('existing and new accounts get a profile', /^[A-HJKMNP-Z2-9]{8}$/.test(annCode) && /^[A-HJKMNP-Z2-9]{8}$/.test(benCode))
const c = (await as(cat, 'select * from profiles'))
check('only own profile is readable, unsafe avatar dropped', c.length === 1 && c[0].display_name === 'Sleeper' && c[0].avatar_url === null)

await addSleep(ann, today, 82); await addSleep(ben, today, 91); await addSleep(ben, day(3), 71)
check('strangers are not on the leaderboard', (await board(ann)).length === 1)
await denied('strangers cannot open details', ann, `select get_sleep_detail('${ben}', '${today}')`)
await denied('cannot insert sleep for someone else', ann, `insert into sleep_sessions (user_id, night, score, score_source, source, started_at, ended_at, asleep_seconds) values ('${cat}', '${today}', 99, 'garmin','garmin', now(), now() + interval '8h', 1)`)
await denied('cannot create a friendship directly', ann, `insert into friendships values ('${ben}', '${ann}', 'accepted')`)
await denied('cannot change own friend code', ann, `update profiles set friend_code = 'AAAAAAAA'`)
await denied('score over 100 is rejected', ann, `update sleep_sessions set score = 101`)

await denied('unknown friend code', ann, `select request_friend('ZZZZZZZZ')`)
await denied('own friend code', ann, `select request_friend('${annCode}')`)
check('request sent, code format is forgiving', (await as(ann, 'select request_friend($1) r', [` ${benCode.slice(0, 4).toLowerCase()}-${benCode.slice(4)}`]))[0].r === 'sent')
await denied('duplicate request', ann, `select request_friend('${benCode}')`)
check('pending request shares nothing', (await board(ann)).length === 1)
await denied('sender cannot accept their own request', ann, `select accept_friend('${ben}')`)
check('received state', (await as(ben, 'select * from get_friends()'))[0].state === 'received')
await as(ben, 'select accept_friend($1)', [ann])

const b = await board(ann)
check('leaderboard order', b.length === 2 && b[0].display_name === 'Ben' && b[0].score === 91 && b[1].is_me)
check('seven day average', (await board(ann, 7)).find(r => r.user_id === ben).score === 81)
let d = await detail(ann, ben)
check('bedtime and vitals hidden by default', !('started_at' in d.sleep) && !('avg_heart_rate' in d.sleep) && d.shares.vitals === false)
check('hidden bedtime is not leaked by the timeline', d.sleep.stages[0].start === 0 && d.sleep.stages[0].end === 3600)
await as(ben, 'update privacy_settings set share_duration=false, share_stages=false, share_restlessness=false, share_history=false')
d = await detail(ann, ben)
check('only the score is left when all is hidden', d.sleep.score === 91 && Object.keys(d.sleep).sort().join() === 'night,score,score_source,source' && d.history.length === 0)
check('leaderboard hides duration', (await board(ann)).find(r => r.user_id === ben).asleep_seconds === null)
check('average hidden without shared history', (await board(ann, 7)).find(r => r.user_id === ben).score === null)
check('older nights hidden without shared history', (await detail(ann, ben, day(3))).sleep === null
  && (await as(ann, `select * from get_leaderboard('${day(3)}')`)).find(r => r.user_id === ben).score === null)
check('owner still sees everything', (await detail(ben, ben)).sleep.avg_heart_rate === 52)
check('friend rows are not directly readable', (await as(ann, 'select * from sleep_sessions')).length === 1)
await as(ann, `update privacy_settings set share_vitals = true where user_id = '${ben}'`)
check('cannot change a friend\'s privacy', (await detail(ann, ben)).shares.vitals === false)

await denied('signed out cannot read tables', null, 'select * from profiles', [], 'anon')
await denied('signed out cannot call functions', null, `select * from get_leaderboard('${today}')`, [], 'anon')
await denied('no user id is refused', null, `select * from get_leaderboard('${today}')`)
await denied('avatar in someone else\'s folder', ann, `insert into storage.objects (bucket_id, name) values ('avatars', '${ben}/a.jpg')`)
await as(ann, `insert into storage.objects (bucket_id, name) values ('avatars', '${ann}/a.jpg')`)
await as(ann, 'select remove_friend($1)', [ben])
check('removing a friend ends access', (await board(ben)).length === 1)
await as(ann, 'select delete_account()')
check('deleting an account removes its data', (await db.query('select 1 from sleep_sessions where user_id = $1', [ann])).rows.length === 0)

console.log(failed ? `\n${failed} failed` : '\nAll passed')
process.exit(failed ? 1 : 0)
