// Fails unless a pull request adds a changeset of its own.
// Usage: node tools/check_changeset.mjs <base-sha>
// The base is the pull request's own, not main, so the changesets of the layers below a stacked one don't count.
import { execFileSync } from "node:child_process";
import { readFileSync } from "node:fs";

const PACKAGE = "longhaul";
const BUMPS = ["patch", "minor", "major"];

const HELP = `Add a file such as .changeset/what-changed.md with:

---
"${PACKAGE}": minor
---

One or two sentences that tell players what is new.

The step is patch, minor or major. If players won't notice the change, leave out
the "${PACKAGE}" line and the text, so only the two --- lines are left.
"npx changeset" and "npx changeset --empty" write these files too.
See .changeset/README.md.`;

const git = (...args) => execFileSync("git", args, { encoding: "utf8" });

/** What is wrong with a changeset, or null. */
function problem(text) {
  const lines = text.trimStart().split(/\r?\n/);
  const end = lines.findIndex((line, i) => i > 0 && line.trim() === "---");
  if (lines[0].trim() !== "---" || end < 0) {
    return "it doesn't start with a part between two --- lines";
  }
  for (const line of lines.slice(1, end)) {
    // "npx changeset --empty" writes {} for no packages.
    if (!line.trim() || line.trim() === "{}") {
      continue;
    }
    const entry = line.match(/^\s*(["']?)([^"':]+)\1\s*:\s*(["']?)([^"'\s]+)\3\s*$/);
    if (!entry) {
      return `it has a line that isn't like "${PACKAGE}": minor, namely: ${line}`;
    }
    const [, , name, , bump] = entry;
    if (name.trim() !== PACKAGE) {
      return `it names the package "${name.trim()}", but the only one is "${PACKAGE}"`;
    }
    if (!BUMPS.includes(bump)) {
      return `its step is "${bump}", but it has to be ${BUMPS.join(", ")}`;
    }
  }
  return null;
}

const base = process.argv[2];
if (!base) {
  console.error("Usage: node tools/check_changeset.mjs <base-sha>");
  process.exit(2);
}

process.chdir(git("rev-parse", "--show-toplevel").trim());
const mergeBase = git("merge-base", base, "HEAD").trim();
const added = git("diff", "--name-only", "-z", "--no-renames", "--diff-filter=A", mergeBase, "HEAD", "--", ".changeset")
  .split("\0")
  .filter((path) => /^\.changeset\/[^/]+\.md$/.test(path) && !/\/readme\.md$/i.test(path));

if (added.length === 0) {
  console.error(`This pull request adds no changeset of its own.\n\n${HELP}`);
  process.exit(1);
}

let failed = false;
for (const path of added) {
  const wrong = problem(readFileSync(path, "utf8"));
  if (wrong) {
    console.error(`${path}: ${wrong}`);
    failed = true;
  } else {
    console.log(`${path}: ok`);
  }
}
if (failed) {
  console.error(`\n${HELP}`);
  process.exit(1);
}
