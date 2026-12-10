#!/usr/bin/env bash
set -euo pipefail
app="${1:?app name required}"
apk="${2:?APK required}"
[[ "$GITHUB_REF" == refs/heads/main ]] || { echo "::error::CI releases require main"; exit 1; }
[[ "$(gh repo view "$GITHUB_REPOSITORY" --json isPrivate --jq .isPrivate)" == true ]] || { echo "::error::Refusing CI release in a non-private repository"; exit 1; }
test -s "$apk"
sha="$(git rev-parse HEAD)"
tag="ci-$GITHUB_RUN_NUMBER-$GITHUB_RUN_ATTEMPT"
out="$(mktemp -d "$RUNNER_TEMP/nous-release.XXXXXX")"
trap 'rm -rf -- "$out"' EXIT
cp -- "$apk" "$out/$app.apk"
apksigner="$(find "$ANDROID_HOME/build-tools" -name apksigner -type f | sort -V | tail -1)"
test -n "$apksigner"
"$apksigner" verify --verbose --print-certs "$out/$app.apk" > "$out/signing.txt"
(cd "$out" && sha256sum "$app.apk" > SHA256SUMS.txt)
export RELEASE_SHA="$sha" RELEASE_APP="$app" RELEASE_OUT="$out"
export NOUS_VALIDATION_PROFILE="${NOUS_VALIDATION_PROFILE:-validated}"
python3 - <<'PY'
import json, os, pathlib
out = pathlib.Path(os.environ["RELEASE_OUT"])
lock = pathlib.Path("gradle/nous-design-system.lock.json")
info = {"app": os.environ["RELEASE_APP"], "commit": os.environ["RELEASE_SHA"], "run_id": os.environ["GITHUB_RUN_ID"], "run_number": os.environ["GITHUB_RUN_NUMBER"], "run_attempt": os.environ["GITHUB_RUN_ATTEMPT"], "design_system": json.loads(lock.read_text()) if lock.is_file() else None, "variant": "debug", "validation": "APK signature verified; unit tests and lint pending or not run" if os.environ["NOUS_VALIDATION_PROFILE"] == "fast" else "configured CI gates passed", "profile": os.environ["NOUS_VALIDATION_PROFILE"]}
(out / "build-info.json").write_text(json.dumps(info, indent=2) + "\n")
PY
if [[ "$NOUS_VALIDATION_PROFILE" == fast ]]; then validation="APK built and signature verified; unit tests and lint pending or not run"; else validation="configured build, unit tests and lint passed"; fi
aapt="$(dirname "$apksigner")/aapt"
"$aapt" dump badging "$out/$app.apk" > "$out/badging.txt"
python3 - "$out" "$app" <<'PY'
import hashlib, json, os, pathlib, re, sys
out, app = pathlib.Path(sys.argv[1]), sys.argv[2]
badging = (out / "badging.txt").read_text()
m = re.search(r"^package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'", badging, re.M)
sdk = re.search(r"^sdkVersion:'(\d+)'", badging, re.M)
assert m and sdk, "Missing APK manifest metadata"
pkg, code, name = m.groups()
assert pkg == "com.nous.hub"
assert int(code) == int(os.environ["GITHUB_RUN_NUMBER"])*1000 + int(os.environ["GITHUB_RUN_ATTEMPT"])
report = (out / "signing.txt").read_text()
counts = re.findall(r"(?im)^\s*Number of signers:\s*(\d+)\s*$", report)
digests = re.findall(r"(?im)^\s*(?:V[1234](?:\.\d+)?\s+)?Signer(?:\s+#\d+)?\s*:?\s*certificate SHA-?256 digest:\s*([0-9a-f: ]+)\s*$", report)
cert = sorted({re.sub(r"[: ]", "", d).lower() for d in digests})
assert counts and set(counts) == {"1"} and cert == ["ef38920d1edc0ac610bc25a12f5acda280dcf36fcc94f7255268f8ab1283f587"], "Unexpected unified signing certificate"
apk = out / (app+".apk")
with apk.open("rb") as f: digest = hashlib.file_digest(f, "sha256").hexdigest()
data = dict(schemaVersion=1, appName=app, packageName=pkg, versionCode=int(code), versionName=name, minSdk=int(sdk[1]), apkName=apk.name, sha256=digest, signingSha256=cert[0], channel="ci")
(out / "update.json").write_text(json.dumps(data, indent=2)+"\n")
PY
printf "Automated debug prerelease; %s.\n\nSource: %s\n\nWorkflow: %s/%s/actions/runs/%s\n\nSee build-info.json, signing.txt and SHA256SUMS.txt. Not a stable or device-approved release.\n" "$validation" "$sha" "$GITHUB_SERVER_URL" "$GITHUB_REPOSITORY" "$GITHUB_RUN_ID" > "$out/notes.md"
gh release create "$tag" --repo "$GITHUB_REPOSITORY" --target "$sha" --draft --prerelease --latest=false --title "$app — Build $GITHUB_RUN_NUMBER.$GITHUB_RUN_ATTEMPT" --notes-file "$out/notes.md"
gh release upload "$tag" "$out/$app.apk" "$out/SHA256SUMS.txt" "$out/build-info.json" "$out/signing.txt" "$out/update.json" --repo "$GITHUB_REPOSITORY"
gh release edit "$tag" --repo "$GITHUB_REPOSITORY" --draft=false --prerelease --latest=false
