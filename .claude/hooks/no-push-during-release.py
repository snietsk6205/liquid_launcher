#!/usr/bin/env python3
"""PreToolUse hook: stops a `git push` while a release run is going, because the push would cancel the release.

When GitHub cannot be asked, the push goes through: the hook guards against a slip, it is not a lock.
"""
import json
import re
import subprocess
import sys

command = json.load(sys.stdin).get("tool_input", {}).get("command", "")
if not re.search(r"\bgit\b[^|;&\n]*\bpush\b", command):
    sys.exit(0)


def run(*args):
    return subprocess.run(args, capture_output=True, text=True, timeout=20)


try:
    url = run("git", "remote", "get-url", "origin").stdout.strip()
    repo = re.search(r"([^/:]+/[^/]+?)(?:\.git)?/?$", url).group(1)
    runs = []
    for status in ("in_progress", "queued"):
        runs += json.loads(run("gh", "api", f"repos/{repo}/actions/runs?status={status}&per_page=20").stdout)["workflow_runs"]
except Exception:
    sys.exit(0)

for r in runs:
    branch = r.get("head_branch") or ""
    # The run is cancelled by a push to its own branch only.
    if "[release]" not in ((r.get("head_commit") or {}).get("message") or ""):
        continue
    here = run("git", "branch", "--show-current").stdout.strip()
    if branch and (branch == here or re.search(r"(^|[\s:/])" + re.escape(branch) + r"(\s|$)", command)):
        print(f"A release is being built from {branch}: {r['html_url']}\nPushing there now would cancel it. Wait until it ends.", file=sys.stderr)
        sys.exit(2)
