export type PushEvent = "assigned" | "done";

export interface JobInfo {
  id: string;
  title: string;
  scheduled_start: string;
  scheduled_end: string;
  company_id: string;
  assigned_to: string | null;
  status: string;
}

// User ids to notify. The actor is never notified about their own action.
export function recipients(
  event: string,
  job: Pick<JobInfo, "assigned_to">,
  owners: string[],
  actor: string | null | undefined,
): string[] {
  let ids: string[];
  if (event === "assigned") ids = job.assigned_to ? [job.assigned_to] : [];
  else if (event === "done") ids = owners;
  else ids = [];
  return [...new Set(ids)].filter((id) => id !== actor);
}

// Data-only message: the phone writes the text in its own language and time zone.
export function fcmBody(
  token: string,
  event: PushEvent,
  job: JobInfo,
  worker: string | null,
) {
  return {
    message: {
      token,
      android: { priority: "HIGH" },
      data: {
        kind: event,
        job_id: job.id,
        title: job.title,
        start: job.scheduled_start,
        end: job.scheduled_end,
        worker: worker ?? "",
      },
    },
  };
}

// True when FCM says this token will never work again.
export function isDeadToken(status: number, body: unknown): boolean {
  if (status === 404) return true;
  const err = (body as { error?: { status?: string; message?: string; details?: { errorCode?: string }[] } })?.error;
  if (!err) return false;
  if (err.details?.some((d) => d.errorCode === "UNREGISTERED")) return true;
  if (err.status === "UNREGISTERED") return true;
  return err.status === "INVALID_ARGUMENT" && /token/i.test(err.message ?? "");
}

export function safeEqual(a: string, b: string): boolean {
  const x = new TextEncoder().encode(a);
  const y = new TextEncoder().encode(b);
  let diff = x.length ^ y.length;
  for (let i = 0; i < Math.max(x.length, y.length); i++) {
    diff |= (x[i] ?? 0) ^ (y[i] ?? 0);
  }
  return diff === 0;
}
