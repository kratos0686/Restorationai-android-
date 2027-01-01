// Runs ../firestore.rules in the Firestore emulator. Every case below is a real request against
// the real rules, so a rule change that opens access fails here.
//
//   cd firestore && npm ci && npm test
//
// `npm test` starts the emulator for the offline "demo-restorationai" project; nothing reaches a
// real Firebase project.
import { after, before, beforeEach, describe, test } from 'node:test';
import fs from 'node:fs';
import {
  assertFails,
  assertSucceeds,
  initializeTestEnvironment,
  type RulesTestContext,
  type RulesTestEnvironment,
} from '@firebase/rules-unit-testing';
import {
  collection,
  deleteDoc,
  doc,
  getDoc,
  getDocs,
  query,
  serverTimestamp,
  setDoc,
  Timestamp,
  updateDoc,
  where,
} from 'firebase/firestore';

const PROJECT_ID = 'demo-restorationai';
const ADMIN_EMAIL = 'merrillalex500@gmail.com';
const SEEDED = Timestamp.fromDate(new Date('2026-11-09T20:00:00Z'));

let env: RulesTestEnvironment;

const verified = (uid: string, email = `${uid}@example.com`): RulesTestContext =>
  env.authenticatedContext(uid, { email, email_verified: true });
const unverified = (uid: string, email = `${uid}@example.com`): RulesTestContext =>
  env.authenticatedContext(uid, { email, email_verified: false });

const alice = () => verified('alice');
const bob = () => verified('bob');
const emailAdmin = () => verified('boss', ADMIN_EMAIL);
const docAdmin = () => verified('docadmin');

function project(ownerId: string, id: string, overrides: Record<string, unknown> = {}) {
  return {
    id,
    ownerId,
    companyId: 'comp_1',
    clientName: 'Apex Tower',
    lossAddress: '100 Congress Ave, Austin, TX',
    latitude: 30.2672,
    longitude: -97.7431,
    granularity: 'ROOFTOP',
    waterCategory: 'CAT_2',
    lossClass: 'CLASS_2',
    stage: 'Intake',
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
    ...overrides,
  };
}

function reading(ownerId: string, projectId: string, id: string, overrides: Record<string, unknown> = {}) {
  return {
    id,
    projectId,
    ownerId,
    roomName: 'Kitchen',
    tempF: 72,
    rhPercent: 50,
    gpp: 58.3,
    mcPercent: 18,
    createdAt: serverTimestamp(),
    ...overrides,
  };
}

function equipment(ownerId: string, projectId: string, id: string, overrides: Record<string, unknown> = {}) {
  return {
    id,
    projectId,
    ownerId,
    type: 'LGR_DEHU',
    serialNumber: 'SN-1001',
    roomName: 'Kitchen',
    ampDraw: 7.5,
    dailyRate: 85,
    runtimeHours: 0,
    status: 'Running',
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
    ...overrides,
  };
}

function fieldUnit(ownerId: string, id: string, overrides: Record<string, unknown> = {}) {
  return {
    id,
    ownerId,
    companyId: 'comp_1',
    callsign: 'Unit 7',
    leadTech: 'Pat',
    vehicle: 'Van 3',
    status: 'Available',
    activeProjectId: '',
    directive: '',
    slaPriority: 'None',
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
    ...overrides,
  };
}

// Writes stored documents directly, past the rules, with fixed timestamps.
async function seed(path: string, data: Record<string, unknown>) {
  await env.withSecurityRulesDisabled(async (ctx) => {
    const fixed = Object.fromEntries(
      Object.entries(data).map(([k, v]) => [k, k === 'createdAt' || k === 'updatedAt' ? SEEDED : v])
    );
    await setDoc(doc(ctx.firestore(), path), fixed);
  });
}

before(async () => {
  env = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: { rules: fs.readFileSync(new URL('../firestore.rules', import.meta.url), 'utf8') },
  });
});

after(async () => {
  await env?.cleanup();
});

