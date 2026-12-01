import { describe, it, beforeEach } from 'node:test';
import assert from 'node:assert/strict';
import { assertFails, assertSucceeds } from '@firebase/rules-unit-testing';
import { firebase, serverTime, testEnv } from './setup.js';

describe('Space currency', () => {
  beforeEach(async () => {
    await testEnv.withSecurityRulesDisabled(async context => {
      const space = context.firestore().collection('spaces').doc('currency');
      await space.set({ name: 'Home', accent: 0, memberIds: ['owner', 'admin', 'member'], createdBy: 'owner' });
      for (const role of ['owner', 'admin', 'member']) {
        await space.collection('members').doc(role).set({ role, displayName: role });
      }
    });
  });

  const space = uid => testEnv.authenticatedContext(uid).firestore().collection('spaces').doc('currency');

  it('lets managers add currency to legacy spaces and change precision without rewriting money', async () => {
    await assertSucceeds(space('owner').update({ currency: 'EUR' }));
    await assertSucceeds(space('admin').update({ currency: 'JPY' }));
    await assertSucceeds(space('admin').update({ currency: 'KWD' }));
    await assertSucceeds(space('owner').update({ currency: 'CLF' }));
    assert.equal((await space('owner').get()).data().name, 'Home');
  });

  it('refuses members, outsiders, invalid codes, null and removing an established currency', async () => {
    await assertFails(space('member').update({ currency: 'USD' }));
    await assertFails(space('outsider').update({ currency: 'USD' }));
    for (const currency of ['ABC', 'eur', '', null, 123, 'XAU']) {
      await assertFails(space('owner').update({ currency }));
    }
    await assertSucceeds(space('owner').update({ currency: 'EUR' }));
    await assertFails(space('owner').update({ currency: firebase.firestore.FieldValue.delete() }));
  });

  it('checks currency on creation while preserving old client creation', async () => {
    const db = testEnv.authenticatedContext('new-owner').firestore();
    const fields = { name: 'Trip', accent: 0, memberIds: ['new-owner'], createdBy: 'new-owner', ownerId: 'new-owner', createdAt: serverTime() };
    await assertSucceeds(db.collection('spaces').doc('legacy').set(fields));
    await assertSucceeds(db.collection('spaces').doc('new').set({ ...fields, currency: 'KWD' }));
    await assertFails(db.collection('spaces').doc('invalid').set({ ...fields, currency: 'ABC' }));
  });
  it('validates every supported monetary scale and rejects queued incompatible writes', async () => {
    const root = space('owner');
    const expense = amountDecimals => ({spaceId: 'currency', title: 'Food', paidBy: 'owner',
      split: {owner: 100}, date: '2026-12-01', createdBy: 'owner', createdAt: serverTime(),
      kind: 'expense', amountDecimals});
    for (const [currency, decimals] of [['JPY', 0], ['EUR', 2], ['KWD', 3], ['CLF', 4]]) {
      await assertSucceeds(root.update({currency}));
      for (const scale of [0, 2, 3, 4]) {
        const write = root.collection('expenses').doc(`${currency}-${scale}`).set(expense(scale));
        if (scale <= decimals) await assertSucceeds(write); else await assertFails(write);
      }
      for (const bad of [1, -1, 5, '2', null, 2.5]) {
        await assertFails(root.collection('expenses').doc('bad').set(expense(bad)));
      }
    }
    await assertSucceeds(root.update({currency: 'JPY'}));
    await assertFails(root.collection('expenses').doc('queued').set(expense(2)));
    await assertSucceeds(root.collection('expenses').doc('normalized').set(expense(0)));
  });

});
