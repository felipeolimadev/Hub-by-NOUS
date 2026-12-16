#!/usr/bin/env python3
"""Private NOUS issue registry. Python 3.9+ and authenticated gh required.
No tokens stored, no repository changes, no builds. Cooperative reservations."""
import argparse
import datetime as dt
import json
import re
import subprocess
import sys
from urllib.parse import quote

OWNER = "felipeolimadev"
HUB = OWNER + "/Hub-by-NOUS"
ROOT = "repos/" + HUB + "/issues"
LABEL = "nous-coordination"
REPOS = ("Hub-by-NOUS", "Design-System-NOUS", "Folio-by-NOUS", "Orbit-by-NOUS",
         "Lens-by-NOUS", "Updates-by-NOUS", "NOUS-Build-Infrastructure", "NOUS-Components")
STATES = {"active", "blocked", "paused", "handoff"}
MARKER = "NOUS-COORDINATION-V1"
MAX_AGE = 4 * 3600

def now():
    return dt.datetime.now(dt.timezone.utc).replace(microsecond=0).isoformat()

def api(path, method="GET", data=None, paginate=False):
    cmd = ["gh", "api", path, "--method", method]
    if paginate:
        cmd += ["--paginate", "--slurp"]
    if data is not None:
        cmd += ["--input", "-"]
    r = subprocess.run(cmd, input=json.dumps(data) if data is not None else None,
                       capture_output=True, text=True, encoding="utf-8")
    if r.returncode:
        raise RuntimeError("GitHub API failed: " + r.stderr.strip())
    return json.loads(r.stdout) if r.stdout.strip() else None

def repo_name(value):
    repo = value.removeprefix(OWNER + "/")
    if repo not in REPOS:
        raise ValueError("Unknown NOUS repository: " + value)
    return repo

def path_name(value):
    if value == ".":
        return value
    value = value.rstrip("/")
    if not value or value.startswith("/") or "\\" in value or any(
        p in ("", ".", "..") for p in value.split("/")) or any(c in value for c in "*?[]"):
        raise ValueError("Use an exact relative file or directory prefix: " + value)
    return value

def path_overlap(a, b):
    return a == "." or b == "." or a == b or a.startswith(b + "/") or b.startswith(a + "/")

def conflicts(a, b):
    return bool(set(a.get("resources", [])) & set(b.get("resources", []))) or (
        a["repo"] == b["repo"] and a["branch"] == b["branch"] and
        any(path_overlap(x, y) for x in a["paths"] for y in b["paths"]))

def body(rec):
    # JSON is fenced for human inspection. Parse strictly; never execute issue text.
    return ("## NOUS coordination record\n\n"
            "Task: " + rec["task"] + "\n\n"
            "Agent: " + rec["session"] + " | State: " + rec["status"] + "\n\n"
            "Target: " + rec["repo"] + " / " + rec["branch"] + "\n\n"
            "Latest checkpoint: " + rec.get("note", "") + "\n\n"
            "<!-- " + MARKER + " -->\n```json\n" +
            json.dumps(rec, ensure_ascii=False, indent=2) + "\n```\n")

def decode(issue):
    match = re.search(r"<!-- " + MARKER + r" -->\s*```json\s*(.*?)\s*```\s*$", issue.get("body") or "", re.S)
    if not match:
        raise ValueError("Issue #%s has invalid/missing coordination record" % issue["number"])
    r = json.loads(match.group(1))
    if r.get("schema") != 1 or r.get("kind") not in {"claim", "request"}:
        raise ValueError("Unsupported coordination schema")
    repo_name(r["repo"])
    if not isinstance(r["paths"], list) or not isinstance(r["resources"], list):
        raise ValueError("Invalid scope")
    for p in r["paths"]:
        path_name(p)
    for k in ("branch", "task", "session", "status", "updated"):
        if not isinstance(r[k], str) or not r[k]:
            raise ValueError("Missing " + k)
    dt.datetime.fromisoformat(r["updated"])
    if r["kind"] == "claim" and (not r["paths"] and not r["resources"]):
        raise ValueError("Empty claim")
    if issue["state"] == "open" and r["kind"] == "claim" and r["status"] not in STATES:
        raise ValueError("Invalid open claim state")
    if issue["state"] == "open" and r["kind"] == "request" and r["status"] != "requested":
        raise ValueError("Invalid open request state")
    return r

