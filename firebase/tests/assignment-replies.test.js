import { describe, it, beforeEach } from 'node:test';
import { assertFails, assertSucceeds } from '@firebase/rules-unit-testing';
import { firebase, serverTime, testEnv } from './setup.js';

// The reply to an assignment made by someone else (ADR 0025). Alice owns s1, Bob is an admin, Charlie and Dana are
// plain members, and `plan` is off, so a member answers without being allowed to plan.
describe('Assignment replies', () => {
  const union = (...ids) => firebase.firestore.FieldValue.arrayUnion(...ids);
  const take = (...ids) => firebase.firestore.FieldValue.arrayRemove(...ids);
  const db = (uid) => testEnv.authenticatedContext(uid).firestore();
  const space = (database) => database.collection('spaces').doc('s1');
  const item = (database, id) => space(database).collection('items').doc(id);
  const given = (extra = {}) => ({
    mode: 'member', assigneeIds: ['charlie', 'dana'], assignedBy: 'alice', ...extra,
  });
  const newItem = (assignment) => ({
    spaceId: 's1', title: 'Feed the cat', status: 'open', createdBy: 'charlie', createdAt: serverTime(),
    modules: { assignment },
  });
  const planning = (plan) => testEnv.withSecurityRulesDisabled((context) =>
    space(context.firestore()).update({ 'permissions.plan': plan }));

  beforeEach(async () => {
    await testEnv.withSecurityRulesDisabled(async (context) => {
      const database = context.firestore();
      await space(database).set({
        name: 'Home', accent: 0, memberIds: ['alice', 'bob', 'charlie', 'dana'], createdBy: 'alice', ownerId: 'alice',
        permissions: { plan: false, expenses: true, invite: false },
      });
      const members = space(database).collection('members');
      await members.doc('alice').set({ role: 'owner', displayName: 'Alice' });
      await members.doc('bob').set({ role: 'admin', displayName: 'Bob' });
      await members.doc('charlie').set({ role: 'member', displayName: 'Charlie' });
      await members.doc('dana').set({ role: 'member', displayName: 'Dana' });
      const base = { spaceId: 's1', status: 'open', createdBy: 'alice', createdAt: new Date() };
      await item(database, 'chore').set({ ...base, title: 'Bins', modules: { assignment: given() } });
      await item(database, 'solo').set({
        ...base, title: 'Dishes', modules: { assignment: given({ assigneeIds: ['charlie'] }) },
      });
    });
  });

  describe('accepting', () => {
    it('lets an assignee accept, even without permission to plan', async () => {
      await assertSucceeds(item(db('charlie'), 'chore').update({ 'modules.assignment.acceptedBy': union('charlie') }));
    });

    it('lets an assignee accept where members plan too', async () => {
      await planning(true);
      await assertSucceeds(item(db('charlie'), 'chore').update({ 'modules.assignment.acceptedBy': union('charlie') }));
    });

    it('refuses accepting for someone else', async () => {
      await assertFails(item(db('charlie'), 'chore').update({ 'modules.assignment.acceptedBy': union('dana') }));
      await planning(true);
      await assertFails(item(db('charlie'), 'chore').update({ 'modules.assignment.acceptedBy': union('dana') }));
      await assertFails(item(db('bob'), 'chore').update({ 'modules.assignment.acceptedBy': union('dana') }));
    });

    it('refuses someone who does not have the item accepting it', async () => {
      await assertFails(item(db('bob'), 'chore').update({ 'modules.assignment.acceptedBy': union('bob') }));
      await planning(true);
      await assertFails(item(db('bob'), 'chore').update({ 'modules.assignment.acceptedBy': union('bob') }));
    });

    it('refuses an acceptance that changes anything else without permission to plan', async () => {
      await assertFails(item(db('charlie'), 'chore').update({
        'modules.assignment.acceptedBy': union('charlie'), title: 'Other',
      }));
      await assertFails(item(db('charlie'), 'chore').update({
        'modules.assignment.acceptedBy': union('charlie'), 'modules.assignment.assigneeIds': ['charlie'],
      }));
    });
  });

  describe('declining', () => {
    it('lets an assignee decline and leave the others with the item', async () => {
      await assertSucceeds(item(db('charlie'), 'chore').update({
        'modules.assignment': { mode: 'member', assigneeIds: ['dana'], assignedBy: 'alice', declinedBy: ['charlie'] },
      }));
    });

    it('lets the last assignee decline, which leaves the item anyone\'s and keeps who refused', async () => {
      await assertSucceeds(item(db('charlie'), 'solo').update({
        'modules.assignment': { mode: 'anyone', assignedBy: 'alice', declinedBy: ['charlie'] },
      }));
    });

    it('refuses declining for someone else, or without taking oneself off', async () => {
      await assertFails(item(db('charlie'), 'chore').update({
        'modules.assignment': { mode: 'member', assigneeIds: ['charlie'], assignedBy: 'alice', declinedBy: ['dana'] },
      }));
      await assertFails(item(db('charlie'), 'chore').update({
        'modules.assignment': { mode: 'member', assigneeIds: ['charlie', 'dana'], assignedBy: 'alice', declinedBy: ['charlie'] },
      }));
    });

    it('lets an assignee decline with field updates, as the app writes it', async () => {
      await assertSucceeds(item(db('charlie'), 'chore').update({
        'modules.assignment.assigneeIds': take('charlie'),
        'modules.assignment.acceptedBy': take('charlie'),
        'modules.assignment.declinedBy': union('charlie'),
      }));
      await assertSucceeds(item(db('charlie'), 'solo').update({
        'modules.assignment.assigneeIds': take('charlie'),
        'modules.assignment.acceptedBy': take('charlie'),
        'modules.assignment.declinedBy': union('charlie'),
        'modules.assignment.mode': 'anyone',
      }));
    });

    it('refuses a decline that takes someone else off the item or erases their reply', async () => {
      await assertFails(item(db('charlie'), 'chore').update({
        'modules.assignment': { mode: 'anyone', assignedBy: 'alice', declinedBy: ['charlie'] },
      }));
      await assertFails(item(db('charlie'), 'chore').update({
        'modules.assignment.assigneeIds': take('charlie', 'dana'), 'modules.assignment.mode': 'anyone',
        'modules.assignment.declinedBy': union('charlie'),
      }));
      await testEnv.withSecurityRulesDisabled((context) => item(context.firestore(), 'chore').update({
        'modules.assignment.acceptedBy': ['dana'],
      }));
      await assertFails(item(db('charlie'), 'chore').update({
        'modules.assignment.assigneeIds': take('charlie'), 'modules.assignment.acceptedBy': take('charlie', 'dana'),
        'modules.assignment.declinedBy': union('charlie'),
      }));
      await assertFails(item(db('charlie'), 'chore').update({
        'modules.assignment.acceptedBy': take('dana'),
      }));
    });

    it('refuses a decline that gives the item to someone new', async () => {
      await assertFails(item(db('charlie'), 'chore').update({
        'modules.assignment': { mode: 'member', assigneeIds: ['dana', 'bob'], assignedBy: 'alice', declinedBy: ['charlie'] },
      }));
    });

    it('refuses a decline that changes anything else without permission to plan', async () => {
      await assertFails(item(db('charlie'), 'chore').update({
        'modules.assignment': { mode: 'member', assigneeIds: ['dana'], assignedBy: 'alice', declinedBy: ['charlie'] },
        title: 'Other',
      }));
    });

    it('lets a member pass a rotation\'s turn on', async () => {
      await testEnv.withSecurityRulesDisabled((context) => item(context.firestore(), 'rota').set({
        spaceId: 's1', status: 'open', createdBy: 'alice', createdAt: new Date(), title: 'Wash',
        modules: { assignment: { mode: 'rotation', assigneeIds: ['charlie'], rotation: ['charlie', 'dana'], assignedBy: 'alice' } },
      }));
      await assertSucceeds(item(db('charlie'), 'rota').update({ 'modules.assignment.assigneeIds': ['dana'] }));
    });
  });

  describe('who assigned', () => {
    it('lets a planner stamp themselves as who assigned it, not someone else', async () => {
      await assertSucceeds(item(db('bob'), 'chore').update({ 'modules.assignment': given({ assignedBy: 'bob' }) }));
      await assertFails(item(db('bob'), 'chore').update({ 'modules.assignment': given({ assignedBy: 'dana' }) }));
    });

    it('accepts a module rewritten by an older build, with no replies at all', async () => {
      await assertSucceeds(item(db('bob'), 'chore').update({
        'modules.assignment': { mode: 'member', assigneeIds: ['charlie'] },
      }));
    });

    it('lets a planner reassign, which drops the replies it no longer holds', async () => {
      await testEnv.withSecurityRulesDisabled((context) => item(context.firestore(), 'chore').update({
        'modules.assignment.acceptedBy': ['charlie', 'dana'],
      }));
      await assertSucceeds(item(db('bob'), 'chore').update({
        'modules.assignment': given({ assignedBy: 'bob', assigneeIds: ['charlie'], acceptedBy: ['charlie'] }),
      }));
    });

    it('refuses a planner adding an acceptance for an assignee', async () => {
      await assertFails(item(db('bob'), 'chore').update({
        'modules.assignment': given({ assignedBy: 'bob', acceptedBy: ['charlie'] }),
      }));
    });

    it('creates an item assigned by its creator and with no replies, and no other', async () => {
      const items = space(db('charlie')).collection('items');
      await planning(true);
      await assertSucceeds(items.doc('n1').set(newItem(given({ assignedBy: 'charlie' }))));
      await assertSucceeds(items.doc('n2').set(newItem({ mode: 'member', assigneeIds: ['dana'] })));
      await assertFails(items.doc('n3').set(newItem(given({ assignedBy: 'alice' }))));
      await assertFails(items.doc('n4').set(newItem(given({ assignedBy: 'charlie', acceptedBy: ['dana'] }))));
      await assertFails(items.doc('n5').set(newItem(given({ assignedBy: 'charlie', declinedBy: ['dana'] }))));
    });
  });
});