beforeEach(async () => {
  await env.clearFirestore();
  await seed('admins/docadmin', { since: 'seed' });
  await seed('projects/alice_p1', project('alice', 'alice_p1'));
  await seed('projects/alice_p1/readings/r1', reading('alice', 'alice_p1', 'r1'));
  await seed('projects/alice_p1/equipment/e1', equipment('alice', 'alice_p1', 'e1'));
  await seed('users/alice', {
    uid: 'alice', displayName: 'Alice', companyId: 'comp_1', role: 'Technician',
    createdAt: SEEDED, updatedAt: SEEDED,
  });
  await seed('field_units/alice_u1', fieldUnit('alice', 'alice_u1'));
});

describe('default deny', () => {
  test('unknown collections are closed, even to an admin', async () => {
    await assertFails(getDoc(doc(emailAdmin().firestore(), 'secrets/x')));
    await assertFails(setDoc(doc(emailAdmin().firestore(), 'secrets/x'), { a: 1 }));
    await assertFails(getDoc(doc(env.unauthenticatedContext().firestore(), 'projects/alice_p1')));
  });
});

describe('projects', () => {
  test('owner can create a valid project (baseline)', async () => {
    await assertSucceeds(setDoc(doc(alice().firestore(), 'projects/alice_p2'), project('alice', 'alice_p2')));
  });

  test('1. unauthenticated create is denied', async () => {
    const db = env.unauthenticatedContext().firestore();
    await assertFails(setDoc(doc(db, 'projects/anon_p'), project('anon', 'anon_p')));
  });

  test('2. unverified email cannot write or act as admin', async () => {
    await assertFails(setDoc(doc(unverified('carol').firestore(), 'projects/carol_p'), project('carol', 'carol_p')));
    const spoof = unverified('mallory', ADMIN_EMAIL);
    await assertFails(getDoc(doc(spoof.firestore(), 'projects/alice_p1')));
    await assertFails(getDocs(collection(spoof.firestore(), 'projects')));
  });

  test('3. bad document IDs and ID mismatches are denied', async () => {
    const db = alice().firestore();
    await assertFails(setDoc(doc(db, 'projects/bad id!'), project('alice', 'bad id!')));
    await assertFails(setDoc(doc(db, 'projects/alice_p3'), project('alice', 'other_id')));
  });

  test('4. creating a project owned by someone else is denied', async () => {
    await assertFails(setDoc(doc(alice().firestore(), 'projects/spoof'), project('bob', 'spoof')));
  });

  test('5. undeclared fields are denied', async () => {
    await assertFails(
      setDoc(doc(alice().firestore(), 'projects/alice_p4'), project('alice', 'alice_p4', { isVerifiedAdmin: true }))
    );
  });

  test('9. client-chosen timestamps and unknown enum values are denied', async () => {
    const db = alice().firestore();
    const forged = Timestamp.fromDate(new Date('2099-01-01T00:00:00Z'));
    await assertFails(setDoc(doc(db, 'projects/alice_p5'), project('alice', 'alice_p5', { createdAt: forged })));
    await assertFails(setDoc(doc(db, 'projects/alice_p6'), project('alice', 'alice_p6', { stage: 'Mitigation' })));
  });

  test("another user cannot read, list, update or delete the owner's project", async () => {
    const db = bob().firestore();
    await assertFails(getDoc(doc(db, 'projects/alice_p1')));
    await assertFails(getDocs(query(collection(db, 'projects'), where('ownerId', '==', 'alice'))));
    await assertFails(updateDoc(doc(db, 'projects/alice_p1'), { stage: 'Monitor', updatedAt: serverTimestamp() }));
    await assertFails(deleteDoc(doc(db, 'projects/alice_p1')));
  });

  test('12. listing without an owner filter is denied', async () => {
    await assertFails(getDocs(collection(bob().firestore(), 'projects')));
    await assertFails(getDocs(collection(alice().firestore(), 'projects')));
  });

  test('owner can read and list their own projects', async () => {
    const db = alice().firestore();
    await assertSucceeds(getDoc(doc(db, 'projects/alice_p1')));
    await assertSucceeds(getDocs(query(collection(db, 'projects'), where('ownerId', '==', 'alice'))));
  });

  test('admins (verified admin email, or an admins/{uid} doc) can read any project', async () => {
    await assertSucceeds(getDoc(doc(emailAdmin().firestore(), 'projects/alice_p1')));
    await assertSucceeds(getDoc(doc(docAdmin().firestore(), 'projects/alice_p1')));
    await assertSucceeds(getDocs(collection(docAdmin().firestore(), 'projects')));
  });

  test('owner can move the stage forward', async () => {
    await assertSucceeds(
      updateDoc(doc(alice().firestore(), 'projects/alice_p1'), { stage: 'Inspection', updatedAt: serverTimestamp() })
    );
  });

  test('7/8. value poisoning, owner changes and mixed-action updates are denied', async () => {
    const ref = doc(alice().firestore(), 'projects/alice_p1');
    await assertFails(updateDoc(ref, { clientName: 'A'.repeat(500), updatedAt: serverTimestamp() }));
    await assertFails(updateDoc(ref, { ownerId: 'bob', updatedAt: serverTimestamp() }));
    await assertFails(updateDoc(ref, { createdAt: serverTimestamp(), updatedAt: serverTimestamp() }));
    await assertFails(updateDoc(ref, { stage: 'Scope', clientName: 'X', updatedAt: serverTimestamp() }));
    await assertFails(updateDoc(ref, { stage: 'Scope' })); // updatedAt not refreshed
  });

  test('10. a Closeout project is locked for its owner', async () => {
    await seed('projects/alice_closed', project('alice', 'alice_closed', { stage: 'Closeout' }));
    await assertFails(
      updateDoc(doc(alice().firestore(), 'projects/alice_closed'), { stage: 'Monitor', updatedAt: serverTimestamp() })
    );
  });

  test('owner can delete their project', async () => {
    await assertSucceeds(deleteDoc(doc(alice().firestore(), 'projects/alice_p1')));
  });
});

