import { describe, it, beforeEach } from 'node:test';
import { assertFails, assertSucceeds } from '@firebase/rules-unit-testing';
import { firebase, serverTime, testEnv } from './setup.js';

// What the owner and admins let members do (ADR 0022). Alice owns s1, Bob is an admin and Charlie a plain member.
describe('Space permissions', () => {
  const remove = () => firebase.firestore.FieldValue.delete();
  const db = (uid) => testEnv.authenticatedContext(uid).firestore();
  const space = (database) => database.collection('spaces').doc('s1');
  const item = (database, id) => space(database).collection('items').doc(id);
  const assignedTo = (...ids) => ({ mode: 'member', assigneeIds: ids });
  const newItem = (assignment) => ({
    spaceId: 's1', title: 'Feed the cat', status: 'open', createdBy: 'charlie', createdAt: serverTime(),
    ...(assignment ? { modules: { assignment } } : {}),
  });
  const done = { status: 'done', completedBy: 'charlie', completedAt: serverTime(), effortRecorded: true };
  const expense = (overrides = {}) => ({
    spaceId: 's1', title: 'Groceries', paidBy: 'charlie', split: { alice: 500, charlie: 500 }, date: '2026-12-01',
    kind: 'expense', createdBy: 'charlie', createdAt: serverTime(), ...overrides,
  });
  const allow = (permissions) => testEnv.withSecurityRulesDisabled((context) =>
    space(context.firestore()).update({ permissions }));

  beforeEach(async () => {
    await testEnv.withSecurityRulesDisabled(async (context) => {
      const database = context.firestore();
      await space(database).set({
        name: 'Home', accent: 0, memberIds: ['alice', 'bob', 'charlie'], createdBy: 'alice', ownerId: 'alice',
        permissions: { plan: false, expenses: false, invite: false },
      });
      const members = space(database).collection('members');
      await members.doc('alice').set({ role: 'owner', displayName: 'Alice' });
      await members.doc('bob').set({ role: 'admin', displayName: 'Bob' });
      await members.doc('charlie').set({ role: 'member', displayName: 'Charlie' });
      const base = { spaceId: 's1', status: 'open', createdBy: 'alice', createdAt: new Date() };
      await item(database, 'bobs').set({ ...base, title: 'Mow the lawn', modules: { assignment: assignedTo('bob') } });
      await item(database, 'chore').set({
        ...base, title: 'Shopping', modules: {
          assignment: assignedTo('charlie'),
          schedule: { date: '2026-12-01' },
          checklist: { entries: { milk: { text: 'Milk', checked: false, order: 0 } } },
        },
      });
      await item(database, 'anyones').set({ ...base, title: 'Water the plants' });
      await item(database, 'own').set({ ...base, title: 'Practise piano', createdBy: 'charlie' });
      await item(database, 'rota').set({
        ...base, title: 'Bins', modules: {
          assignment: { mode: 'rotation', assigneeIds: ['charlie'], rotation: ['charlie', 'bob'] },
          schedule: { date: '2026-12-01' },
          recurrence: { unit: 'week', every: 1 },
        },
      });
      await space(database).collection('expenses').doc('dinner').set({
        ...expense({ createdBy: 'alice', paidBy: 'alice' }), createdAt: new Date(),
      });
      await space(database).collection('expenses').doc('payback').set({
        ...expense({ kind: 'settlement', split: { alice: 500 } }), createdAt: new Date(),
      });
    });
  });

  describe('plan', () => {
    it('lets a member edit anyone\'s item in a space that keeps the default', async () => {
      await testEnv.withSecurityRulesDisabled((context) => space(context.firestore()).update({ permissions: remove() }));
      await assertSucceeds(item(db('charlie'), 'bobs').update({ title: 'Mow the front lawn' }));
    });

    it('lets the owner and admins plan whatever the switch says', async () => {
      await assertSucceeds(item(db('bob'), 'chore').update({ title: 'Big shop' }));
      await assertSucceeds(item(db('alice'), 'bobs').update({ 'modules.assignment': assignedTo('charlie') }));
    });

    it('refuses a member editing an item they did not create', async () => {
      await assertFails(item(db('charlie'), 'bobs').update({ title: 'Mow the front lawn' }));
      await assertFails(item(db('charlie'), 'chore').update({ 'modules.schedule': { date: '2026-12-05' } }));
      await allow({ plan: true });
      await assertSucceeds(item(db('charlie'), 'bobs').update({ title: 'Mow the front lawn' }));
    });

    it('lets a member create items for no one or themselves alone', async () => {
      const items = space(db('charlie')).collection('items');
      await assertSucceeds(items.doc('n1').set(newItem()));
      await assertSucceeds(items.doc('n2').set(newItem(assignedTo('charlie'))));
      await assertFails(items.doc('n3').set(newItem(assignedTo('bob'))));
      await assertFails(items.doc('n4').set(newItem(assignedTo('charlie', 'bob'))));
      await assertFails(items.doc('n5').set(newItem({ mode: 'anyone' })));
    });

    it('lets a member edit their own item, but not give it to someone else', async () => {
      await assertSucceeds(item(db('charlie'), 'own').update({ title: 'Practise the piano', 'modules.schedule': { date: '2026-12-03' } }));
      await assertSucceeds(item(db('charlie'), 'own').update({ 'modules.assignment': assignedTo('charlie') }));
      await assertFails(item(db('charlie'), 'own').update({ 'modules.assignment': assignedTo('bob') }));
    });

    it('lets a member complete and reopen what is theirs or no one\'s, but not someone else\'s', async () => {
      await assertSucceeds(item(db('charlie'), 'chore').update(done));
      await assertSucceeds(item(db('charlie'), 'chore').update({
        status: 'open', completedBy: remove(), completedAt: remove(),
      }));
      await assertSucceeds(item(db('charlie'), 'anyones').update(done));
      await assertFails(item(db('charlie'), 'bobs').update(done));
    });

    it('lets a member roll their turn forward to the next member of the rotation', async () => {
      const rolled = {
        'modules.schedule': { date: '2026-12-08' }, 'modules.assignment.assigneeIds': ['bob'], effortRecorded: remove(),
      };
      await assertFails(item(db('charlie'), 'rota').update({ ...rolled, 'modules.assignment.assigneeIds': ['david'] }));
      await assertFails(item(db('charlie'), 'rota').update({ ...rolled, 'modules.schedule': { date: '2026-11-24' } }));
      await assertFails(item(db('charlie'), 'rota').update({ ...rolled, 'modules.assignment.fair': true }));
      await assertSucceeds(item(db('alice'), 'rota').update({ 'modules.assignment.fair': true }));
      await assertSucceeds(item(db('charlie'), 'rota').update(rolled));
    });

    it('lets a member tick and add to the checklist of their item, not take from it', async () => {
      await assertSucceeds(item(db('charlie'), 'chore').update({ 'modules.checklist.entries.milk.checked': true }));
      await assertSucceeds(item(db('charlie'), 'chore').update({
        'modules.checklist.entries.eggs': { text: 'Eggs', checked: false, order: 1 },
      }));
      await assertFails(item(db('charlie'), 'chore').update({ 'modules.checklist.entries.milk': remove() }));
      await assertFails(item(db('charlie'), 'chore').update({ title: 'Small shop' }));
    });
  });

  describe('expenses', () => {
    const expenses = (uid) => space(db(uid)).collection('expenses');

    it('refuses a member adding or editing an expense, but not an admin', async () => {
      await assertFails(expenses('charlie').doc('e1').set(expense()));
      await assertFails(expenses('charlie').doc('dinner').update({ title: 'Lunch' }));
      await assertSucceeds(expenses('bob').doc('e2').set(expense({ paidBy: 'bob', createdBy: 'bob' })));
      await allow({ expenses: true });
      await assertSucceeds(expenses('charlie').doc('e1').set(expense()));
      await assertSucceeds(expenses('charlie').doc('dinner').update({ title: 'Lunch' }));
    });

    it('still lets a member record and correct a settlement they paid', async () => {
      await assertSucceeds(expenses('charlie').doc('s1').set(expense({ kind: 'settlement', split: { alice: 500 } })));
      await assertSucceeds(expenses('charlie').doc('payback').update({ title: 'Paid back' }));
    });

    it('refuses a member planning a cost on an item, even their own', async () => {
      const cost = { paidBy: 'charlie', split: { alice: 500, charlie: 500 } };
      await assertFails(space(db('charlie')).collection('items').doc('n1').set({ ...newItem(), modules: { cost } }));
      await assertFails(item(db('charlie'), 'own').update({ 'modules.cost': cost }));
      await allow({ plan: false, expenses: true });
      await assertSucceeds(item(db('charlie'), 'own').update({ 'modules.cost': cost }));
    });

    it('still charges an item\'s cost when a member completes it, and nothing else linked to it', async () => {
      const database = db('charlie');
      const batch = database.batch();
      batch.update(item(database, 'chore'), { ...done, costExpenseId: 'charge' });
      batch.set(space(database).collection('expenses').doc('charge'), expense({ itemId: 'chore' }));
      await assertSucceeds(batch.commit());
      await assertFails(expenses('charlie').doc('other').set(expense({ itemId: 'chore' })));
    });
  });

  describe('invite', () => {
    const invitation = (createdBy) => ({
      spaceId: 's1', createdBy, createdAt: serverTime(), expiresAt: new Date(Date.now() + 86_400_000), revoked: false,
    });
    const invitations = (uid) => db(uid).collection('invitations');

    it('lets members invite only when the space allows it', async () => {
      await assertSucceeds(invitations('bob').doc('ABCD2345').set(invitation('bob')));
      await assertFails(invitations('charlie').doc('EFGH2345').set(invitation('charlie')));
      await assertFails(invitations('charlie').where('spaceId', '==', 's1').get());
      await allow({ invite: true });
      await assertSucceeds(invitations('charlie').doc('EFGH2345').set(invitation('charlie')));
      await assertSucceeds(invitations('charlie').where('spaceId', '==', 's1').get());
      await assertSucceeds(invitations('charlie').doc('ABCD2345').update({ revoked: true }));
    });
  });

  describe('the switches', () => {
    it('are set by the owner and admins, with the three keys and true or false', async () => {
      await assertSucceeds(space(db('alice')).update({ permissions: { plan: true, expenses: false, invite: true } }));
      await assertSucceeds(space(db('bob')).update({ permissions: { plan: false } }));
      await assertFails(space(db('charlie')).update({ permissions: { plan: true } }));
      await assertFails(space(db('alice')).update({ permissions: { plan: true, delete: true } }));
      await assertFails(space(db('alice')).update({ permissions: { plan: 'yes' } }));
    });
  });
});
