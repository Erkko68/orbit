import { describe, it } from 'node:test';
import assert from 'node:assert';
import { assertSucceeds } from '@firebase/rules-unit-testing';
import { serverTime, testEnv } from './setup.js';
import { SERVER_TIME, buildItems, buildSpace } from '../seed/generate.mjs';
import { write } from '../seed/rest.mjs';

const TODAY = { y: 2026, m: 12, d: 14 };

// The SDK's own value for the generator's marker.
function replaceTime(value) {
  if (value === SERVER_TIME) return serverTime();
  if (Array.isArray(value)) return value.map(replaceTime);
  if (value && typeof value === 'object') return Object.fromEntries(Object.entries(value).map(([k, v]) => [k, replaceTime(v)]));
  return value;
}

describe('Seed data for the performance pass (#124)', () => {
  it('is deterministic', () => {
    const a = buildItems({ spaceId: 's1', uid: 'alice', count: 50, today: TODAY });
    const b = buildItems({ spaceId: 's1', uid: 'alice', count: 50, today: TODAY });
    assert.deepStrictEqual(a, b);
  });

  it('follows the schema the rules do not check', () => {
    const items = buildItems({ spaceId: 's1', uid: 'alice', count: 1000, today: TODAY });
    assert.strictEqual(new Set(items.map((i) => i.id)).size, 1000);
    const scheduled = items.filter((i) => i.data.modules.schedule);
    assert.strictEqual(scheduled.length, 800);
    for (const { data } of items) {
      assert.strictEqual(data.status, 'open');
      const { schedule, recurrence, reminder } = data.modules;
      if (schedule) {
        assert.match(schedule.date, /^\d{4}-\d{2}-\d{2}$/);
        if (schedule.time) assert.match(schedule.time, /^([01]\d|2[0-3]):[0-5]\d$/);
      }
      assert.ok(!(recurrence || reminder) || schedule, 'a repeat or a reminder needs a schedule');
    }
  });

  it('encodes for REST: integers as strings, maps nested, server times as transforms', () => {
    const doc = write('p', 'spaces/s1', { name: 'A', accent: 0, memberIds: ['u'], ok: true, createdAt: SERVER_TIME, nested: { n: 3 } });
    assert.deepStrictEqual(doc.update.fields.accent, { integerValue: '0' });
    assert.deepStrictEqual(doc.update.fields.memberIds, { arrayValue: { values: [{ stringValue: 'u' }] } });
    assert.deepStrictEqual(doc.update.fields.nested, { mapValue: { fields: { n: { integerValue: '3' } } } });
    assert.ok(!('createdAt' in doc.update.fields));
    assert.deepStrictEqual(doc.updateTransforms, [{ fieldPath: 'createdAt', setToServerValue: 'REQUEST_TIME' }]);
    assert.deepStrictEqual(doc.currentDocument, { exists: false });
    assert.throws(() => write('p', 'x', { price: 1.5 }), /Cannot encode/);
  });

  it('is accepted by the rules: a space with its owner, then a thousand items', async () => {
    const db = testEnv.authenticatedContext('alice').firestore();
    const { space, member } = buildSpace({ uid: 'alice', displayName: 'Alice' });
    const spaceRef = db.collection('spaces').doc('s1');

    const first = db.batch();
    first.set(spaceRef, replaceTime(space));
    first.set(spaceRef.collection('members').doc('alice'), replaceTime(member));
    await assertSucceeds(first.commit());

    const items = buildItems({ spaceId: 's1', uid: 'alice', count: 1000, today: TODAY });
    for (let from = 0; from < items.length; from += 100) {
      const batch = db.batch();
      for (const { id, data } of items.slice(from, from + 100)) {
        batch.set(spaceRef.collection('items').doc(id), replaceTime(data));
      }
      await assertSucceeds(batch.commit());
    }

    let stored = 0;
    await testEnv.withSecurityRulesDisabled(async (context) => {
      stored = (await context.firestore().collection('spaces').doc('s1').collection('items').get()).size;
    });
    assert.strictEqual(stored, 1000);
  });
});
