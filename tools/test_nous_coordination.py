import unittest
import datetime as dt
from types import SimpleNamespace
import nous_coordination as n
from unittest.mock import patch
def claim(repo="Design-System-NOUS", branch="main", paths=("app/ui",), resources=()):
    r = dict(schema=2,kind="claim",repo=repo,branch=branch,base="a"*40,
        paths=list(paths),resources=list(resources),session="agent-1",task="test",status="active",updated=n.now(),note="checkpoint")
    n.start_lease(r)
    return r
def issue(r,number=1,state="open"):
    return dict(number=number,state=state,body=n.body(r),html_url="https://example.invalid/issue", user={"login":n.OWNER},author_association="OWNER")
class Protocol(unittest.TestCase):
    def test_prefix(self):
        self.assertTrue(n.conflicts(claim(),claim(paths=("app/ui/File.kt",))))
        self.assertFalse(n.conflicts(claim(),claim(paths=("app/uikit",))))
        self.assertTrue(n.conflicts(claim(paths=(".",)),claim(paths=("other",))))
    def test_different_repo_branch(self):
        self.assertFalse(n.conflicts(claim(),claim(branch="other")))
        self.assertFalse(n.conflicts(claim(),claim(repo="Folio-by-NOUS")))
    def test_shared_resource(self):
        self.assertTrue(n.conflicts(claim(resources=("maven:ds",)),claim(repo="Folio-by-NOUS",resources=("maven:ds",))))
    def test_paths(self):
        for bad in ("", "/app", "app/../secret","app/*","app//ui","a\\b"):
            with self.assertRaises(ValueError): n.path_name(bad)
    def test_roundtrip(self):
        r=claim(); self.assertEqual(r,n.decode(issue(r)))
    def test_invalid_record(self):
        with self.assertRaises(ValueError): n.decode(dict(number=1,body="bad",state="open"))
    def test_inactive_checkpoints_do_not_reserve(self):
        for state in ("validation", "blocked", "paused", "handoff"):
            a=claim(); a.update(status=state,lease_until=None)
            self.assertEqual([],n.blockers([(issue(a),a)],claim()))
    def test_expiration_boundary_and_legacy(self):
        r=claim(); end=n.lease_end(r)
        self.assertTrue(n.live(r,end-dt.timedelta(seconds=1)))
        self.assertFalse(n.live(r,end))
        with patch.object(n,"utcnow",return_value=end):
            self.assertEqual([],n.blockers([(issue(r),r)],claim()))
        r.update(schema=1,updated="2026-12-16T00:00:00+00:00")
        r.pop("lease_until")
        self.assertFalse(n.live(r,n.LEGACY_CUTOFF))
    def test_expired_check_denied(self):
        r=claim()
        with patch.object(n,"utcnow",return_value=n.lease_end(r)), patch.object(n,"owned",return_value=(issue(r),r)), patch.object(n,"records",return_value=[(issue(r),r)]):
            self.assertEqual(1,n.main(["check","--issue","1","--session","agent-1"]))
    def test_no_resurrection(self):
        for state in ("active","validation","paused","handoff","blocked"):
            r=claim()
            if state!="active": r.update(status=state,lease_until=None)
            else: r["lease_until"]=(n.utcnow()-dt.timedelta(seconds=1)).isoformat()
            with patch.object(n,"require_registry"), patch.object(n,"owned",return_value=(issue(r),r)), patch.object(n,"records",return_value=[(issue(r),r)]), patch.object(n,"patch") as write:
                for cmd in ("renew","update"):
                    args=[cmd,"--issue","1","--session","agent-1","--note","test"]
                    if cmd=="update": args+=["--state","active"]
                    self.assertEqual(1,n.main(args))
                write.assert_not_called()
    def test_renew_and_release(self):
        r=claim(); i=issue(r)
        with patch.object(n,"require_registry"), patch.object(n,"owned",return_value=(i,r)), patch.object(n,"records",return_value=[(i,r)]), patch.object(n,"head",return_value=r["base"]), patch.object(n,"patch") as write, patch.object(n,"api"), patch.object(n,"best_effort_sync"):
            n.change(SimpleNamespace(command="renew",issue=1,session="agent-1",note="progress"))
            self.assertTrue(n.live(r))
            n.change(SimpleNamespace(command="update",issue=1,session="agent-1",note="waiting CI",state="validation",base_current=False))
            self.assertIsNone(r["lease_until"])
            self.assertFalse(n.live(r))
    def test_transfer_records_handoff(self):
        r=claim(); i=issue(r)
        with patch.object(n,"require_registry"), patch.object(n,"api",side_effect=[i,None,i]), patch.object(n,"patch") as write, patch.object(n,"best_effort_sync"):
            n.transfer(SimpleNamespace(issue=1,recipient="agent-2",owner_approved=True,note="Felipe directed transfer"))
            passed=write.call_args.args[1]
            self.assertEqual("handoff",passed["status"])
            self.assertFalse(n.live(passed))
            self.assertEqual("agent-1",passed["session"])
    def test_invalid_lease_rejected(self):
        r=claim(); r["lease_until"]=(n.utcnow()+dt.timedelta(hours=2)).isoformat()
        with self.assertRaises(ValueError): n.decode(issue(r))
    def test_request_not_lock(self):
        r=claim();r.update(kind="request",status="requested")
        self.assertEqual([],n.blockers([(issue(r),r)],claim()))
    def registry(self, visibility="public", **overrides):
        result = dict(full_name=n.HUB, visibility=visibility, has_issues=True,
                      archived=False, disabled=False, permissions={"push":True})
        result.update(overrides)
        return result
    def test_authorized_registry_visibility(self):
        for visibility in ("public", "private"):
            with patch.object(n, "api", return_value=self.registry(visibility)):
                n.require_registry()
    def test_registry_fail_closed(self):
        for info in (self.registry(full_name="other/Hub-by-NOUS"),
                     self.registry(permissions={"push":False}),
                     self.registry(has_issues=False), self.registry(archived=True),
                     self.registry(disabled=True), self.registry(visibility="unknown")):
            with patch.object(n, "api", return_value=info):
                with self.assertRaises(ValueError): n.require_registry()
    def test_public_record_author(self):
        r=issue(claim())
        n.require_trusted_issue(r)
        for association in ("NONE", "CONTRIBUTOR", "COLLABORATOR"):
            with self.assertRaises(ValueError):
                n.require_trusted_issue(dict(r,user={"login":"external"},author_association=association))
    def test_external_record_rejected_in_owned(self):
        r=issue(claim())
        r.update(user={"login":"external"},author_association="NONE")
        with patch.object(n,"api",return_value=r):
            with self.assertRaises(ValueError): n.owned(1,"agent-1")
    def test_owner(self):
        with patch.object(n,"api",return_value=issue(claim())):
            with self.assertRaises(ValueError): n.owned(1,"other-agent")
    def test_conflict_audit(self):
        a=claim(); b=claim()
        with patch.object(n,"records",return_value=[(issue(a,1),a),(issue(b,2),b)]):
            self.assertEqual(1,n.main(["audit"]))
    def test_head_moved(self):
        r=claim()
        with patch.object(n,"owned",return_value=(issue(r),r)), patch.object(n,"records",return_value=[(issue(r),r)]), patch.object(n,"head",return_value="b"*40):
            self.assertEqual(1,n.main(["check","--issue","1","--session","agent-1"]))
class ProjectProjection(unittest.TestCase):
    def test_active_and_closed(self):
        r=claim()
        self.assertEqual(n.projection(issue(r),r)["Status"],"In Progress")
        self.assertEqual(n.projection(issue(r),r)["Produto"],"Design System")
        r["status"]="completed"
        out=n.projection(issue(r,state="closed"),r)
        self.assertEqual(out["Status"],"Done")
        self.assertEqual(out["Etapa"],"Concluído")
        self.assertNotIn("Prioridade",out)
    def test_request_and_validation(self):
        r=claim();r.update(kind="request",status="requested")
        self.assertEqual(n.projection(issue(r),r)["Status"],"Todo")
        r.update(kind="claim",status="validation")
        self.assertEqual(n.projection(issue(r),r)["Etapa"],"Em validação")
        self.assertIn("validation",n.STATES)
    def test_projection_warning_not_fatal(self):
        with patch.object(n,"sync_issue",side_effect=RuntimeError("no access")):
            n.best_effort_sync(1)
    def test_checkpoint_truncated_not_full_body(self):
        r=claim();r["note"]="x"*400
        self.assertEqual(len(n.projection(issue(r),r)["Checkpoint"]),250)
if __name__=="__main__": unittest.main()
