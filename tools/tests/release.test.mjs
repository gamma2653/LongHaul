import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { join } from "node:path";
import { test } from "node:test";
import { repository } from "./repository.mjs";

const changelog = (...versions) => `# longhaul\n${versions.map((v) => `\n## ${v}\n\n### Patch Changes\n\n- What ${v} brought.\n`).join("")}`;

/** The files that hold a version. */
const versioned = (version, ...older) => ({
  "package.json": JSON.stringify({ name: "longhaul", version }, null, 2) + "\n",
  "package-lock.json": JSON.stringify({ name: "longhaul", version, packages: { "": { version } } }, null, 2) + "\n",
  "gradle.properties": `mod_id=longhaul\nmod_version=${version}\n`,
  "CHANGELOG.md": changelog(version, ...older),
});

function released(t) {
  const repo = repository(t);
  repo.addTools("versions.mjs", "release_state.mjs", "sync_version.mjs");
  repo.commit(versioned("0.1.0"));
  return repo;
}

function state(repo, ...tags) {
  const result = repo.run("tools/release_state.mjs", [], { RELEASE_TAGS: tags.map((tag) => `abc\trefs/tags/${tag}`).join("\n") });
  assert.equal(result.status, 0, result.stderr);
  return Object.fromEntries(
    result.stdout
      .trimEnd()
      .split("\n")
      .map((line) => [line.slice(0, line.indexOf("=")), line.slice(line.indexOf("=") + 1)]),
  );
}

test("releases the commit that raised the version, not a later one", (t) => {
  const repo = released(t);
  const raised = repo.commit(versioned("0.2.0", "0.1.0"));
  repo.commit({ "later.txt": "Not in 0.2.0\n" });
  repo.commit({ "gradle.properties": "# Later too\nmod_id=longhaul\nmod_version=0.2.0\n" });
  assert.deepEqual(state(repo, "v0.1.0"), { version: "0.2.0", release: "true", commit: raised, problem: "" });
});

test("releases the merge, if the version came with one", (t) => {
  const repo = released(t);
  repo.git("switch", "--quiet", "--create", "version");
  repo.commit(versioned("0.2.0", "0.1.0"));
  repo.git("switch", "--quiet", "main");
  repo.commit({ "meanwhile.txt": "On main\n" });
  repo.git("merge", "--quiet", "--no-ff", "--message", "Merge", "version");
  assert.equal(state(repo, "v0.1.0").commit, repo.git("rev-parse", "HEAD"));
});

test("releases nothing twice", (t) => {
  const result = state(released(t), "v0.1.0");
  assert.equal(result.release, "false");
  assert.equal(result.problem, "");
});

test("says when the versions differ", (t) => {
  const repo = released(t);
  repo.commit({ "gradle.properties": "mod_version=0.2.0\n" });
  const result = state(repo, "v0.1.0");
  assert.equal(result.release, "false");
  assert.match(result.problem, /package\.json has version 0\.1\.0, but mod_version is 0\.2\.0/);
});

test("says when a new version has no changelog entry", (t) => {
  const repo = released(t);
  repo.commit({ ...versioned("0.2.0"), "CHANGELOG.md": changelog("0.1.0") });
  const result = state(repo, "v0.1.0");
  assert.equal(result.release, "false");
  assert.match(result.problem, /no entry for 0\.2\.0/);
});

test("fails without the tags", (t) => {
  const repo = released(t);
  const env = { ...process.env, RELEASE_TAGS: undefined };
  assert.equal(repo.run("tools/release_state.mjs", [], env).status, 2);
});

test("writes the notes of one version only", (t) => {
  const repo = released(t);
  repo.commit(versioned("0.2.0", "0.1.0"));
  const result = repo.run("tools/release_state.mjs", ["--notes", "notes.md"], { RELEASE_TAGS: "" });
  assert.equal(result.status, 0, result.stderr);
  assert.equal(readFileSync(join(repo.root, "notes.md"), "utf8"), "### Patch Changes\n\n- What 0.2.0 brought.\n");
});

test("copies the version from package.json", (t) => {
  const repo = released(t);
  repo.write({ "package.json": versioned("0.2.0")["package.json"] });
  assert.equal(repo.run("tools/sync_version.mjs", ["--check"]).status, 1);
  assert.equal(repo.run("tools/sync_version.mjs").status, 0);
  assert.equal(repo.run("tools/sync_version.mjs", ["--check"]).status, 0);
  assert.equal(readFileSync(join(repo.root, "gradle.properties"), "utf8"), "mod_id=longhaul\nmod_version=0.2.0\n");
  const lock = JSON.parse(readFileSync(join(repo.root, "package-lock.json"), "utf8"));
  assert.deepEqual([lock.version, lock.packages[""].version], ["0.2.0", "0.2.0"]);
});
