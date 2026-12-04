// Pure rules for the demo cleanup, kept apart so they can be tested without a database.

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/;

// Only a well-formed company id may become a storage prefix. This also rules out "", "demo" and
// anything with a slash or dots.
export function isCompanyId(id: string): boolean {
  return UUID.test(id);
}

// The folder holding a company's files in a bucket, with the trailing slash. Never "demo/".
export function companyPrefix(companyId: string): string {
  if (!isCompanyId(companyId)) throw new Error("not a company id");
  return `${companyId}/`;
}

// Of the paths found while walking a company's folder, those that may be removed: inside the
// company's own folder and nowhere else. Anything under demo/ (the shared files) is never removed.
export function removablePaths(companyId: string, paths: string[]): string[] {
  const prefix = companyPrefix(companyId);
  return paths.filter((p) => p.startsWith(prefix) && p.length > prefix.length && !p.includes(".."));
}

// A demo's users are anonymous with no email. Someone who linked an email to their demo account has
// a real account now and is never deleted with the demo.
export function isDemoUser(user: { is_anonymous?: boolean; email?: string | null }): boolean {
  return user.is_anonymous === true && !user.email;
}

export function chunks<T>(items: T[], size: number): T[][] {
  const out: T[][] = [];
  for (let i = 0; i < items.length; i += size) out.push(items.slice(i, i + size));
  return out;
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
