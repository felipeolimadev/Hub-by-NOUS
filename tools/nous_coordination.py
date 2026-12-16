#!/usr/bin/env python3
"""Official NOUS issue registry. Python 3.9+ and authenticated gh required.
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
STATES = {"active", "validation", "blocked", "paused", "handoff"}
MARKER = "NOUS-COORDINATION-V1"
LEASE_SECONDS = 15 * 60
# V1 active records get at most one final grace period; old clients cannot extend it.
LEGACY_CUTOFF = dt.datetime.fromisoformat("2026-12-16T16:55:00+00:00")

def utcnow():
    return dt.datetime.now(dt.timezone.utc).replace(microsecond=0)

def now():
    return utcnow().isoformat()

def timestamp(value):
    parsed = dt.datetime.fromisoformat(value)
    if parsed.tzinfo is None:
        raise ValueError("Coordination timestamps require a UTC offset")
    return parsed

def lease_end(r):
    if r["kind"] != "claim" or r["status"] != "active":
        return None
    if r["schema"] == 1:
        return min(timestamp(r["updated"]) + dt.timedelta(seconds=LEASE_SECONDS), LEGACY_CUTOFF)
    return timestamp(r["lease_until"])

def live(r, at=None):
    end = lease_end(r)
    return end is not None and (at if at is not None else utcnow()) < end

def start_lease(r):
    r["schema"] = 2
    r["lease_until"] = (utcnow() + dt.timedelta(seconds=LEASE_SECONDS)).isoformat()

def lease_label(issue, r):
    if issue["state"] != "open" or r["kind"] != "claim":
        return "—"
    end = lease_end(r)
    if end is None:
        return "Livre (checkpoint)"
    return ("Ativa até " if live(r) else "Expirada em ") + end.isoformat()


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
    if r.get("schema") not in {1, 2} or r.get("kind") not in {"claim", "request"}:
        raise ValueError("Unsupported coordination schema")
    repo_name(r["repo"])
    if not isinstance(r["paths"], list) or not isinstance(r["resources"], list):
        raise ValueError("Invalid scope")
    for p in r["paths"]:
        path_name(p)
    for k in ("branch", "task", "session", "status", "updated"):
        if not isinstance(r[k], str) or not r[k]:
            raise ValueError("Missing " + k)
    updated = timestamp(r["updated"])
    if r["schema"] == 2 and r["kind"] == "claim":
        if r["status"] == "active":
            end = timestamp(r["lease_until"])
            if end > updated + dt.timedelta(seconds=LEASE_SECONDS):
                raise ValueError("Invalid lease duration")
        elif r.get("lease_until") is not None:
            raise ValueError("Inactive claim cannot hold a lease")
    if r["kind"] == "claim" and (not r["paths"] and not r["resources"]):
        raise ValueError("Empty claim")
    if issue["state"] == "open" and r["kind"] == "claim" and r["status"] not in STATES:
        raise ValueError("Invalid open claim state")
    if issue["state"] == "open" and r["kind"] == "request" and r["status"] != "requested":
        raise ValueError("Invalid open request state")
    return r

def require_registry():
    # Public Hub authorized by the owner on 2026-12-16. Visibility is no longer
    # the trust boundary; authenticate against the canonical writable registry.
    info = api("repos/" + HUB)
    if (info.get("full_name", "").casefold() != HUB.casefold()
            or info.get("visibility") not in {"public", "private"}
            or info.get("has_issues") is not True
            or info.get("archived") is not False or info.get("disabled") is not False
            or info.get("permissions", {}).get("push") is not True):
        raise ValueError("Canonical coordination registry unavailable or not writable; stop")

def require_trusted_issue(issue):
    # All current agent records are created using the owner's authenticated
    # account. Public contributions/comments do not grant reservation authority.
    if ((issue.get("user") or {}).get("login", "").casefold() != OWNER.casefold()
            or issue.get("author_association") != "OWNER"):
        raise ValueError("Untrusted coordination record author; stop and ask owner")

def records(state="open"):
    require_registry()
    pages = api(ROOT + "?state=" + state + "&labels=" + LABEL + "&per_page=100", paginate=True)
    result = []
    for page in pages:
        for issue in page:
            if "pull_request" not in issue:
                require_trusted_issue(issue)
                result.append((issue, decode(issue)))
    return sorted(result, key=lambda x: x[0]["number"])

# Projects is an eventually consistent presentation, never a lock database.
PROJECT = 1
PRODUCTS = dict(zip(REPOS, ("Hub", "Design System", "Folio", "Orbit", "Lens",
                            "Updates", "Build Infrastructure", "Components (legado)")))
STAGE = {"requested": "Solicitado", "active": "Em execução", "validation": "Em validação",
         "blocked": "Bloqueado", "paused": "Pausado", "handoff": "Handoff",
         "completed": "Concluído", "released": "Liberado", "acknowledged": "Confirmado",
         "conflict": "Conflito"}

def graphql(query, variables):
    response = api("graphql", "POST", {"query": query, "variables": variables})
    if response.get("errors"):
        raise RuntimeError("Project GraphQL: " + str(response["errors"]))
    return response["data"]

PROJECT_QUERY = """query($owner:String!,$number:Int!,$issue:ID!){
 user(login:$owner){projectV2(number:$number){id public closed
 fields(first:100){nodes{... on ProjectV2Field{id name dataType}
 ... on ProjectV2SingleSelectField{id name options{id name}}}
 pageInfo{hasNextPage}}}}
 node(id:$issue){... on Issue{state projectItems(first:100,includeArchived:true){
 nodes{id project{id}} pageInfo{hasNextPage}}}}
}"""

def projection(issue, r):
    # Priority remains a human-managed field; sync never overwrites it.
    return {"Status": "Done" if issue["state"] == "closed" else
            ("In Progress" if live(r) else "Todo"),
            "Etapa": STAGE[r["status"]],
            "Produto": PRODUCTS[r["repo"]], "Agente": r["session"],
            "Branch": r["branch"], "Commit base": r["base"],
            "Checkpoint": " ".join(r.get("note", "").split())[:250] or "—",
            "Reserva": lease_label(issue, r)}

def sync_issue(number):
    require_registry()
    issue = api(ROOT + "/" + str(number))
    if LABEL not in {label["name"] for label in issue["labels"]}:
        raise ValueError("Not a coordination issue")
    require_trusted_issue(issue)
    r = decode(issue)
    data = graphql(PROJECT_QUERY, {"owner": OWNER, "number": PROJECT, "issue": issue["node_id"]})
    project = data["user"]["projectV2"]
    node = data["node"]
    if not project or project["public"] or project["closed"]:
        raise ValueError("Project must exist, be private and open")
    if node["state"].lower() != issue["state"]:
        raise ValueError("Issue state changed during read; retry sync")
    if project["fields"]["pageInfo"]["hasNextPage"] or node["projectItems"]["pageInfo"]["hasNextPage"]:
        raise ValueError("Project field/item lookup incomplete; stop")
    fields = {f["name"]: f for f in project["fields"]["nodes"] if f.get("name")}
    values = projection(issue, r)
    if "Reserva" not in fields:
        values.pop("Reserva")
    # Validate every field before adding an item. Keep values typed.
    updates = []
    for name, value in values.items():
        field = fields[name]
        if "options" in field:
            options = {option["name"]: option["id"] for option in field["options"]}
            updates.append((field["id"], {"singleSelectOptionId": options[value]}))
        elif field.get("dataType") == "TEXT":
            updates.append((field["id"], {"text": value}))
        else:
            raise ValueError("Unexpected Project field type: " + name)
    matches = [x["id"] for x in node["projectItems"]["nodes"] if x["project"]["id"] == project["id"]]
    if len(matches) > 1:
        raise ValueError("Duplicate project items; do not modify")
    if matches:
        item = matches[0]
    else:
        item = graphql("""mutation($input:AddProjectV2ItemByIdInput!){
 addProjectV2ItemById(input:$input){item{id}}}""",
                       {"input": {"projectId": project["id"], "contentId": issue["node_id"]}})["addProjectV2ItemById"]["item"]["id"]
    # A single GraphQL request, explicit inputs; no interpolation of issue contents.
    names = ["v" + str(i) for i in range(len(updates))]
    args = ",".join("$" + n + ":UpdateProjectV2ItemFieldValueInput!" for n in names)
    mutations = " ".join(n + ":updateProjectV2ItemFieldValue(input:$" + n +
                         "){projectV2Item{id}}" for n in names)
    variables = {n: {"projectId": project["id"], "itemId": item, "fieldId": field, "value": value}
                 for n, (field, value) in zip(names, updates)}
    result = graphql("mutation(" + args + "){" + mutations + "}", variables)
    if any(not result.get(n) for n in names):
        raise RuntimeError("Project update incomplete; retry")
    print("Project #1 synchronized: issue #" + str(number))

def best_effort_sync(number):
    try:
        sync_issue(number)
    except (RuntimeError, ValueError, KeyError, TypeError, OSError) as e:
        print("WARNING: Issue saved; Project projection pending for #" + str(number) +
              ". Run project-sync --issue " + str(number) + " with project access. " + str(e),
              file=sys.stderr)

def sync_all(a):
    numbers = [a.issue] if a.issue else [i["number"] for i, _ in records("all")]
    failures = []
    for number in numbers:
        try:
            sync_issue(number)
        except (RuntimeError, ValueError, KeyError, TypeError, OSError) as e:
            failures.append(number)
            print("Project sync failed #" + str(number) + ": " + str(e), file=sys.stderr)
    if failures:
        raise ValueError("Pending Project items: " + ", ".join(map(str, failures)))

def active(rows):
    return [(i, r) for i, r in rows if i["state"] == "open" and live(r)]

def blockers(rows, candidate, exclude=None):
    return [(i, r) for i, r in active(rows) if i["number"] != exclude and conflicts(r, candidate)]

def stale(r):
    return r["kind"] == "claim" and r["status"] == "active" and not live(r)

def head(repo, branch):
    return api("repos/" + OWNER + "/" + repo + "/commits/" + quote(branch, safe=""))["sha"]

def owned(number, session, kind="claim"):
    i = api(ROOT + "/" + str(number))
    require_trusted_issue(i)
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
    r = {"schema": 2, "kind": kind, "repo": repo, "branch": a.branch,
            "base": head(repo, a.branch), "task": a.task, "session": a.session,
            "paths": sorted(set(path_name(p) for p in a.path)),
            "resources": sorted(set(a.resource)), "status": "active" if kind == "claim" else "requested",
            "updated": now(), "note": a.note, "request": getattr(a, "request", None)}
    if kind == "claim":
        start_lease(r)
    return r

def create(a, kind):
    require_registry()
    r = make_record(a, kind)
    if kind == "claim":
        if not r["paths"] and not r["resources"]:
            raise ValueError("Declare --path and/or --resource")
        if r["request"] is not None:
            q = api(ROOT + "/" + str(r["request"]))
            require_trusted_issue(q)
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
            best_effort_sync(issue["number"])
            raise ValueError("Concurrent reservation lost; no work authorized. " + issue["html_url"])
        if r["request"] is not None:
            api(ROOT + "/" + str(r["request"]) + "/comments", "POST", {
                "body": "Claim linked: #" + str(issue["number"]) + ". Request remains open until requester acknowledges."})
    print(issue["html_url"])
    print("Issue #%s | base %s" % (issue["number"], r["base"]))
    best_effort_sync(issue["number"])

def check(a):
    i, r = owned(a.issue, a.session)
    rows = records()
    fresh = next((record for x, record in rows if x["number"] == i["number"]), None)
    if fresh != r:
        raise ValueError("Reservation changed during read; recheck")
    if not live(r):
        raise ValueError("Lease expired or released; create a new claim after reconciling HEAD")
    b = blockers(rows, r, i["number"])
    if b:
        raise ValueError("Overlapping reservation(s): " + ", ".join("#%s" % x["number"] for x,_ in b) + "; coordinate before editing/pushing")
    if r["status"] != "active":
        raise ValueError("Reservation is not active; update to active first")
    current = head(r["repo"], r["branch"])
    print("Reservation clear: #%s | recorded base %s | current remote %s | expires %s" % (i["number"], r["base"], current, lease_end(r).isoformat()))
    if current != r["base"]:
        raise ValueError("HEAD changed; inspect/reconcile without force, then update --base-current")
    if stale(r):
        raise ValueError("Lease expired; create a new claim after reconciling HEAD")

def display(a):
    rows = records()
    print("Dashboard: https://github.com/users/felipeolimadev/projects/1")
    for i, r in rows:
        print("#%s %s %s | %s/%s | %s%s" % (i["number"], r["kind"], r["status"], r["repo"], r["branch"], r["session"], " | STALE" if stale(r) else ""))
        print("  " + r["task"] + " | " + r["updated"])
        print("  paths=" + ", ".join(r["paths"]) + " resources=" + ", ".join(r["resources"]))
        print("  Lease: " + lease_label(i, r))
        print("  " + r.get("note", "") + "\n  " + i["html_url"])
    overlaps = []
    claims = active(rows)
    for pos, (i, r) in enumerate(claims):
        for j, q in claims[pos+1:]:
            if conflicts(r, q):
                overlaps.append((i["number"], j["number"]))
    print("%d open records; %d live leases; %d overlapping pairs" % (len(rows), len(claims), len(overlaps)))
    for i,j in overlaps:
        print("CONFLICT #%s / #%s (stop overlapping work)" % (i,j))
    if a.command == "audit" and overlaps:
        raise ValueError("Overlapping claims detected")

def change(a):
    require_registry()
    kind = "request" if a.command == "ack" else "claim"
    i, r = owned(a.issue, a.session, kind)
    if a.command in {"renew", "update"} and (a.command == "renew" or a.state == "active"):
        # A released/expired claim cannot be resurrected, even by its original owner.
        rows = records()
        fresh = next((q for x, q in rows if x["number"] == i["number"]), None)
        if fresh != r or not live(r):
            raise ValueError("Lease expired, changed or released; create a new claim")
        if blockers(rows, r, i["number"]):
            raise ValueError("Conflicting live lease; reconcile before renewing")
        current = head(r["repo"], r["branch"])
        if current != r["base"]:
            if a.command != "update" or not a.base_current:
                raise ValueError("HEAD changed; reconcile before update --base-current")
            r["base"] = current
        start_lease(r)
    elif a.command == "update":
        r["status"] = a.state
        if a.base_current:
            r["base"] = head(r["repo"], r["branch"])
    elif a.command == "handoff":
        r["status"] = "handoff"
        r["recipient"] = a.recipient
    else:
        r["status"] = "acknowledged" if kind == "request" else ("completed" if a.command == "complete" else "released")
    if r["kind"] == "claim" and r["status"] != "active":
        r["schema"] = 2
        r["lease_until"] = None
    r["note"] = a.note
    patch(i, r, close=a.command in {"complete","release","ack"})
    api(ROOT + "/" + str(i["number"]) + "/comments", "POST", {
        "body": "Checkpoint " + r["updated"] + " | " + r["session"] + " | " + r["status"] +
                "\n\nBase: " + r["base"] + "\n\n" + r["note"]})
    print(i["html_url"])
    best_effort_sync(i["number"])

def transfer(a):
    require_registry()
    i = api(ROOT + "/" + str(a.issue))
    require_trusted_issue(i)
    r = decode(i)
    if i["state"] != "open" or r["kind"] != "claim":
        raise ValueError("Transfer requires an open claim")
    if not a.owner_approved or not a.note.strip() or not a.recipient.strip():
        raise ValueError("Transfer requires explicit owner authorization and reason")
    # Record the old checkpoint verbatim in the history, never close someone else's issue.
    api(ROOT + "/" + str(a.issue) + "/comments", "POST", {
        "body": "Owner-authorized transfer to " + a.recipient + "\n\nPrevious checkpoint: " + r.get("note", "")})
    fresh = api(ROOT + "/" + str(a.issue))
    require_trusted_issue(fresh)
    if fresh["state"] != "open" or decode(fresh) != r:
        raise ValueError("Claim changed during transfer; reconcile before retrying")
    r.update(schema=2, status="handoff", lease_until=None, recipient=a.recipient, note=a.note)
    patch(fresh, r)
    best_effort_sync(a.issue)
    print("Handoff recorded; recipient must claim fresh scope at current HEAD.")

def main(argv=None):
    p = argparse.ArgumentParser(description=__doc__)
    sub = p.add_subparsers(dest="command", required=True)
    for cmd in ("status", "audit"):
        sub.add_parser(cmd)
    sync = sub.add_parser("project-sync", help="Reconcile one or all coordination issues into Project #1")
    sync.add_argument("--issue", type=int)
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
    for cmd in ("check", "renew", "update", "handoff", "complete", "release", "ack"):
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
    q = sub.add_parser("transfer", help="Explicit owner-authorized handoff; never grants a new lease")
    q.add_argument("--issue", required=True, type=int)
    q.add_argument("--recipient", required=True)
    q.add_argument("--owner-approved", action="store_true", required=True)
    q.add_argument("--note", required=True)
    a = p.parse_args(argv)
    try:
        if a.command in ("status", "audit"):
            display(a)
        elif a.command in ("claim","request"):
            create(a, a.command)
        elif a.command == "check":
            check(a)
        elif a.command == "transfer":
            transfer(a)
        elif a.command == "project-sync":
            sync_all(a)
        else:
            change(a)
    except (RuntimeError, ValueError, KeyError, TypeError, OSError) as e:
        print("STOP: " + str(e), file=sys.stderr)
        return 1
    return 0

if __name__ == "__main__":
    sys.exit(main())
