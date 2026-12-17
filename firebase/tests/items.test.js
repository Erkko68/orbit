import { describe, it, beforeEach } from 'node:test';
import assert from 'node:assert';
import { assertFails, assertSucceeds } from '@firebase/rules-unit-testing';
import { firebase, serverTime, testEnv } from './setup.js';

describe('Items subcollection', () => {
  beforeEach(async () => {
    await testEnv.withSecurityRulesDisabled(async (context) => {
      const db = context.firestore();
      await db.collection('spaces').doc('s1').set({
        name: 'Home',
        accent: 0,
        memberIds: ['alice', 'charlie'],
        createdBy: 'alice',
      });
      await db.collection('spaces').doc('s1').collection('members').doc('alice').set({
        role: 'owner',
        displayName: 'Alice',
      });
      await db.collection('spaces').doc('s1').collection('members').doc('charlie').set({
        role: 'member',
        displayName: 'Charlie',
      });
      await db.collection('spaces').doc('s1').collection('items').doc('item1').set({
        spaceId: 's1',
        title: 'Buy milk',
        status: 'open',
        createdBy: 'alice',
      });
    });
  });

  it('allows space members to read items, denies non-members', async () => {
    const charlieDb = testEnv.authenticatedContext('charlie').firestore();
    const davidDb = testEnv.authenticatedContext('david').firestore();

    const memberRead = await assertSucceeds(
      charlieDb.collection('spaces').doc('s1').collection('items').doc('item1').get()
    );
    assert.strictEqual(memberRead.data().title, 'Buy milk');

    const nonMemberRead = await assertFails(
      davidDb.collection('spaces').doc('s1').collection('items').doc('item1').get()
    );
    assert.ok(nonMemberRead);
  });

  it('keeps items readable and blocks writes in an archived space until restoration', async () => {
    const space = (uid) => testEnv.authenticatedContext(uid).firestore().collection('spaces').doc('s1');
    const owner = space('alice');
    const member = space('charlie');
    const existing = owner.collection('items').doc('item1');
    const newItem = member.collection('items').doc('item2');
    const draft = { spaceId: 's1', title: 'Clean kitchen', status: 'open', createdBy: 'charlie', createdAt: serverTime() };
    await assertSucceeds(owner.update({ archived: true }));
    await assertSucceeds(member.collection('items').doc('item1').get());
    await assertFails(newItem.set(draft));
    await assertFails(existing.update({ title: 'Changed' }));
    await assertFails(existing.delete());
    await assertSucceeds(owner.update({ archived: false }));
    await assertSucceeds(existing.update({ title: 'Changed' }));
    await assertSucceeds(newItem.set(draft));
  });

  it('allows members to create items with matching spaceId and createdBy', async () => {
    const charlieDb = testEnv.authenticatedContext('charlie').firestore();
    const createSuccess = await assertSucceeds(
      charlieDb.collection('spaces').doc('s1').collection('items').doc('item2').set({
        spaceId: 's1',
        title: 'Clean kitchen',
        status: 'open',
        createdBy: 'charlie',
        createdAt: serverTime(),
      })
    );
    assert.ok(!createSuccess);
  });

  it('denies creating items if user is non-member or createdBy / spaceId do not match', async () => {
    const charlieDb = testEnv.authenticatedContext('charlie').firestore();
    const davidDb = testEnv.authenticatedContext('david').firestore();

    const nonMemberCreate = await assertFails(
      davidDb.collection('spaces').doc('s1').collection('items').doc('item3').set({
        spaceId: 's1',
        title: 'Hacked item',
        status: 'open',
        createdBy: 'david',
        createdAt: serverTime(),
      })
    );
    assert.ok(nonMemberCreate);

    const fakeCreator = await assertFails(
      charlieDb.collection('spaces').doc('s1').collection('items').doc('item4').set({
        spaceId: 's1',
        title: 'Forged item',
        status: 'open',
        createdBy: 'alice',
        createdAt: serverTime(),
      })
    );
    assert.ok(fakeCreator);

    const wrongSpace = await assertFails(
      charlieDb.collection('spaces').doc('s1').collection('items').doc('item5').set({
        spaceId: 'other-space',
        title: 'Wrong space item',
        status: 'open',
        createdBy: 'charlie',
        createdAt: serverTime(),
      })
    );
    assert.ok(wrongSpace);
  });

  it('allows members to update and complete items, denies non-members', async () => {
    const charlieDb = testEnv.authenticatedContext('charlie').firestore();
    const davidDb = testEnv.authenticatedContext('david').firestore();

    const updateSuccess = await assertSucceeds(
      charlieDb.collection('spaces').doc('s1').collection('items').doc('item1').update({
        status: 'done',
        completedBy: 'charlie',
      })
    );
    assert.ok(!updateSuccess);

    const nonMemberUpdate = await assertFails(
      davidDb.collection('spaces').doc('s1').collection('items').doc('item1').update({
        status: 'open',
      })
    );
    assert.ok(nonMemberUpdate);
  });

  it('denies an item without a valid title or that starts done', async () => {
    const charlieDb = testEnv.authenticatedContext('charlie').firestore();
    const items = charlieDb.collection('spaces').doc('s1').collection('items');
    const item = { spaceId: 's1', title: 'Clean kitchen', status: 'open', createdBy: 'charlie', createdAt: serverTime() };

    await assertFails(items.doc('blank').set({ ...item, title: '   ' }));
    await assertFails(items.doc('long').set({ ...item, title: 'x'.repeat(121) }));
    await assertFails(items.doc('done').set({ ...item, status: 'done' }));
    await assertSucceeds(items.doc('longest').set({ ...item, title: 'x'.repeat(120) }));
  });

  it('denies an update that rewrites how the item was created or breaks its fields', async () => {
    const charlieDb = testEnv.authenticatedContext('charlie').firestore();
    const item = charlieDb.collection('spaces').doc('s1').collection('items').doc('item1');

    await assertFails(item.update({ createdBy: 'charlie' }));
    await assertFails(item.update({ spaceId: 'other-space' }));
    await assertFails(item.update({ createdAt: serverTime() }));
    await assertFails(item.update({ title: '' }));
    await assertFails(item.update({ status: 'archived' }));
    await assertFails(item.update({ status: 'done', completedBy: 'alice' }));
  });

  it('allows a boolean fairness flag only on a rotation', async () => {
    const db = testEnv.authenticatedContext('alice').firestore();
    const items = db.collection('spaces/s1/items');
    const draft = { spaceId: 's1', title: 'Bins', status: 'open', createdBy: 'alice', createdAt: serverTime() };
    const rotation = { mode: 'rotation', assigneeIds: ['alice'], rotation: ['alice', 'charlie'] };
    await assertFails(items.doc('fair').set({ ...draft, modules: { assignment: { ...rotation, fair: 'yes' } } }));
    await assertSucceeds(items.doc('fair').set({ ...draft, modules: { assignment: { ...rotation, fair: true } } }));
    await assertFails(items.doc('fair').update({ 'modules.assignment.fair': null }));
    await assertFails(items.doc('fair').update({ 'modules.assignment': { mode: 'anyone', fair: true } }));
    await assertSucceeds(items.doc('fair').update({ 'modules.assignment.fair': firebase.firestore.FieldValue.delete() }));
  });

  it('lets any member reopen an item', async () => {
    const charlieDb = testEnv.authenticatedContext('charlie').firestore();
    const item = charlieDb.collection('spaces').doc('s1').collection('items').doc('item1');
    await assertSucceeds(item.update({ status: 'done', completedBy: 'charlie' }));

    const aliceDb = testEnv.authenticatedContext('alice').firestore();
    await assertSucceeds(
      aliceDb.collection('spaces').doc('s1').collection('items').doc('item1').update({
        status: 'open',
        completedBy: firebase.firestore.FieldValue.delete(),
      })
    );
  });

  it('lets the creator, an admin or the owner delete an item, and no other member', async () => {
    const charlieDb = testEnv.authenticatedContext('charlie').firestore();
    const aliceDb = testEnv.authenticatedContext('alice').firestore();
    const davidDb = testEnv.authenticatedContext('david').firestore();
    const items = (db) => db.collection('spaces').doc('s1').collection('items');

    await assertFails(items(davidDb).doc('item1').delete());
    await assertFails(items(charlieDb).doc('item1').delete());

    await assertSucceeds(items(charlieDb).doc('mine').set({
      spaceId: 's1',
      title: 'Water plants',
      status: 'open',
      createdBy: 'charlie',
      createdAt: serverTime(),
    }));
    await assertSucceeds(items(charlieDb).doc('mine').delete());

    await assertSucceeds(items(aliceDb).doc('item1').delete());
  });

  // The assistant's plan (#76): a new space, its owner and its first items, all in one batch.
  it('creates a new space and its first items in one batch, a cost included', async () => {
    const davidDb = testEnv.authenticatedContext('david').firestore();
    const space = davidDb.collection('spaces').doc('s2');
    const batch = davidDb.batch();
    batch.set(space, {
      name: 'David Space', accent: 2, memberIds: ['david'], createdBy: 'david', ownerId: 'david', createdAt: serverTime(),
    });
    batch.set(space.collection('members').doc('david'), { role: 'owner', displayName: 'David' });
    batch.set(space.collection('items').doc('i1'), {
      spaceId: 's2', title: 'Bins', status: 'open', createdBy: 'david', createdAt: serverTime(),
    });
    batch.set(space.collection('items').doc('i2'), {
      spaceId: 's2', title: 'Rent', status: 'open', createdBy: 'david', createdAt: serverTime(),
      modules: { cost: { paidBy: 'david', split: { david: 1 } } },
    });
    await assertSucceeds(batch.commit());
  });

  it('denies items in a space that does not exist, or that the batch leaves the caller out of', async () => {
    const davidDb = testEnv.authenticatedContext('david').firestore();
    await assertFails(davidDb.collection('spaces').doc('nowhere').collection('items').doc('i1').set({
      spaceId: 'nowhere', title: 'Bins', status: 'open', createdBy: 'david', createdAt: serverTime(),
    }));

    const charlieDb = testEnv.authenticatedContext('charlie').firestore();
    const batch = charlieDb.batch();
    batch.update(charlieDb.collection('spaces').doc('s1'), { memberIds: ['alice'], formerMembers: { charlie: 'Charlie' } });
    batch.delete(charlieDb.collection('spaces').doc('s1').collection('members').doc('charlie'));
    batch.set(charlieDb.collection('spaces').doc('s1').collection('items').doc('i9'), {
      spaceId: 's1', title: 'Bins', status: 'open', createdBy: 'charlie', createdAt: serverTime(),
    });
    await assertFails(batch.commit());
  });
});