def require_private():
    info = api("repos/" + HUB)
    if info.get("private") is not True:
        raise ValueError("Coordination registry must remain private; stop")

def records():
    require_private()
    pages = api(ROOT + "?state=open&labels=" + LABEL + "&per_page=100", paginate=True)
    result = []
    for page in pages:
        for issue in page:
            if "pull_request" not in issue:
                result.append((issue, decode(issue)))
    return sorted(result, key=lambda x: x[0]["number"])

def active(rows):
    return [(i, r) for i, r in rows if r["kind"] == "claim"]

def blockers(rows, candidate, exclude=None):
    return [(i, r) for i, r in active(rows) if i["number"] != exclude and conflicts(r, candidate)]

def stale(r):
    return (dt.datetime.now(dt.timezone.utc) - dt.datetime.fromisoformat(r["updated"])).total_seconds() > MAX_AGE

def head(repo, branch):
    return api("repos/" + OWNER + "/" + repo + "/commits/" + quote(branch, safe=""))["sha"]

def owned(number, session, kind="claim"):
    i = api(ROOT + "/" + str(number))
    r = decode(i)
    if i["state"] != "open" or r["kind"] != kind or r["session"] != session:
        raise ValueError("Issue is closed, wrong kind, or owned by a different session")
    return i, r

def patch(i, r, close=False):
    r["updated"] = now()
    data = {"body": body(r)}
    if close:
        data["state"] = "closed"
    return api(ROOT + "/" + str(i["number"]), "PATCH", data)

def make_record(a, kind):
    repo = repo_name(a.repo)
    return {"schema": 1, "kind": kind, "repo": repo, "branch": a.branch,
            "base": head(repo, a.branch), "task": a.task, "session": a.session,
            "paths": sorted(set(path_name(p) for p in a.path)),
            "resources": sorted(set(a.resource)), "status": "active" if kind == "claim" else "requested",
            "updated": now(), "note": a.note, "request": getattr(a, "request", None)}

def create(a, kind):
    require_private()
    r = make_record(a, kind)
    if kind == "claim":
        if not r["paths"] and not r["resources"]:
            raise ValueError("Declare --path and/or --resource")
        if r["request"] is not None:
            q = api(ROOT + "/" + str(r["request"]))
            request = decode(q)
            if q["state"] != "open" or request["kind"] != "request" or (
                request["repo"], request["branch"]) != (r["repo"], r["branch"]):
                raise ValueError("Request target differs or request is not open")
        b = blockers(records(), r)
        if b:
            raise ValueError("Scope reserved by " + ", ".join("#%s %s" % (i["number"], x["session"]) for i,x in b))
    issue = api(ROOT, "POST", {"title": "[NOUS %s] %s: %s" % (kind.upper(), r["repo"], r["task"]),
                               "body": body(r), "labels": [LABEL, "nous-" + kind]})
    if kind == "claim":
        # A competing POST can race the initial check. Earlier issue wins.
        # All agents must recheck before editing/pushing; this is not a mutex.
        b = [(i, x) for i, x in blockers(records(), r, issue["number"]) if i["number"] < issue["number"]]
        if b:
            r["status"] = "conflict"
            r["note"] += "\nLost concurrent reservation to #" + str(b[0][0]["number"])
            patch(issue, r, close=True)
            raise ValueError("Concurrent reservation lost; no work authorized. " + issue["html_url"])
        if r["request"] is not None:
            api(ROOT + "/" + str(r["request"]) + "/comments", "POST", {
                "body": "Claim linked: #" + str(issue["number"]) + ". Request remains open until requester acknowledges."})
    print(issue["html_url"])
    print("Issue #%s | base %s" % (issue["number"], r["base"]))

