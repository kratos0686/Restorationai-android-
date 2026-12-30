// Runs against the Firestore emulator that `npm test` starts (offline demo project).
import { after, beforeEach, test } from "node:test";
import assert from "node:assert/strict";
import { deleteApp, initializeApp } from "firebase-admin/app";
import { getFirestore } from "firebase-admin/firestore";
import { deleteProjectChildren } from "../src/projectCleanup.js";

assert.ok(process.env.FIRESTORE_EMULATOR_HOST, "run with `npm test` so the Firestore emulator is up");

const app = initializeApp({ projectId: "demo-restorationai" }, "cleanup-test");
const db = getFirestore(app);

async function count(path: string): Promise<number> {
  return (await db.collection(path).count().get()).data().count;
}

beforeEach(async () => {
  await db.recursiveDelete(db.collection("projects"));
  for (const id of ["p1", "p2"]) {
    await db.doc(`projects/${id}`).set({ id, ownerId: "alice" });
    for (let i = 0; i < 3; i++) {
      await db.doc(`projects/${id}/readings/r${i}`).set({ id: `r${i}`, projectId: id });
      await db.doc(`projects/${id}/equipment/e${i}`).set({ id: `e${i}`, projectId: id });
    }
  }
});

after(async () => {
  await deleteApp(app);
});

test("deleting a project's children removes its readings and equipment", async () => {
  await db.doc("projects/p1").delete();
  // Firestore leaves the subcollections behind on its own:
  assert.equal(await count("projects/p1/readings"), 3);

  await deleteProjectChildren(db, "p1");

  assert.equal(await count("projects/p1/readings"), 0);
  assert.equal(await count("projects/p1/equipment"), 0);
});

test("other projects keep their readings and equipment", async () => {
  await deleteProjectChildren(db, "p1");
  assert.equal(await count("projects/p2/readings"), 3);
  assert.equal(await count("projects/p2/equipment"), 3);
  assert.ok((await db.doc("projects/p2").get()).exists);
});

test("a project with no readings or equipment is fine", async () => {
  await deleteProjectChildren(db, "never_existed");
});
