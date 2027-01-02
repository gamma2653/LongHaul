import assert from "node:assert/strict";
import { test } from "node:test";
import { repository, tool } from "./repository.mjs";

const GOOD = '---\n"longhaul": minor\n---\n\nBoats carry weight.\n';
const EMPTY = "---\n---\n";

/** Runs the check on a pull request that writes these files. */
function check(t, files, before = {}) {
  const repo = repository(t);
  const base = repo.commit({ "README.md": "Long Haul\n", ...before });
  repo.git("switch", "--quiet", "--create", "change");
  repo.commit(files);
  return repo.run(tool("check_changeset.mjs"), [base]);
}

for (const [name, text] of Object.entries({
  "a step and a text": GOOD,
  "no quotes": "---\nlonghaul: patch\n---\n\nA fix.\n",
  "Windows line ends": GOOD.replaceAll("\n", "\r\n"),
  "an empty one": EMPTY,
  "an empty one from npx changeset": "---\n{}\n---\n",
})) {
  test(`accepts ${name}`, (t) => {
    const result = check(t, { ".changeset/new.md": text });
    assert.equal(result.status, 0, result.stderr);
  });
}

for (const [name, [text, why]] of Object.entries({
  "no front part": ["Boats carry weight.\n", /two --- lines/],
  "another package": ['---\n"other": minor\n---\n\nText.\n', /names the package "other"/],
  "an unknown step": ['---\n"longhaul": huge\n---\n\nText.\n', /its step is "huge"/],
  "no space after the colon": ['---\n"longhaul":minor\n---\n\nText.\n', /isn't like/],
  "the package twice": ['---\n"longhaul": minor\n"longhaul": patch\n---\n\nText.\n', /more than once/],
  "a step without a text": ['---\n"longhaul": minor\n---\n', /no text/],
  "a text without a step": ["---\n---\n\nBoats carry weight.\n", /no step/],
})) {
  test(`refuses ${name}`, (t) => {
    const result = check(t, { ".changeset/new.md": text });
    assert.equal(result.status, 1);
    assert.match(result.stderr, why);
  });
}

test("refuses a pull request without a changeset", (t) => {
  const result = check(t, { "README.md": "Changed\n" });
  assert.equal(result.status, 1);
  assert.match(result.stderr, /adds no changeset of its own/);
});

test("doesn't count a changeset that was there before, even if it is edited", (t) => {
  const result = check(t, { ".changeset/old.md": EMPTY }, { ".changeset/old.md": GOOD });
  assert.equal(result.status, 1);
  assert.match(result.stderr, /adds no changeset of its own/);
});

test("doesn't count files that Changesets ignores", (t) => {
  const result = check(t, { ".changeset/.new.md": GOOD, ".changeset/README.md": "# Changesets\n" });
  assert.equal(result.status, 1);
  assert.match(result.stderr, /adds no changeset of its own/);
});

test("refuses a pull request that breaks an older changeset", (t) => {
  const result = check(t, { ".changeset/new.md": EMPTY, ".changeset/old.md": "Broken\n" }, { ".changeset/old.md": GOOD });
  assert.equal(result.status, 1);
  assert.match(result.stderr, /old\.md: it doesn't start/);
});
