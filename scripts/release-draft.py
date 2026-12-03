"""Create a draft pre-release from an APK that a successful distribution run already built and
that was tested on a device. Nothing is rebuilt; nothing is published (drafts are private).

Checks, failing closed: the run is a successful android.yml run whose distribute job passed; the
artifact belongs to that run; SHA-256, embedded provenance (commit, run id) and the signing
certificate match; the APK is not debuggable; release notes exist; the tag is unused.
"""
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile

run_id = os.environ["RUN_ID"].strip()
tag = os.environ["TAG"].strip()
repo = os.environ["GITHUB_REPOSITORY"]
tools = Path(os.environ["ANDROID_HOME"]) / "build-tools/34.0.0"


def fail(message: str) -> None:
    print(f"::error::{message}")
    sys.exit(1)


def gh(*args: str) -> str:
    return subprocess.check_output(["gh", *args], text=True)


if not re.fullmatch(r"\d{6,15}", run_id):
    fail("run_id must be a numeric workflow run id")
if not re.fullmatch(r"v\d+\.\d+\.\d+(-(alpha|beta|rc)\.\d+)?", tag):
    fail("tag must look like v1.0.0-alpha.1")
notes = Path(f"docs/release/notes/{tag}.md")
if not notes.is_file():
    fail(f"missing release notes {notes}")
if subprocess.run(["gh", "release", "view", tag, "-R", repo], capture_output=True).returncode == 0:
    fail(f"release {tag} already exists")

run = json.loads(gh("api", f"repos/{repo}/actions/runs/{run_id}"))
if run["path"].split("@")[0] != ".github/workflows/android.yml" or run["conclusion"] != "success":
    fail("the run must be a successful android.yml run")
jobs = json.loads(gh("api", f"repos/{repo}/actions/runs/{run_id}/jobs"))["jobs"]
if not any(job["name"] == "distribute" and job["conclusion"] == "success" for job in jobs):
    fail("the run's distribute job did not succeed")
commit = run["head_sha"]
artifacts = json.loads(gh("api", f"repos/{repo}/actions/runs/{run_id}/artifacts"))["artifacts"]
names = [a["name"] for a in artifacts if re.fullmatch(rf"HyprDroid-debug-\d+-run{run_id}-attempt\d+", a["name"]) and not a["expired"]]
if len(names) != 1:
    fail(f"expected one unexpired distribution artifact, found {names}")

work = Path(tempfile.mkdtemp())
gh("run", "download", run_id, "-R", repo, "-n", names[0], "-D", str(work))
apks = list(work.glob("*.apk"))
if len(apks) != 1:
    fail("the artifact must contain exactly one APK")
apk = apks[0]
metadata = json.loads(apk.with_suffix(".json").read_text())
digest = hashlib.sha256(apk.read_bytes()).hexdigest()
if apk.with_suffix(".sha256").read_text().split()[0] != digest or metadata["apkSha256"] != digest:
    fail("APK SHA-256 does not match the recorded checksum")
if metadata["versionName"] != tag[1:]:
    fail(f"APK versionName {metadata['versionName']} does not match {tag}")
if metadata["commit"] != commit or str(metadata["runId"]) != run_id or metadata["distribution"] is not True:
    fail(f"embedded provenance does not match run {run_id} at {commit}")
certs = subprocess.check_output([str(tools / "apksigner"), "verify", "--print-certs", str(apk)], text=True)
signers = re.findall(r"Signer #\d+ certificate SHA-256 digest: ([0-9a-f]+)", certs)
if signers != [Path("config/debug-signing-cert.sha256").read_text().strip()]:
    fail("APK is not signed with the persistent HyprDroid key")
badging = subprocess.check_output([str(tools / "aapt"), "dump", "badging", str(apk)], text=True)
if "package: name='dev.hyprdroid.launcher'" not in badging:
    fail("unexpected applicationId")
if "application-debuggable" in badging:
    fail("debuggable APKs are never published: build a non-debuggable release first")

public = work / f"HyprDroid-{tag}.apk"
apk.rename(public)
(work / f"HyprDroid-{tag}.apk.sha256").write_text(f"{digest}  {public.name}\n")
gh("release", "create", tag, "-R", repo, "--draft", "--prerelease", "--target", commit,
   "--title", f"HyprDroid {tag}", "--notes-file", str(notes),
   str(public), str(work / f"HyprDroid-{tag}.apk.sha256"))
print(f"Draft {tag} created from run {run_id} (versionCode {metadata['versionCode']}, {commit}); publish it manually.")