def check(a):
    i, r = owned(a.issue, a.session)
    rows = records()
    if not any(x["number"] == i["number"] for x, _ in rows):
        raise ValueError("Reservation not visible in fresh registry; stop")
    b = blockers(rows, r, i["number"])
    if b:
        raise ValueError("Overlapping reservation(s): " + ", ".join("#%s" % x["number"] for x,_ in b) + "; coordinate before editing/pushing")
    if r["status"] != "active":
        raise ValueError("Reservation is not active; update to active first")
    current = head(r["repo"], r["branch"])
    print("Reservation clear: #%s | recorded base %s | current remote %s" % (i["number"], r["base"], current))
    if current != r["base"]:
        raise ValueError("HEAD changed; inspect/reconcile without force, then update --base-current")
    if stale(r):
        raise ValueError("Checkpoint older than 4h; update before continuing")

def display(a):
    rows = records()
    print("Dashboard: https://github.com/users/felipeolimadev/projects/1")
    for i, r in rows:
        print("#%s %s %s | %s/%s | %s%s" % (i["number"], r["kind"], r["status"], r["repo"], r["branch"], r["session"], " | STALE" if stale(r) else ""))
        print("  " + r["task"] + " | " + r["updated"])
        print("  paths=" + ", ".join(r["paths"]) + " resources=" + ", ".join(r["resources"]))
        print("  " + r.get("note", "") + "\n  " + i["html_url"])
    overlaps = []
    claims = active(rows)
    for pos, (i, r) in enumerate(claims):
        for j, q in claims[pos+1:]:
            if conflicts(r, q):
                overlaps.append((i["number"], j["number"]))
    print("%d open records; %d overlapping pairs" % (len(rows), len(overlaps)))
    for i,j in overlaps:
        print("CONFLICT #%s / #%s (stop overlapping work)" % (i,j))
    if a.command == "audit" and overlaps:
        raise ValueError("Overlapping claims detected")

def change(a):
    require_private()
    kind = "request" if a.command == "ack" else "claim"
    i, r = owned(a.issue, a.session, kind)
    if a.command == "update":
        r["status"] = a.state
        if a.base_current:
            r["base"] = head(r["repo"], r["branch"])
    elif a.command == "handoff":
        r["status"] = "handoff"
        r["recipient"] = a.recipient
    else:
        r["status"] = "acknowledged" if kind == "request" else ("completed" if a.command == "complete" else "released")
    r["note"] = a.note
    patch(i, r, close=a.command in {"complete","release","ack"})
    api(ROOT + "/" + str(i["number"]) + "/comments", "POST", {
        "body": "Checkpoint " + r["updated"] + " | " + r["session"] + " | " + r["status"] +
                "\n\nBase: " + r["base"] + "\n\n" + r["note"]})
    print(i["html_url"])

def main(argv=None):
    p = argparse.ArgumentParser(description=__doc__)
    sub = p.add_subparsers(dest="command", required=True)
    for cmd in ("status", "audit"):
        sub.add_parser(cmd)
    for cmd in ("claim", "request"):
        q = sub.add_parser(cmd)
        q.add_argument("--repo", required=True)
        q.add_argument("--branch", required=True)
        q.add_argument("--session", required=True, help="Stable unique agent-session ID, not a secret")
        q.add_argument("--task", required=True)
        q.add_argument("--path", action="append", default=[])
        q.add_argument("--resource", action="append", default=[])
        q.add_argument("--note", required=True)
        if cmd == "claim":
            q.add_argument("--request", type=int)
    for cmd in ("check", "update", "handoff", "complete", "release", "ack"):
        q = sub.add_parser(cmd)
        q.add_argument("--issue", required=True, type=int)
        q.add_argument("--session", required=True)
        if cmd != "check":
            q.add_argument("--note", required=True)
        if cmd == "update":
            q.add_argument("--state", choices=sorted(STATES), default="active")
            q.add_argument("--base-current", action="store_true", help="Only after reviewing/reconciling remote changes")
        if cmd == "handoff":
            q.add_argument("--recipient", required=True)
    a = p.parse_args(argv)
    try:
        if a.command in ("status", "audit"):
            display(a)
        elif a.command in ("claim","request"):
            create(a, a.command)
        elif a.command == "check":
            check(a)
        else:
            change(a)
    except (RuntimeError, ValueError, KeyError, TypeError, OSError) as e:
        print("STOP: " + str(e), file=sys.stderr)
        return 1
    return 0

if __name__ == "__main__":
    sys.exit(main())
