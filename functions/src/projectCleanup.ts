/**
 * Firestore never deletes a document's subcollections along with it, so deleting
 * /projects/{projectId} would leave its readings and equipment behind. The
 * cleanUpDeletedProject trigger in index.ts calls this after a project is deleted.
 */
import type { Firestore } from "firebase-admin/firestore";

export const PROJECT_CHILD_COLLECTIONS = ["readings", "equipment"] as const;

export async function deleteProjectChildren(db: Firestore, projectId: string): Promise<void> {
  const project = db.collection("projects").doc(projectId);
  for (const name of PROJECT_CHILD_COLLECTIONS) {
    // recursiveDelete pages through the collection and anything nested under it.
    await db.recursiveDelete(project.collection(name));
  }
}
