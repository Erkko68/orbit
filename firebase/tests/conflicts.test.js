// Two members edit the same document while offline (#85). Each client below is a phone: it reads the document, loses
// the network, writes the way the repositories do (one field path per field, FirestoreItemRepository and
// FirestoreExpenseRepository), and comes back. The rules are the real ones, so a merge the rules would refuse fails too.
// What these tests pin down: edits to different fields both survive; on the same field the write that reaches the
// server last wins (not the one made last on the clock); and an edit that writes fields it did not change loses what
// another phone did meanwhile, which is why the repositories write only what changed.
import { describe, it, beforeEach } from 'node:test';
import assert from 'node:assert';
import { assertFails, assertSucceeds } from '@firebase/rules-unit-testing';
import { firebase, serverTime, testEnv } from './setup.js';

describe('Conflicts between offline edits', () => {
  const space = (db) => db.collection('spaces').doc('s1');

  beforeEach(async () => {
    await testEnv.withSecurityRulesDisabled(async (context) => {
      const db = context.firestore();
      await space(db).set({ name: 'Home', accent: 0, memberIds: ['alice', 'charlie'], createdBy: 'alice' });
      await space(db).collection('members').doc('alice').set({ role: 'owner', displayName: 'Alice' });
      await space(db).collection('members').doc('charlie').set({ role: 'member', displayName: 'Charlie' });
      await space(db).collection('items').doc('i1').set({
        spaceId: 's1',
        title: 'Bins',
        status: 'open',
        createdBy: 'alice',
        modules: {
          schedule: { date: '2026-12-01' },
          checklist: { entries: { e1: { text: 'Milk', checked: false, order: 0 } } },
        },
      });
      await space(db).collection('expenses').doc('x1').set({
        spaceId: 's1',
        title: 'Groceries',
        paidBy: 'alice',
        split: { alice: 600, charlie: 600 },
        date: '2026-11-30',
        createdBy: 'alice',
        createdAt: serverTime(),
        kind: 'expense',
      });
    });
  });

  // A phone that has the document in its cache and then loses the network.
  async function phone(uid, collection, id) {
    const db = testEnv.authenticatedContext(uid).firestore();
    const ref = space(db).collection(collection).doc(id);
    await ref.get();
    await db.disableNetwork();
    return { db, ref };
  }

  const serverCopy = async (collection, id) => {
    let data;
    await testEnv.withSecurityRulesDisabled(async (context) => {
      data = (await space(context.firestore()).collection(collection).doc(id).get()).data();
    });
    return data;
  };

  // Queues the write without waiting for it: offline it cannot settle until the network is back.
  const queue = (ref, ...fieldsAndValues) => ref.update(...fieldsAndValues);

  it('keeps both edits of different fields of one item', async () => {
    const alice = await phone('alice', 'items', 'i1');
    const charlie = await phone('charlie', 'items', 'i1');

    const renamed = queue(alice.ref, 'title', 'Take the bins out');
    const moved = queue(charlie.ref, 'modules.schedule', { date: '2026-12-05', time: '20:00' });
    const ticked = queue(charlie.ref, 'modules.checklist.entries.e1.checked', true);

    await alice.db.enableNetwork();
    await assertSucceeds(renamed);
    await charlie.db.enableNetwork();
    await assertSucceeds(moved);
    await assertSucceeds(ticked);

    const item = await serverCopy('items', 'i1');
    assert.strictEqual(item.title, 'Take the bins out');
    assert.deepStrictEqual(item.modules.schedule, { date: '2026-12-05', time: '20:00' });
    assert.strictEqual(item.modules.checklist.entries.e1.checked, true);
    assert.strictEqual(item.modules.checklist.entries.e1.text, 'Milk');
  });

  it('lets the write that reaches the server last win on the same field of an item', async () => {
    const alice = await phone('alice', 'items', 'i1');
    const charlie = await phone('charlie', 'items', 'i1');

    // Charlie edits first by the clock, but Alice's phone reconnects first.
    const charliesTitle = queue(charlie.ref, 'title', 'Bins, Tuesday');
    const alicesTitle = queue(alice.ref, 'title', 'Bins, Monday');

    await alice.db.enableNetwork();
    await assertSucceeds(alicesTitle);
    await charlie.db.enableNetwork();
    await assertSucceeds(charliesTitle);

    assert.strictEqual((await serverCopy('items', 'i1')).title, 'Bins, Tuesday');
  });

  it('keeps both edits of different fields of one expense when each writes only what it changed', async () => {
    const alice = await phone('alice', 'expenses', 'x1');
    const charlie = await phone('charlie', 'expenses', 'x1');

    const renamed = queue(alice.ref, 'title', 'Groceries and bins');
    const redated = queue(charlie.ref, 'date', '2026-12-02');

    await alice.db.enableNetwork();
    await charlie.db.enableNetwork();
    await assertSucceeds(renamed);
    await assertSucceeds(redated);

    const expense = await serverCopy('expenses', 'x1');
    assert.strictEqual(expense.title, 'Groceries and bins');
    assert.strictEqual(expense.date, '2026-12-02');
  });

  it('loses the other phone\'s change when an edit rewrites fields it did not change', async () => {
    const alice = await phone('alice', 'expenses', 'x1');
    const charlie = await phone('charlie', 'expenses', 'x1');

    // What the expense repository used to write: every field, from the copy this phone had.
    const renamed = queue(alice.ref, 'title', 'Groceries and bins', 'paidBy', 'alice', 'date', '2026-11-30');
    const redated = queue(charlie.ref, 'title', 'Groceries', 'paidBy', 'alice', 'date', '2026-12-02');

    await alice.db.enableNetwork();
    await assertSucceeds(renamed);
    await charlie.db.enableNetwork();
    await assertSucceeds(redated);

    const expense = await serverCopy('expenses', 'x1');
    assert.strictEqual(expense.date, '2026-12-02');
    assert.strictEqual(expense.title, 'Groceries', 'Alice\'s new title was overwritten with the old one');
  });

  it('refuses the edit of an item the other phone deleted, and does not bring it back', async () => {
    const alice = await phone('alice', 'items', 'i1');
    const charlie = await phone('charlie', 'items', 'i1');

    const deleted = alice.ref.delete();
    const renamed = queue(charlie.ref, 'title', 'Bins, again');
    renamed.catch(() => {});

    await alice.db.enableNetwork();
    await assertSucceeds(deleted);
    await charlie.db.enableNetwork();
    await assertFails(renamed);

    assert.strictEqual(await serverCopy('items', 'i1'), undefined);
  });

  describe('the split and the allocation of an expense', () => {
    // Both phones start from split {alice, charlie} with an allocation that covers them.
    beforeEach(async () => {
      await testEnv.withSecurityRulesDisabled(async (context) => {
        await space(context.firestore()).collection('expenses').doc('x1').update({
          customAllocation: { alice: true, charlie: true },
        });
      });
    });

    // Alice takes Charlie out of the expense: the split and the allocation shrink together.
    const takeCharlieOut = (ref) =>
      queue(ref, 'split', { alice: 1200 }, 'customAllocation', { alice: true });

    it('is refused when a phone writes the split alone over the other phone\'s allocation', async () => {
      const alice = await phone('alice', 'expenses', 'x1');
      const charlie = await phone('charlie', 'expenses', 'x1');

      const shrunk = takeCharlieOut(alice.ref);
      const resplit = queue(charlie.ref, 'split', { alice: 700, charlie: 500 });
      resplit.catch(() => {});

      await alice.db.enableNetwork();
      await assertSucceeds(shrunk);
      await charlie.db.enableNetwork();
      await assertFails(resplit);

      assert.deepStrictEqual((await serverCopy('expenses', 'x1')).split, { alice: 1200 });
    });

    it('stays valid when each phone writes both together, and the later write wins whole', async () => {
      const alice = await phone('alice', 'expenses', 'x1');
      const charlie = await phone('charlie', 'expenses', 'x1');

      const shrunk = takeCharlieOut(alice.ref);
      const resplit = queue(
        charlie.ref,
        'split', { alice: 700, charlie: 500 },
        'customAllocation', { alice: true, charlie: false },
      );

      await alice.db.enableNetwork();
      await assertSucceeds(shrunk);
      await charlie.db.enableNetwork();
      await assertSucceeds(resplit);

      const expense = await serverCopy('expenses', 'x1');
      assert.deepStrictEqual(expense.split, { alice: 700, charlie: 500 });
      assert.deepStrictEqual(expense.customAllocation, { alice: true, charlie: false });
    });
  });

  it('removes a field with a delete and leaves the rest of the expense alone', async () => {
    await testEnv.withSecurityRulesDisabled(async (context) => {
      await space(context.firestore()).collection('expenses').doc('x1').update({ customAllocation: { alice: true, charlie: true } });
    });
    const alice = await phone('alice', 'expenses', 'x1');
    const charlie = await phone('charlie', 'expenses', 'x1');

    const cleared = queue(alice.ref, 'customAllocation', firebase.firestore.FieldValue.delete());
    const redated = queue(charlie.ref, 'date', '2026-12-03');

    await alice.db.enableNetwork();
    await charlie.db.enableNetwork();
    await assertSucceeds(cleared);
    await assertSucceeds(redated);

    const expense = await serverCopy('expenses', 'x1');
    assert.strictEqual('customAllocation' in expense, false);
    assert.strictEqual(expense.date, '2026-12-03');
  });
});
