// The documents of a big space for the performance pass (#124): one space and its owner, and N open items that mix
// what the screens read (a date for the Calendar, an assignee, a checklist, a repeat, a reminder, effort).
// Pure and deterministic: the same arguments give the same documents, so two runs measure the same data.
// Server times are the SERVER_TIME marker; `seed.mjs` turns it into a REST transform and the rules test into
// `serverTimestamp()`.

export const SERVER_TIME = Symbol('serverTime');

const WORDS = ['Water plants', 'Take out bins', 'Buy milk', 'Pay rent', 'Clean kitchen', 'Book dentist', 'Fix shelf',
  'Call landlord', 'Laundry', 'Plan dinner', 'Renew insurance', 'Vacuum', 'Groceries', 'Feed the cat', 'Tidy desk'];

// mulberry32: a tiny seeded generator, enough to spread dates and times without Math.random.
function random(seed) {
  let a = seed >>> 0;
  return () => {
    a = (a + 0x6d2b79f5) >>> 0;
    let t = a;
    t = Math.imul(t ^ (t >>> 15), t | 1);
    t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

function day(today, offset) {
  const date = new Date(Date.UTC(today.y, today.m - 1, today.d + offset));
  return date.toISOString().slice(0, 10);
}

export function buildSpace({ uid, displayName, name = 'Performance pass (#124)' }) {
  return {
    space: { name, accent: 0, memberIds: [uid], createdBy: uid, ownerId: uid, createdAt: SERVER_TIME },
    member: { role: 'owner', displayName, joinedAt: SERVER_TIME },
  };
}

// Kinds 0 to 7 have a date, the odd ones also a time. `next` is called in the same order as before, so the documents
// stay the same as those already seeded.
function schedule(kind, today, next) {
  const result = { date: day(today, Math.floor(next() * 181) - 30) };
  if (kind % 2 === 1) result.time = `${String(7 + Math.floor(next() * 14)).padStart(2, '0')}:${next() < 0.5 ? '00' : '30'}`;
  return result;
}

const STEPS = Object.fromEntries([0, 1, 2].map((n) => [`e${n}`, { text: `Step ${n + 1}`, checked: false, order: n }]));

function modulesFor(kind, today, uid, next) {
  const modules = {};
  if (kind <= 7) modules.schedule = schedule(kind, today, next);
  if (kind === 4) modules.recurrence = { unit: 'week', every: 1, weekdays: [1, 3] };
  if (kind === 5) {
    modules.assignment = { mode: 'member', assigneeIds: [uid] };
    modules.checklist = { entries: structuredClone(STEPS) };
  }
  if (kind === 6) modules.effort = { minutes: 5 * (1 + Math.floor(next() * 24)) };
  if (kind === 7) modules.reminder = { offsetsMinutes: [60] };
  return modules;
}

// `today` is { y, m, d }. Dates fall from 30 days before it to 150 after: the Calendar has busy and empty days, a
// month's agenda holds a realistic share of the items, and only about a sixth of them are overdue.
export function buildItems({ spaceId, uid, count = 1000, today }) {
  const next = random(124);
  const items = [];
  for (let i = 0; i < count; i++) {
    const kind = i % 10;
    const title = `${WORDS[i % WORDS.length]} ${String(i + 1).padStart(4, '0')}`;
    const modules = modulesFor(kind, today, uid, next);
    const data = { spaceId, title, status: 'open', createdBy: uid, createdAt: SERVER_TIME, modules };
    if (kind === 9) data.description = 'A longer note, as an item that carries its own text.';
    items.push({ id: `perf-${String(i + 1).padStart(4, '0')}`, data });
  }
  return items;
}
