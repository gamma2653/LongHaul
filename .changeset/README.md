# Changesets

A changeset is a small file that says what a pull request changes for players and how big a step the version takes. Every pull request adds its own, also when it is stacked on another one. CI checks this.

## Add one

Write a file with any name ending in `.md` in this folder, for example `.changeset/steadier-boats.md`. You don't need Node for it:

```
---
"longhaul": minor
---

Boats now carry weight. Overload one and it sinks.
```

- The first part is always `"longhaul"` and one of `patch` (a fix), `minor` (something new) or `major` (a break, such as worlds that can't be loaded any more).
- The text is one or two sentences for players. It goes into `CHANGELOG.md` and the release notes as it is.

`npm ci` and then `npx changeset` asks the same questions and writes the file for you.

## Nothing to tell players

A pull request that needs no release note, such as one that only touches tests, adds an empty changeset. That is a file with only this in it, or `npx changeset --empty`:

```
---
---
```

## What happens to them

After a merge to `main`, a workflow opens or updates the pull request *Version Long Haul*. It uses up the changesets here, raises the version in `package.json` and `gradle.properties`, and writes `CHANGELOG.md`. That pull request is generated: don't edit it or the versions by hand. Merging it publishes the release.
