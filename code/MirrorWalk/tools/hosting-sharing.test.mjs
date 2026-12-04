import assert from "node:assert/strict";

const site = "http://127.0.0.1:5000";
const association = await fetch(site + "/.well-known/assetlinks.json", { redirect: "manual" });
assert.equal(association.status, 200);
assert.match(association.headers.get("content-type"), /^application\/json/i);
const [statement] = await association.json();
assert.equal(statement.target.package_name, "com.mirrorwalk");
assert.match(statement.target.sha256_cert_fingerprints[0], /^(?:[A-F0-9]{2}:){31}[A-F0-9]{2}$/);

const page = await fetch(site + "/p/emulator-owner_987654321");
assert.equal(page.status, 200);
const html = await page.text();
for (const property of ["title", "description", "image"]) {
  assert.ok(html.includes('property="og:' + property + '"'));
}
assert.ok(html.includes('href="/get-app.html"'));
assert.equal((await fetch(site + "/get-app.html")).status, 200);
assert.equal((await fetch(site + "/post.js")).status, 200);
assert.equal((await fetch(site + "/mirrorwalk.png")).status, 200);
console.log("PASS: Hosting rewrite, static Open Graph card, install page, and association JSON.");