describe('users and admins', () => {
  test('a user can create their own Technician profile', async () => {
    await assertSucceeds(
      setDoc(doc(bob().firestore(), 'users/bob'), {
        uid: 'bob', displayName: 'Bob', companyId: 'comp_1', role: 'Technician',
        createdAt: serverTimestamp(), updatedAt: serverTimestamp(),
      })
    );
  });

  test('6. self-assigned admin roles and profiles for others are denied', async () => {
    const db = bob().firestore();
    const base = { displayName: 'Bob', companyId: 'comp_1', createdAt: serverTimestamp(), updatedAt: serverTimestamp() };
    await assertFails(setDoc(doc(db, 'users/bob'), { ...base, uid: 'bob', role: 'SuperAdmin' }));
    await assertFails(setDoc(doc(db, 'users/carol'), { ...base, uid: 'carol', role: 'Technician' }));
  });

  test('a user can rename themselves but not change role or company', async () => {
    const ref = doc(alice().firestore(), 'users/alice');
    await assertSucceeds(updateDoc(ref, { displayName: 'Alice B', updatedAt: serverTimestamp() }));
    await assertFails(updateDoc(ref, { role: 'CompanyAdmin', updatedAt: serverTimestamp() }));
    await assertFails(updateDoc(ref, { companyId: 'comp_2', updatedAt: serverTimestamp() }));
  });

  test("another user cannot read or list someone's profile", async () => {
    const db = bob().firestore();
    await assertFails(getDoc(doc(db, 'users/alice')));
    await assertFails(getDocs(collection(db, 'users')));
  });

  test('the admins list is read-only and only shows your own entry', async () => {
    const db = alice().firestore();
    await assertSucceeds(getDoc(doc(db, 'admins/alice')));
    await assertFails(getDoc(doc(db, 'admins/docadmin')));
    await assertFails(getDocs(collection(db, 'admins')));
    await assertFails(setDoc(doc(db, 'admins/alice'), { since: 'now' }));
  });
});

