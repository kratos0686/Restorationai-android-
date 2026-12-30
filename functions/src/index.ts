/**
 * Genkit flows for the Restoration AI Android app.
 *
 * Each flow is deployed as a Firebase callable function (onCallGenkit). The phone calls them
 * with the Firebase Functions SDK; the Gemini key lives in Secret Manager, never in the APK.
 * Only signed-in callers (Firebase Auth, anonymous is fine) are let through.
 */
import { genkit, z } from "genkit";
import { googleAI } from "@genkit-ai/google-genai";
import { onCallGenkit } from "firebase-functions/https";
import { onDocumentDeleted } from "firebase-functions/firestore";
import { defineSecret } from "firebase-functions/params";
import { getApps, initializeApp } from "firebase-admin/app";
import { getFirestore } from "firebase-admin/firestore";
import { deleteProjectChildren } from "./projectCleanup.js";

const geminiApiKey = defineSecret("GEMINI_API_KEY");

const ai = genkit({
  plugins: [googleAI()],
  model: googleAI.model("gemini-3.5-flash"),
});

const SYSTEM =
  "You are an advanced RESTORATION-AI operational engineer assisting clean-up crew in the field. " +
  "Be highly analytical, precise, and professional.";

// ---------------------------------------------------------------- daily narrative

export const DailyNarrativeInput = z.object({
  projectName: z.string().max(300),
  address: z.string().max(500),
  notes: z.string().max(20000),
  readingsSummary: z.string().max(40000),
  promptChoice: z.enum(["narrative", "compliance", "billing", "analytics"]).default("narrative"),
});

function narrativePrompt(i: z.infer<typeof DailyNarrativeInput>): string {
  switch (i.promptChoice) {
    case "narrative":
      return `You are Restoration-AI, an expert water restoration specialist certified in IICRC S500 standards.
Generate a highly professional daily narrative report for:
Project: ${i.projectName}
Location: ${i.address}
Field Notes: ${i.notes}
Psychrometric Atmosphere Logs:
${i.readingsSummary}

Provide a detailed chronological technical summary of dry goals, atmospheric moisture tracking, dehumidifier yield expectations, and equipment monitoring. Format with professional markdown.`;
    case "compliance":
      return `You are Restoration-AI. Create an IICRC S500 Compliance Check & Risk Assessment report for:
Project: ${i.projectName}
Address: ${i.address}
Readings: ${i.readingsSummary}
Checklist items must address: moisture containment boundaries, electrical safety, air filtration devices (HEPA), relative humidity target differentials, and structural framing dry-out objectives (<15% wood moisture equivalent).
Provide a structured professional compliance audit Checklist.`;
    case "billing":
      return `You are Restoration-AI. Assemble an Intelligent Itemized Billing & Drying Checklist based on S500 specifications:
Project: ${i.projectName}
Atmospheric Parameters: ${i.readingsSummary}
Target daily charges and standard operational steps to list in detail:
- Air Movers deployed daily
- LGR Dehumidifiers active hours
- HEPA Air Scrubbers (if containment breached)
- Wet-checks and daily psychrometric logs
Provide a clean, precise itemized estimated billing list in tabular/bullet format.`;
    default:
      return `You are Restoration-AI, an expert data scientist and disaster clean-up controller.
Assemble a comprehensive Operational Performance & Analytics Audit.
Project / Incident Suite: ${i.projectName}
Incident Location: ${i.address}
Field Description Notes: ${i.notes}
Psychrometric Atmosphere Logs and telemetry data:
${i.readingsSummary}

Provide clear sections with professional Markdown:
### RESTORATION-AI SYSTEM PERFORMANCE & STABILIZATION REPORT
1. **Project Duration Analysis**: Estimate drying curve speed, drying trajectory, and target remaining duration.
2. **Equipment Optimization Review**: Assess air distribution and dehumidification extraction yield rates.
3. **Technician & IoT Activity Metrics**: Confirm diagnostic check frequency and check intervals compliance.
4. **Restoration Success Analytics**: Gauge overall S500 compliance goals and give critical site recommendation notes.`;
  }
}

export const dailyNarrativeFlow = ai.defineFlow(
  {
    name: "dailyNarrative",
    inputSchema: DailyNarrativeInput,
    outputSchema: z.string(),
  },
  async (input) => {
    const { text } = await ai.generate({ system: SYSTEM, prompt: narrativePrompt(input) });
    return text;
  }
);

// ---------------------------------------------------------------- field log

export const FieldLogInput = z.object({
  text: z.string().min(1).max(5000),
  roomNames: z.array(z.string().max(200)).max(100).default([]),
});

// Same keys FieldLogParser.fromGeminiJson reads on the phone.
export const FieldLogOutput = z.object({
  roomName: z.string().nullable(),
  tempF: z.number().nullable(),
  rhPercent: z.number().nullable(),
  mcPercent: z.number().nullable(),
  material: z.string().nullable(),
  location: z.string().nullable(),
  tasks: z.array(z.string()),
});

export const parseFieldLogFlow = ai.defineFlow(
  {
    name: "parseFieldLog",
    inputSchema: FieldLogInput,
    outputSchema: FieldLogOutput,
  },
  async ({ text, roomNames }) => {
    const rooms = roomNames.length ? roomNames.join(", ") : "none set up yet";
    const { output } = await ai.generate({
      prompt: `A water damage restoration technician dictated this field log. Pull out what they said, and use null for anything they didn't say. Don't guess.
- roomName: the room, picked from this job's rooms if it is one of them: ${rooms}
- tempF and rhPercent: the air reading (temperature in Fahrenheit, relative humidity in percent)
- mcPercent, material and location: a moisture meter reading, the material it was taken on, and where (for example "North wall")
- tasks: short to-dos the tech mentioned, in their words
Log: "${text}"`,
      output: { schema: FieldLogOutput },
    });
    if (!output) throw new Error("Model returned no structured output");
    return output;
  }
);

// ---------------------------------------------------------------- callable endpoints

const callableOpts = {
  secrets: [geminiApiKey],
  // Signed-in callers only (the app signs in anonymously). Keeps the endpoint from being an open Gemini proxy.
  authPolicy: (auth: unknown) => !!auth,
  maxInstances: 5,
  timeoutSeconds: 120,
};

export const dailyNarrative = onCallGenkit(callableOpts, dailyNarrativeFlow);
export const parseFieldLog = onCallGenkit(callableOpts, parseFieldLogFlow);

// ---------------------------------------------------------------- project cleanup

// When a project is deleted, delete its moisture readings and deployed equipment too.
export const cleanUpDeletedProject = onDocumentDeleted("projects/{projectId}", async (event) => {
  if (getApps().length === 0) initializeApp();
  await deleteProjectChildren(getFirestore(), event.params.projectId);
});
