import { assertFails, assertSucceeds } from '@firebase/rules-unit-testing';
import { beforeEach, describe, it } from 'node:test';
import { testEnv } from './setup.js';
import firebase from 'firebase/compat/app';
import 'firebase/compat/firestore';

describe('advanced reminders', () => {
  beforeEach(async () => {
    await testEnv.withSecurityRulesDisabled(async context => {
      const db = context.firestore();
      await db.doc('spaces/s1').set({ memberIds: ['ana', 'ben'], name: 'Home', accent: 0, createdBy: 'ana' });
      await db.doc('spaces/s1/members/ana').set({ role: 'owner' });
      await db.doc('spaces/s1/members/ben').set({ role: 'member' });
      await db.doc('spaces/s1/items/i1').set({ spaceId: 's1', title: 'Bins', status: 'open', createdBy: 'ana', modules: { schedule: { date: '2099-01-01' } } });
    });
  });

  it('accepts old reminders, both repeats, repeat-only and removal', async () => {
    const item = testEnv.authenticatedContext('ana').firestore().doc('spaces/s1/items/i1');
    for (const reminder of [{ offsetsMinutes: [0, 60, 1440] }, { offsetsMinutes: [60], repeat: 'hourly' }, { offsetsMinutes: [], repeat: 'daily' }]) {
      await assertSucceeds(item.update({ 'modules.reminder': reminder }));
    }
    await assertSucceeds(item.update({ 'modules.reminder': firebase.firestore.FieldValue.delete() }));
  });

  it('rejects unknown repeats, nulls, extra fields and missing offsets or schedule', async () => {
    const item = testEnv.authenticatedContext('ana').firestore().doc('spaces/s1/items/i1');
    for (const reminder of [null, { repeat: 'daily' }, { offsetsMinutes: '60' }, { offsetsMinutes: [], repeat: null }, { offsetsMinutes: [], repeat: 'weekly' }, { offsetsMinutes: [], repeat: 60 }, { offsetsMinutes: [], extra: true }]) {
      await assertFails(item.update({ 'modules.reminder': reminder }));
    }
    await assertFails(item.update({ modules: { reminder: { offsetsMinutes: [], repeat: 'daily' } } }));
  });

  it('does not allow a reminder to survive removal of its schedule or bypass planning permissions', async () => {
    const db = testEnv.authenticatedContext('ana').firestore();
    const item = db.doc('spaces/s1/items/i1');
    await assertSucceeds(item.update({ 'modules.reminder': { offsetsMinutes: [], repeat: 'daily' } }));
    await assertFails(item.update({ 'modules.schedule': firebase.firestore.FieldValue.delete() }));
    await testEnv.withSecurityRulesDisabled(async context => {
      await context.firestore().doc('spaces/s1').update({ permissions: { plan: false } });
    });
    await assertFails(testEnv.authenticatedContext('ben').firestore().doc('spaces/s1/items/i1').update({ 'modules.reminder': { offsetsMinutes: [], repeat: 'hourly' } }));
  });
});
