"""Run a Claude Code login case and independently verify each generated project."""

import argparse
from contextlib import contextmanager
import json
import os
from pathlib import Path
import stat
import subprocess
import sys
import tempfile
from xml.etree import ElementTree

from verify import CASE_GROUP_IDS, DEFAULT_CASE, ROOT, verify_project


def check_generation(report: Path, case: str, exit_code: int) -> None:
    data = json.loads(report.read_text(encoding="utf-8"))
    case_result, = data["cases"]
    run, = case_result["arms"]["with"]
    print(
        f"{case} score: {run['score']:.2f}; turns: {run['turns']}; "
        f"elapsed: {run['durationSeconds']}s",
        flush=True,
    )
    if data["schemaVersion"] != 1 or case_result["name"] != case:
        raise ValueError("Unexpected Claude Code report format or case")
    if run["error"] or run.get("aborted"):
        raise ValueError(f"Claude Code run did not finish normally: {run['error'] or run['aborted']}")
    if exit_code or data["partial"] or run.get("skippedPaidGraders") or run["score"] != 1:
        raise ValueError(f"Incomplete generation or failed grader (CLI exit {exit_code})")
    return run


@contextmanager
def retained_workspace(temp_dir: Path):
    sandbox, = temp_dir.glob("claude-eval-*")
    mode_changes = []
    try:
        # A retained sealed workspace can have its access mode set to zero.
        for directory in (sandbox, sandbox / "sealed"):
            if directory.is_symlink():
                raise ValueError(f"Unexpected symlink in workspace: {directory}")
            if directory.is_dir():
                mode = stat.S_IMODE(directory.stat().st_mode)
                if mode & 0o500 != 0o500:
                    directory.chmod(mode | 0o500)
                    mode_changes.append((directory, mode))
        for work_dir in (sandbox / "sealed/home/cwd", sandbox / "home/cwd"):
            if work_dir.is_dir():
                yield work_dir
                return
        raise ValueError(f"Retained workspace was not found in {sandbox}")
    finally:
        for directory, mode in reversed(mode_changes):
            directory.chmod(mode)


def verify_workspace(temp_dir: Path, offline: bool, case: str) -> None:
    with retained_workspace(temp_dir) as work_dir:
        verify_project(work_dir / "shop", offline, case)


def run_once(args, output: Path) -> bool:
    # A short private path fits the sandbox's Unix socket names.
    temp_dir = Path(tempfile.mkdtemp(prefix="fd-", dir=Path.home()))
    env = dict(os.environ, TMPDIR=str(temp_dir), CLAUDE_CODE_TMPDIR=str(temp_dir))
    command = [
        "claude", "plugin", "eval", ".", "--case", args.case, "--ablation", "none",
        "--runs", "1", "--threshold", "1", "--keep-temp", "--no-publish",
        "--trust-plugin", "--output-dir", str(output),
        "--allow-tools", "Bash", "Edit", "Write", f"WebFetch(domain:{args.maven_host})",
    ]
    if args.model:
        command.extend(["--model", args.model])
    if args.scaffold:
        command.append("--scaffold")
    status = subprocess.run(command, cwd=ROOT, env=env, check=False).returncode
    print(f"Run reports: {output}\nRetained sandbox directory: {temp_dir}", flush=True)
    generation_ok = True
    try:
        check_generation(output / "aggregate-result.json", args.case, status)
    except (OSError, ValueError, KeyError, TypeError) as error:
        print(f"Generation failed: {error}", file=sys.stderr, flush=True)
        generation_ok = False

    try:
        verify_workspace(temp_dir, args.offline, args.case)
    except (OSError, ValueError, ElementTree.ParseError, subprocess.CalledProcessError) as error:
        print(f"Independent login verification failed: {error}", file=sys.stderr, flush=True)
        return False
    return generation_ok


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--case", choices=CASE_GROUP_IDS, default=DEFAULT_CASE)
    parser.add_argument("--runs", type=int, default=1, help="number of fresh sessions")
    parser.add_argument("--model", help="Claude Code model override")
    parser.add_argument("--maven-host", default="repo.maven.apache.org", help="Maven repository host")
    parser.add_argument("--offline", action="store_true", help="run the independent verifier offline")
    parser.add_argument("--scaffold", action="store_true", help="allow a trusted eval scaffold script")
    args = parser.parse_args()
    if args.runs < 1:
        parser.error("--runs must be positive")

    results = ROOT / "evals/results"
    results.mkdir(exist_ok=True)
    output = Path(tempfile.mkdtemp(prefix=f"{args.case}-", dir=results))
    passed = 0
    for number in range(1, args.runs + 1):
        print(f"{args.case} run {number}/{args.runs}", flush=True)
        try:
            passed += run_once(args, output / f"run-{number}")
        except OSError as error:
            print(f"Could not start the case: {error}", file=sys.stderr)
            return 1
    print(f"{args.case}: {passed}/{args.runs} complete passes")
    return int(passed != args.runs)


if __name__ == "__main__":
    raise SystemExit(main())
