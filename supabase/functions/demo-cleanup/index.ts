import { createClient } from "npm:@supabase/supabase-js@2.49.4";
import { chunks, companyPrefix, isDemoUser, removablePaths, safeEqual } from "./logic.ts";

// Deletes expired demo companies with their users and files, and anonymous users who never started
// a demo. Called once a day by pg_cron (private.call_demo_cleanup), with the shared secret.
const MAX_COMPANIES = 100;
const MAX_ABANDONED = 500;
const PAGE = 1000;

const db = createClient(
  Deno.env.get("SUPABASE_URL")!,
  Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!,
  { auth: { persistSession: false } },
);

function reply(status: number, body: unknown) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json" },
  });
}

// Every file under prefix, walking into folders (page by page). Folders show up in a listing without
// an id. Too deep is an error, not "nothing there": the company must stay until all its files are gone.
async function walk(bucket: string, prefix: string, depth = 0): Promise<string[]> {
  if (depth > 3) throw new Error(`${bucket}/${prefix} is nested too deep`);
  const files: string[] = [];
  for (let offset = 0;; offset += PAGE) {
    const { data, error } = await db.storage.from(bucket).list(prefix.replace(/\/$/, ""), { limit: PAGE, offset });
    if (error) throw new Error(`list ${bucket}/${prefix}: ${error.message}`);
    for (const entry of data ?? []) {
      const path = `${prefix}${entry.name}`;
      if (entry.id) files.push(path);
      else files.push(...await walk(bucket, `${path}/`, depth + 1));
    }
    if ((data ?? []).length < PAGE) return files;
  }
}

async function removeFiles(bucket: string, companyId: string): Promise<number> {
  const paths = removablePaths(companyId, await walk(bucket, companyPrefix(companyId)));
  for (const batch of chunks(paths, 100)) {
    const { error } = await db.storage.from(bucket).remove(batch);
    if (error) throw new Error(`remove ${bucket}: ${error.message}`);
  }
  // Nothing may be left, or those files would never be found again once the company is gone.
  const left = await walk(bucket, companyPrefix(companyId));
  if (left.length > 0) throw new Error(`${left.length} files left in ${bucket}`);
  return paths.length;
}

Deno.serve(async (req) => {
  const secret = Deno.env.get("PUSH_WEBHOOK_SECRET") ?? "";
  const auth = req.headers.get("Authorization") ?? "";
  if (!secret || !safeEqual(auth, `Bearer ${secret}`)) {
    return reply(401, { error: "unauthorized" });
  }

  const now = new Date();
  const stats = { companies: 0, users: 0, files: 0, abandoned: 0, failed: 0 };

  const { data: expired, error } = await db
    .from("companies")
    .select("id")
    .not("demo_expires_at", "is", null)
    .lt("demo_expires_at", now.toISOString())
    .limit(MAX_COMPANIES);
  if (error) return reply(500, { error: "db_error", detail: error.message });

  for (const { id } of expired ?? []) {
    // A company stays until everything of it is gone, so a failed run is simply retried tomorrow.
    try {
      // Checked before anything is removed: only a demo that has expired is ever touched.
      const { data: still, error: stillError } = await db.from("companies").select("id").eq("id", id)
        .not("demo_expires_at", "is", null).lt("demo_expires_at", now.toISOString()).maybeSingle();
      if (stillError) throw new Error(stillError.message);
      if (!still) continue;

      const { data: users, error: usersError } = await db.rpc("demo_user_ids", { company: id });
      if (usersError) throw new Error(usersError.message);
      const userIds = (users ?? []) as string[];

      stats.files += await removeFiles("job-photos", id);
      stats.files += await removeFiles("company-logos", id);

      // Jobs first: clients can't be deleted while jobs point at them.
      const jobs = await db.from("jobs").delete().eq("company_id", id);
      if (jobs.error) throw new Error(jobs.error.message);
      // Guarded again here, so a company that is not an expired demo can never be deleted.
      const company = await db.from("companies").delete().eq("id", id)
        .not("demo_expires_at", "is", null).lt("demo_expires_at", now.toISOString()).select("id");
      if (company.error) throw new Error(company.error.message);
      if ((company.data ?? []).length === 0) throw new Error("company was not deleted");
      stats.companies++;

      for (const userId of userIds) {
        // A visitor who linked an email to the demo account has a real account now: leave it alone.
        const found = await db.auth.admin.getUserById(userId);
        if (found.error || !found.data.user) {
          console.error(`getUser ${userId}: ${found.error?.message ?? "not found"}`);
          continue;
        }
        if (!isDemoUser(found.data.user)) {
          console.log(`kept real account ${userId}`);
          continue;
        }
        const res = await db.auth.admin.deleteUser(userId);
        if (res.error) console.error(`deleteUser ${userId}: ${res.error.message}`);
        else stats.users++;
      }
    } catch (e) {
      stats.failed++;
      console.error(`demo ${id}: ${(e as Error).message}`);
    }
  }

  // Visitors who signed in anonymously and never started a demo. The database picks them (anonymous, no
  // email, older than 7 days, no membership, not a ghost), so nobody real can be on the list.
  try {
    const { data: abandoned, error: abandonedError } = await db.rpc("demo_abandoned_user_ids", { max_rows: MAX_ABANDONED });
    if (abandonedError) throw new Error(abandonedError.message);
    for (const userId of (abandoned ?? []) as string[]) {
      const res = await db.auth.admin.deleteUser(userId);
      if (res.error) console.error(`deleteUser ${userId}: ${res.error.message}`);
      else stats.abandoned++;
    }
  } catch (e) {
    stats.failed++;
    console.error(`abandoned users: ${(e as Error).message}`);
  }

  console.log(JSON.stringify(stats));
  return reply(200, stats);
});
