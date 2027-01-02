// Says whether the version in this checkout still has to be released.
// Usage: RELEASE_TAGS="$(git ls-remote --tags origin)" node tools/release_state.mjs [--notes <file>]
// Prints these, in the form GitHub Actions takes as step outputs:
//   version=<mod_version>
//   release=true or false
//   commit=<the commit that raised the version, if it has to be released>. Needs the whole history
//   problem=<why it can't be released although it should be, or nothing>
// With --notes it only prints the first two, and writes the changelog's text for the version to that file.
import { writeFileSync } from "node:fs";
import { changelogSection, modVersion, packageVersion, versionCommit } from "./versions.mjs";

const tags = process.env.RELEASE_TAGS;
if (tags === undefined) {
  // Guessing here could release a version twice.
  console.error('RELEASE_TAGS is not set. Set it to the output of "git ls-remote --tags origin".');
  process.exit(2);
}

const version = modVersion();
const notes = changelogSection(version);
const tagged = tags.split(/\s+/).includes(`refs/tags/v${version}`);

const flag = process.argv.indexOf("--notes");

let problem = null;
let commit = null;
if (packageVersion() !== version) {
  problem = `package.json has version ${packageVersion()}, but mod_version is ${version}`;
} else if (!tagged && notes === null) {
  problem = `Version ${version} has no tag yet, but CHANGELOG.md has no entry for ${version}`;
} else if (!tagged && flag < 0) {
  commit = versionCommit(version);
  if (commit === null) {
    problem = `No commit has mod_version=${version}`;
  }
}
const release = problem === null && !tagged;

console.error(problem ?? (release ? `Version ${version} has to be released` : `Nothing to release: the tag v${version} already exists`));
console.log(`version=${version}`);
console.log(`release=${release}`);

if (flag < 0) {
  console.log(`commit=${commit ?? ""}`);
  console.log(`problem=${problem ?? ""}`);
} else {
  const file = process.argv[flag + 1];
  if (!file || notes === null) {
    console.error(file ? `No notes to write: CHANGELOG.md has no entry for ${version}` : "--notes needs a file");
    process.exit(1);
  }
  writeFileSync(file, notes + "\n");
}
