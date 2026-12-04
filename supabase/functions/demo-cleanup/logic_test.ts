import { assertEquals, assertThrows } from "jsr:@std/assert@1";
import { chunks, companyPrefix, isCompanyId, isDemoUser, removablePaths, safeEqual } from "./logic.ts";

const company = "11111111-2222-3333-4444-555555555555";

Deno.test("only real company ids are accepted", () => {
  assertEquals(isCompanyId(company), true);
  for (const bad of ["", "demo", "demo/", "../x", `${company}/x`, company.toUpperCase()]) {
    assertEquals(isCompanyId(bad), false, bad);
  }
});
Deno.test("the prefix of a company is its folder", () => {
  assertEquals(companyPrefix(company), `${company}/`);
  assertThrows(() => companyPrefix("demo"));
});
Deno.test("only files inside the company's folder are removable", () => {
  assertEquals(
    removablePaths(company, [
      `${company}/job1/a.jpg`,
      `${company}/logo.png`,
      "demo/before-1.jpg",
      "demo/logo.png",
      `99999999-2222-3333-4444-555555555555/job/a.jpg`,
      `${company}/`,
      `${company}/../demo/x.jpg`,
    ]),
    [`${company}/job1/a.jpg`, `${company}/logo.png`],
  );
});
Deno.test("shared demo files are never removable, whatever the company id", () => {
  assertEquals(removablePaths(company, ["demo/after-5.jpg"]), []);
  assertThrows(() => removablePaths("demo", ["demo/after-5.jpg"]));
});

Deno.test("only anonymous users without an email count as demo users", () => {
  assertEquals(isDemoUser({ is_anonymous: true, email: null }), true);
  assertEquals(isDemoUser({ is_anonymous: true }), true);
  assertEquals(isDemoUser({ is_anonymous: true, email: "a@b.c" }), false);
  assertEquals(isDemoUser({ is_anonymous: false, email: null }), false);
  assertEquals(isDemoUser({}), false);
});
Deno.test("chunks splits a list", () => {
  assertEquals(chunks([1, 2, 3, 4, 5], 2), [[1, 2], [3, 4], [5]]);
  assertEquals(chunks([], 3), []);
});
Deno.test("safeEqual compares bearer strings", () => {
  assertEquals(safeEqual("Bearer a", "Bearer a"), true);
  assertEquals(safeEqual("Bearer a", "Bearer b"), false);
  assertEquals(safeEqual("Bearer a", "Bearer ab"), false);
});
