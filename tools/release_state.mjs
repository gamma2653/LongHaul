// Says whether the version in this checkout still has to be released.
// Usage: RELEASE_TAGS="$(git ls-remote --tags origin)" node tools/release_state.mjs [--notes <file>]
// Prints version=<mod_version> and release=true or false, in the form GitHub Actions takes as step outputs.
// With --notes it also writes the changelog's text for the version to that file.
import { writeFileSync } from "node:fs";
import { changelogSection, modVersion, packageVersion } from "./versions.mjs";

const tags = process.env.RELEASE_TAGS;
if (tags === undefined) {
  // Guessing here could release a version twice.
  console.error('RELEASE_TAGS is not set. Set it to the output of "git ls-remote --tags origin".');
  process.exit(2);
}

const version = modVersion();
const notes = changelogSection(version);
const tagged = tags.split(/\s+/).includes(`refs/tags/v${version}`);

let reason = null;
if (packageVersion() !== version) {
  reason = `package.json has version ${packageVersion()}, but mod_version is ${version}`;
} else if (notes === null) {
  reason = `CHANGELOG.md has no entry for ${version}`;
} else if (tagged) {
  reason = `the tag v${version} already exists`;
}

console.error(reason ? `Nothing to release: ${reason}` : `Version ${version} has to be released`);
console.log(`version=${version}`);
console.log(`release=${reason === null}`);

const flag = process.argv.indexOf("--notes");
if (flag >= 0) {
  const file = process.argv[flag + 1];
  if (!file || notes === null) {
    console.error(file ? `No notes to write: CHANGELOG.md has no entry for ${version}` : "--notes needs a file");
    process.exit(1);
  }
  writeFileSync(file, notes + "\n");
}
