import { createClient } from "npm:@supabase/supabase-js@2.49.4";
import { importPKCS8, SignJWT } from "npm:jose@5.9.6";
import { fcmBody, isDeadToken, recipients, safeEqual } from "./logic.ts";
import type { JobInfo, PushEvent } from "./logic.ts";

const SCOPE = "https://www.googleapis.com/auth/firebase.messaging";

const db = createClient(
  Deno.env.get("SUPABASE_URL")!,
  Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!,
  { auth: { persistSession: false } },
);

let cached: { token: string; expires: number } | null = null;

async function accessToken(sa: { client_email: string; private_key: string }) {
  const now = Date.now();
  if (cached && cached.expires - 5 * 60_000 > now) return cached.token;
  const key = await importPKCS8(sa.private_key, "RS256");
  const assertion = await new SignJWT({ scope: SCOPE })
    .setProtectedHeader({ alg: "RS256", typ: "JWT" })
    .setIssuer(sa.client_email)
    .setSubject(sa.client_email)
    .setAudience("https://oauth2.googleapis.com/token")
    .setIssuedAt()
    .setExpirationTime("1h")
    .sign(key);
  const res = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion,
    }),
  });
  if (!res.ok) throw new Error(`oauth ${res.status}`);
  const json = await res.json();
  cached = { token: json.access_token, expires: now + json.expires_in * 1000 };
  return cached.token;
}

function reply(status: number, body: unknown) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json" },
  });
}

Deno.serve(async (req) => {
  const secret = Deno.env.get("PUSH_WEBHOOK_SECRET") ?? "";
  const auth = req.headers.get("Authorization") ?? "";
  if (!secret || !safeEqual(auth, `Bearer ${secret}`)) {
    return reply(401, { error: "unauthorized" });
  }

  let input: { job_id?: string; event?: string; actor?: string | null };
  try {
    input = await req.json();
  } catch {
    return reply(400, { error: "bad_body" });
  }
  const event = input.event;
  if (!input.job_id || (event !== "assigned" && event !== "done")) {
    return reply(400, { error: "bad_body" });
  }

  const { data: job, error: jobError } = await db
    .from("jobs")
    .select("id,title,scheduled_start,scheduled_end,company_id,assigned_to,status")
    .eq("id", input.job_id)
    .maybeSingle();
  if (jobError) return reply(500, { error: "db_error", detail: jobError.message });
  if (!job) return reply(404, { error: "job_not_found" });
  const info = job as JobInfo;

  let worker: string | null = null;
  if (info.assigned_to) {
    const { data } = await db
      .from("members")
      .select("display_name")
      .eq("user_id", info.assigned_to)
      .maybeSingle();
    worker = data?.display_name ?? null;
  }

  let owners: string[] = [];
  if (event === "done") {
    const { data } = await db
      .from("members")
      .select("user_id")
      .eq("company_id", info.company_id)
      .eq("role", "owner");
    owners = (data ?? []).map((m: { user_id: string }) => m.user_id);
  }

  const users = recipients(event, info, owners, input.actor);
  if (users.length === 0) return reply(200, { sent: 0, removed: 0 });

  const { data: rows } = await db
    .from("push_tokens")
    .select("token")
    .in("user_id", users);
  const tokens = (rows ?? []).map((r: { token: string }) => r.token);
  if (tokens.length === 0) return reply(200, { sent: 0, removed: 0 });

  const sa = JSON.parse(Deno.env.get("FCM_SERVICE_ACCOUNT") ?? "{}");
  if (!sa.project_id) return reply(500, { error: "fcm_not_configured" });
  const bearer = await accessToken(sa);
  const url = `https://fcm.googleapis.com/v1/projects/${sa.project_id}/messages:send`;

  let sent = 0;
  const dead: string[] = [];
  await Promise.all(tokens.map(async (token) => {
    const res = await fetch(url, {
      method: "POST",
      headers: {
        Authorization: `Bearer ${bearer}`,
        "Content-Type": "application/json",
      },
      body: JSON.stringify(fcmBody(token, event as PushEvent, info, worker)),
    });
    if (res.ok) {
      sent++;
      return;
    }
    const body = await res.json().catch(() => null);
    if (isDeadToken(res.status, body)) dead.push(token);
  }));

  if (dead.length > 0) await db.from("push_tokens").delete().in("token", dead);
  return reply(200, { sent, removed: dead.length });
});