describe('readings', () => {
  test('project owner can add a reading', async () => {
    await assertSucceeds(
      setDoc(doc(alice().firestore(), 'projects/alice_p1/readings/r2'), reading('alice', 'alice_p1', 'r2'))
    );
  });

  test("11. readings in someone else's project or a missing project are denied", async () => {
    await assertFails(
      setDoc(doc(bob().firestore(), 'projects/alice_p1/readings/rb'), reading('bob', 'alice_p1', 'rb'))
    );
    await assertFails(
      setDoc(doc(alice().firestore(), 'projects/nope/readings/rn'), reading('alice', 'nope', 'rn'))
    );
  });

  test('readings are immutable', async () => {
    await assertFails(
      updateDoc(doc(alice().firestore(), 'projects/alice_p1/readings/r1'), { gpp: 10 })
    );
  });

  test("another user cannot read, list or delete the owner's readings", async () => {
    const db = bob().firestore();
    await assertFails(getDoc(doc(db, 'projects/alice_p1/readings/r1')));
    await assertFails(getDocs(query(collection(db, 'projects/alice_p1/readings'), where('ownerId', '==', 'alice'))));
    await assertFails(getDocs(collection(db, 'projects/alice_p1/readings')));
    await assertFails(deleteDoc(doc(db, 'projects/alice_p1/readings/r1')));
  });
});

describe('equipment', () => {
  test('owner can deploy equipment and update its status', async () => {
    const db = alice().firestore();
    await assertSucceeds(setDoc(doc(db, 'projects/alice_p1/equipment/e2'), equipment('alice', 'alice_p1', 'e2')));
    await assertSucceeds(
      updateDoc(doc(db, 'projects/alice_p1/equipment/e1'), { status: 'Standby', updatedAt: serverTimestamp() })
    );
  });

  test('owner cannot change billing fields; others cannot touch it', async () => {
    await assertFails(
      updateDoc(doc(alice().firestore(), 'projects/alice_p1/equipment/e1'), { dailyRate: 1, updatedAt: serverTimestamp() })
    );
    const db = bob().firestore();
    await assertFails(getDoc(doc(db, 'projects/alice_p1/equipment/e1')));
    await assertFails(
      updateDoc(doc(db, 'projects/alice_p1/equipment/e1'), { runtimeHours: 99, updatedAt: serverTimestamp() })
    );
    await assertFails(
      setDoc(doc(db, 'projects/alice_p1/equipment/eb'), equipment('bob', 'alice_p1', 'eb'))
    );
  });
});

describe('field units', () => {
  test('owner can create and dispatch a unit', async () => {
    const db = alice().firestore();
    await assertSucceeds(setDoc(doc(db, 'field_units/alice_u2'), fieldUnit('alice', 'alice_u2')));
    await assertSucceeds(
      updateDoc(doc(db, 'field_units/alice_u1'), {
        status: 'Dispatched', activeProjectId: 'alice_p1', slaPriority: 'Urgent 2h', updatedAt: serverTimestamp(),
      })
    );
  });

  test("another user cannot read or change the owner's unit", async () => {
    const db = bob().firestore();
    await assertFails(getDoc(doc(db, 'field_units/alice_u1')));
    await assertFails(updateDoc(doc(db, 'field_units/alice_u1'), { status: 'StandDown', updatedAt: serverTimestamp() }));
    await assertFails(setDoc(doc(db, 'field_units/spoof'), fieldUnit('alice', 'spoof')));
  });
});

