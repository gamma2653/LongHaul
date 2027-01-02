// Where the version is written down, shared by the release tools.
// package.json is the source of truth, because changesets writes it. gradle.properties mirrors it for the build.
import { execFileSync } from "node:child_process";
import { existsSync, readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";

const fromRoot = (name) => fileURLToPath(new URL(`../${name}`, import.meta.url));

export const PACKAGE = fromRoot("package.json");
export const PACKAGE_LOCK = fromRoot("package-lock.json");
export const GRADLE_PROPERTIES = fromRoot("gradle.properties");
export const CHANGELOG = fromRoot("CHANGELOG.md");

export const MOD_VERSION_LINE = /^mod_version=(.*)$/m;

export function packageVersion() {
  return JSON.parse(readFileSync(PACKAGE, "utf8")).version;
}

export function modVersion() {
  const line = readFileSync(GRADLE_PROPERTIES, "utf8").match(MOD_VERSION_LINE);
  if (!line) {
    throw new Error("gradle.properties has no mod_version line");
  }
  return line[1].trim();
}

/** The commit that brought this mod_version to the current branch, a merge if it came with one. Null if it isn't committed. */
export function versionCommit(version) {
  const git = (...args) => execFileSync("git", args, { cwd: fromRoot(""), encoding: "utf8" });
  let found = null;
  // From the newest change of the file back to the oldest that has the version.
  for (const commit of git("log", "--first-parent", "--format=%H", "--", "gradle.properties").split("\n").filter(Boolean)) {
    if (git("show", `${commit}:gradle.properties`).match(MOD_VERSION_LINE)?.[1].trim() !== version) {
      break;
    }
    found = commit;
  }
  return found;
}

/** The changelog's text for one version without its heading, or null if it has no such heading. */
export function changelogSection(version) {
  if (!existsSync(CHANGELOG)) {
    return null;
  }
  const lines = readFileSync(CHANGELOG, "utf8").split(/\r?\n/);
  const start = lines.findIndex((line) => line.trimEnd() === `## ${version}`);
  if (start < 0) {
    return null;
  }
  const next = lines.findIndex((line, i) => i > start && line.startsWith("## "));
  return lines.slice(start + 1, next < 0 ? undefined : next).join("\n").trim();
}
