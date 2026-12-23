// Copies the version from package.json to gradle.properties, after "changeset version" has raised it.
// Usage: node tools/sync_version.mjs [--check]
// With --check it changes nothing and fails if the two differ.
import { existsSync, readFileSync, writeFileSync } from "node:fs";
import {
  CHANGELOG,
  GRADLE_PROPERTIES,
  MOD_VERSION_LINE,
  PACKAGE_LOCK,
  modVersion,
  packageVersion,
} from "./versions.mjs";

const version = packageVersion();
const current = modVersion();

if (process.argv.includes("--check")) {
  if (version !== current) {
    console.error(
      `package.json has version ${version}, but gradle.properties has mod_version=${current}.\n` +
        "Don't edit either by hand: add a changeset (see .changeset/README.md). " +
        'To repair it, set the right version in package.json and run "node tools/sync_version.mjs".',
    );
    process.exit(1);
  }
  console.log(`package.json and gradle.properties both have ${version}`);
} else {
  const properties = readFileSync(GRADLE_PROPERTIES, "utf8");
  writeFileSync(GRADLE_PROPERTIES, properties.replace(MOD_VERSION_LINE, () => `mod_version=${version}`));

  // Changesets leaves the lockfile's copy of the version alone, and the next "npm install" would change it.
  const lock = JSON.parse(readFileSync(PACKAGE_LOCK, "utf8"));
  lock.version = version;
  lock.packages[""].version = version;
  writeFileSync(PACKAGE_LOCK, JSON.stringify(lock, null, 2) + "\n");

  // Spotless checks the changelog like every other Markdown file.
  if (existsSync(CHANGELOG)) {
    const text = readFileSync(CHANGELOG, "utf8");
    writeFileSync(CHANGELOG, text.replace(/[^\S\n]+$/gm, "").trimEnd() + "\n");
  }
  console.log(`mod_version is ${version}`);
}
