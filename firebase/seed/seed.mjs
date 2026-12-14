// Seeds a big space into the dev project for the performance pass (#124): `node seed/seed.mjs` from `firebase/`.
//
// It signs in as a test account (an ordinary user, so the real rules apply: no admin credentials) and writes one
// space with that account as owner and COUNT open items, through the Firestore REST API. No dependencies.
//
//   FIREBASE_API_KEY  the project's web API key (Firebase console, project settings)
//   SEED_EMAIL, SEED_PASSWORD  an email/password account of the dev project, made for this
//   SEED_COUNT  items to write, 1000 by default
//   FIREBASE_PROJECT  defaults to the one in .firebaserc
//
// `--dry-run` prints what it would write and touches nothing. Deleting the space in the app leaves its items
// behind, unreadable and out of reach of the rules, so keep the space and run this once. Dev project only.
import fs from 'node:fs';
import { buildItems, buildSpace } from './generate.mjs';
import { write as createWrite } from './rest.mjs';

const dryRun = process.argv.includes('--dry-run');
const count = Number(process.env.SEED_COUNT ?? 1000);
const project = process.env.FIREBASE_PROJECT
  ?? JSON.parse(fs.readFileSync(new URL('../.firebaserc', import.meta.url), 'utf8')).projects.default;
const BATCH = 100;
const write = (path, data) => createWrite(project, path, data);

async function signIn() {
  const { FIREBASE_API_KEY: key, SEED_EMAIL: email, SEED_PASSWORD: password } = process.env;
  if (!key || !email || !password) throw new Error('Set FIREBASE_API_KEY, SEED_EMAIL and SEED_PASSWORD.');
  const response = await fetch(`https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=${key}`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ email, password, returnSecureToken: true }),
  });
  if (!response.ok) throw new Error(`Sign-in failed (${response.status}).`);
  const { idToken, localId } = await response.json();
  return { idToken, uid: localId };
}

async function commit(idToken, writes) {
  const response = await fetch(`https://firestore.googleapis.com/v1/projects/${project}/databases/(default)/documents:commit`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${idToken}` },
    body: JSON.stringify({ writes }),
  });
  if (!response.ok) throw new Error(`Commit failed (${response.status}): ${(await response.text()).slice(0, 300)}`);
}

const now = new Date();
const today = { y: now.getUTCFullYear(), m: now.getUTCMonth() + 1, d: now.getUTCDate() };
// One fixed space: run it once and keep it. Creating it again fails, which is the point (see performance.md).
const spaceId = 'perf-124';

if (dryRun) {
  const items = buildItems({ spaceId, uid: 'uid', count, today });
  console.log(`Project ${project}: space ${spaceId} with ${items.length} items in ${Math.ceil(items.length / BATCH)} batches.`);
  console.log(JSON.stringify(write(`spaces/${spaceId}/items/${items[5].id}`, items[5].data), null, 2));
} else {
  const { idToken, uid } = await signIn();
  const { space, member } = buildSpace({ uid, displayName: 'Perf seed' });
  await commit(idToken, [write(`spaces/${spaceId}`, space), write(`spaces/${spaceId}/members/${uid}`, member)]);
  const items = buildItems({ spaceId, uid, count, today });
  for (let from = 0; from < items.length; from += BATCH) {
    await commit(idToken, items.slice(from, from + BATCH).map(({ id, data }) => write(`spaces/${spaceId}/items/${id}`, data)));
    console.log(`${Math.min(from + BATCH, items.length)} / ${items.length}`);
  }
  console.log(`Seeded space ${spaceId} in ${project}.`);
}
