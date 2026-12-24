---
name: release
description: Publish a new version of Liquid Launcher as a GitHub release. Only the user starts this.
disable-model-invocation: true
---

Release version $ARGUMENTS (when empty: the next version that fits the changelog; say which).

1. The branch holds the newest `main`, the tree is clean, and no run is going on it:
   `gh api 'repos/{owner}/{repo}/actions/runs?status=in_progress' --jq '.workflow_runs[].html_url'`
2. Run `/code-review` on the changes since the last tag. Fix what is real.
3. Set `app.versionName` in `gradle.properties`. In `CHANGELOG.md`, the version's section has today's date and only what
   the user will notice. Check it: `python3 ci/release_notes.py <version>`.
4. `./gradlew testDebugUnitTest :app:assembleRelease` passes here.
5. Update `docs/STATUS.md`: what is new, and what to look at on the phone.
6. Commit with the subject `<version> [release]` and push. Then push nothing to that branch until the run ends.
7. The run must publish: build, three emulator parts, signing, release. On a failure, read the log, fix the cause and
   push again; never skip or loosen a check.
8. Bring `main` up to the released commit with a merge commit whose message has no marker, or it releases twice.
9. Tell the user: the release link, the build number, and the short list to check on the phone.
