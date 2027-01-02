// A git repository in a temporary folder, for the tests of the tools.
import { execFileSync, spawnSync } from "node:child_process";
import { copyFileSync, mkdirSync, mkdtempSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const TOOLS = fileURLToPath(new URL("../", import.meta.url));

export function repository(t) {
  const root = mkdtempSync(join(tmpdir(), "longhaul-"));
  t.after(() => rmSync(root, { recursive: true, force: true }));

  const git = (...args) => execFileSync("git", args, { cwd: root, encoding: "utf8" }).trim();
  git("init", "--quiet", "--initial-branch=main");
  git("config", "user.name", "Test");
  git("config", "user.email", "test@example.invalid");
  git("config", "commit.gpgsign", "false");
  git("config", "core.autocrlf", "false");

  /** Writes files, given as path and text. */
  const write = (files) => {
    for (const [path, text] of Object.entries(files)) {
      mkdirSync(dirname(join(root, path)), { recursive: true });
      writeFileSync(join(root, path), text);
    }
  };
  return {
    root,
    git,
    write,
    /** Writes files and commits everything. Returns the commit. */
    commit(files) {
      write(files);
      git("add", "--all");
      git("commit", "--quiet", "--message", "Change");
      return git("rev-parse", "HEAD");
    },
    /** Copies tools into the repository, for those that work on the folder they are in. */
    addTools(...names) {
      mkdirSync(join(root, "tools"), { recursive: true });
      for (const name of names) {
        copyFileSync(join(TOOLS, name), join(root, "tools", name));
      }
    },
    run(script, args = [], env = {}) {
      return spawnSync(process.execPath, [script, ...args], { cwd: root, encoding: "utf8", env: { ...process.env, ...env } });
    },
  };
}

export const tool = (name) => join(TOOLS, name);