describe('admin edits', () => {
  // The record-shape checks used to require ownerId (or uid) == the signed-in user, which also
  // blocked every admin override below. Admins keep the record's owner; they don't take it over.
  test("an admin can update another user's project, including reopening a Closeout project", async () => {
    await seed('projects/alice_closed', project('alice', 'alice_closed', { stage: 'Closeout' }));
    for (const admin of [emailAdmin, docAdmin]) {
      await assertSucceeds(
        updateDoc(doc(admin().firestore(), 'projects/alice_p1'), { clientName: 'Renamed', updatedAt: serverTimestamp() })
      );
    }
    await assertSucceeds(
      updateDoc(doc(emailAdmin().firestore(), 'projects/alice_closed'), { stage: 'Monitor', updatedAt: serverTimestamp() })
    );
  });

  test('an admin still cannot change who owns a project or when it was created', async () => {
    const ref = doc(emailAdmin().firestore(), 'projects/alice_p1');
    await assertFails(updateDoc(ref, { ownerId: 'boss', updatedAt: serverTimestamp() }));
    await assertFails(updateDoc(ref, { createdAt: serverTimestamp(), updatedAt: serverTimestamp() }));
  });

  test("an admin can change another user's role", async () => {
    await assertSucceeds(
      updateDoc(doc(docAdmin().firestore(), 'users/alice'), { role: 'CompanyAdmin', updatedAt: serverTimestamp() })
    );
  });

  test("an admin can edit another user's equipment billing and field unit", async () => {
    await assertSucceeds(
      updateDoc(doc(emailAdmin().firestore(), 'projects/alice_p1/equipment/e1'), { dailyRate: 70, updatedAt: serverTimestamp() })
    );
    await assertSucceeds(
      updateDoc(doc(emailAdmin().firestore(), 'field_units/alice_u1'), { vehicle: 'Van 9', status: 'StandDown', updatedAt: serverTimestamp() })
    );
  });

  test('an admin can log a reading on a project they do not own', async () => {
    await assertSucceeds(
      setDoc(doc(docAdmin().firestore(), 'projects/alice_p1/readings/r_admin'), reading('alice', 'alice_p1', 'r_admin'))
    );
  });

  test('non-admins still cannot write records in other people\'s names', async () => {
    await assertFails(updateDoc(doc(bob().firestore(), 'projects/alice_p1'), { clientName: 'X', updatedAt: serverTimestamp() }));
    await assertFails(setDoc(doc(bob().firestore(), 'projects/bob_spoof'), project('alice', 'bob_spoof')));
    await assertFails(updateDoc(doc(bob().firestore(), 'users/alice'), { role: 'CompanyAdmin', updatedAt: serverTimestamp() }));
    await assertFails(
      setDoc(doc(unverified('boss', ADMIN_EMAIL).firestore(), 'projects/x1'), project('alice', 'x1'))
    );
  });
});

describe('admin creates stay tied to the right owner', () => {
  test("an admin cannot create a profile whose uid doesn't match its path", async () => {
    await assertFails(
      setDoc(doc(emailAdmin().firestore(), 'users/boss'), {
        uid: 'alice', displayName: 'Boss', companyId: 'comp_1', role: 'Technician',
        createdAt: serverTimestamp(), updatedAt: serverTimestamp(),
      })
    );
  });

  test('an admin cannot create a project or field unit owned by someone else', async () => {
    await assertFails(setDoc(doc(emailAdmin().firestore(), 'projects/for_alice'), project('alice', 'for_alice')));
    await assertFails(setDoc(doc(docAdmin().firestore(), 'field_units/for_alice'), fieldUnit('alice', 'for_alice')));
    await assertSucceeds(setDoc(doc(emailAdmin().firestore(), 'projects/boss_p1'), project('boss', 'boss_p1')));
  });

  test("admin readings and equipment must carry the project owner's id, not an unrelated user's", async () => {
    const db = docAdmin().firestore();
    await assertFails(setDoc(doc(db, 'projects/alice_p1/readings/r_bob'), reading('bob', 'alice_p1', 'r_bob')));
    await assertFails(setDoc(doc(db, 'projects/alice_p1/readings/r_self'), reading('docadmin', 'alice_p1', 'r_self')));
    await assertFails(setDoc(doc(db, 'projects/alice_p1/equipment/e_bob'), equipment('bob', 'alice_p1', 'e_bob')));
    await assertSucceeds(setDoc(doc(db, 'projects/alice_p1/equipment/e_admin'), equipment('alice', 'alice_p1', 'e_admin')));
  });
});
