import { assertEquals } from "jsr:@std/assert@1";
import { fcmBody, isDeadToken, recipients, safeEqual } from "./logic.ts";

const job = {
  id: "j1",
  title: "AC service",
  scheduled_start: "2026-12-05T10:00:00Z",
  scheduled_end: "2026-12-05T11:00:00Z",
  company_id: "c1",
  assigned_to: "w1",
  status: "scheduled",
};

Deno.test("assigned goes to the worker", () => {
  assertEquals(recipients("assigned", job, ["o1"], "o1"), ["w1"]);
});
Deno.test("assigned skips the actor", () => {
  assertEquals(recipients("assigned", job, ["o1"], "w1"), []);
});
Deno.test("assigned without worker sends nothing", () => {
  assertEquals(recipients("assigned", { assigned_to: null }, ["o1"], null), []);
});
Deno.test("done goes to owners except the actor, no duplicates", () => {
  assertEquals(recipients("done", job, ["o1", "o2", "o2"], "o1"), ["o2"]);
});
Deno.test("unknown event sends nothing", () => {
  assertEquals(recipients("other", job, ["o1"], null), []);
});
Deno.test("fcmBody is data-only with high priority", () => {
  const b = fcmBody("tok", "done", job, null);
  assertEquals(b.message.token, "tok");
  assertEquals(b.message.android.priority, "HIGH");
  assertEquals(b.message.data, {
    kind: "done",
    job_id: "j1",
    title: "AC service",
    start: job.scheduled_start,
    end: job.scheduled_end,
    worker: "",
  });
  assertEquals("notification" in b.message, false);
});
Deno.test("dead tokens", () => {
  assertEquals(isDeadToken(404, {}), true);
  assertEquals(isDeadToken(400, { error: { status: "INVALID_ARGUMENT", message: "The registration token is not valid" } }), true);
  assertEquals(isDeadToken(400, { error: { status: "INVALID_ARGUMENT", message: "bad data key" } }), false);
  assertEquals(isDeadToken(403, { error: { details: [{ errorCode: "UNREGISTERED" }] } }), true);
  assertEquals(isDeadToken(500, null), false);
});
Deno.test("safeEqual", () => {
  assertEquals(safeEqual("abc", "abc"), true);
  assertEquals(safeEqual("abc", "abd"), false);
  assertEquals(safeEqual("abc", "abcd"), false);
});
