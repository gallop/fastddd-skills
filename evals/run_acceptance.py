"""Run the FastDDD plugin acceptance workflow on one candidate snapshot."""

from __future__ import annotations

import argparse
import difflib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile
from xml.etree import ElementTree


EVALS = Path(__file__).resolve().parent
sys.path.insert(0, str(EVALS / 'create-project-login'))
from run import check_generation, retained_workspace
from verify import ROOT, TEST_SOURCE, copy_project_sources, verify_project


LOGIN = 'create-project-login'
CANCEL = 'cancel-order-item'
REVIEW = 'review-order-item-change'
CANCEL_TESTS = {
    'com.example.shop.security.OrderItemCancellationTest': (
        EVALS / CANCEL / 'OrderItemCancellationTest.java',
        {
            'userWithCancelPermissionCanCancelCreatedItemAndTheDetailEndpointReadsItBack',
            'aSecondCancelSucceedsWithTheSameItem',
            'closedItemIsRejectedAndUnchanged',
            'activeItemIsRejectedAndUnchanged',
            'userWithUnrelatedPermissionIsForbiddenAndItemIsUnchanged',
            'anonymousUserIsRejectedAndItemIsUnchanged',
            'seedGrantsTheCancelPermissionToTheAdminRole',
        },
    ),
}
MAVEN_PROMPT = (
    'Use the supplied ./eval-mvn from the workspace root or ../eval-mvn from the shop project. '
    'It uses the eval workspace’s Maven settings and repository.'
)


def prepare_candidate(destination: Path) -> None:
    for name in ('.claude-plugin', 'skills'):
        shutil.copytree(ROOT / name, destination / name)
    for case in (LOGIN, CANCEL, REVIEW):
        case_dir = destination / 'evals' / case
        case_dir.mkdir(parents=True)
        text = (EVALS / case / 'case.yaml').read_text(encoding='utf-8')
        context = '\ncontext:\n  scaffold_script: scaffold.sh\nexecution:\n'
        if case != REVIEW:
            context += f'  append_system_prompt: >-\n    {MAVEN_PROMPT}\n'
        if text.count('\nexecution:\n') != 1 or '\ncontext:' in text:
            raise ValueError(f'Unexpected execution or context in {case}')
        (case_dir / 'case.yaml').write_text(text.replace('\nexecution:\n', context), encoding='utf-8')
        shutil.copy2(EVALS / 'acceptance-scaffold.sh', case_dir / 'scaffold.sh')


def prepare_maven(toolchain: Path, cache: Path | None, offline: bool) -> tuple[str, ...]:
    version = subprocess.check_output(['mvn', '--version'], text=True, encoding='utf-8')
    home = re.search(r'(?m)^Maven home: (.+)$', version)
    if not home or not re.search(r'(?m)^Java version: 21(?:\.|,)', version):
        raise ValueError('Acceptance needs Maven with JDK 21. Check mvn --version.')
    print(version.strip(), flush=True)
    distribution = Path(home.group(1).strip())
    runtime = toolchain / 'maven-runtime'
    for folder in ('bin', 'boot', 'conf', 'lib'):   # bin/m2.conf loads ${maven.conf}/logging, so conf/ must exist
        shutil.copytree(distribution / folder, runtime / folder)
    settings = toolchain / 'maven-public-settings.xml'
    settings.write_text('<settings/>\n', encoding='utf-8')
    repo = toolchain / 'maven-repository'
    if cache is None:
        repo.mkdir()
    else:
        shutil.copytree(cache, repo)
    launcher = toolchain / 'eval-mvn'
    launcher.write_text(
        '#!/usr/bin/env bash\n'
        'set -euo pipefail\n'
        'root="$(cd -- "$(dirname -- "$0")" && pwd)"\n'
        'exec "$root/maven-runtime/bin/mvn" -ntp '
        '-gs "$root/maven-public-settings.xml" -s "$root/maven-public-settings.xml" '
        '-Dmaven.repo.local="$root/maven-repository" '
        + ('-o ' if offline else '') + '"$@"\n',
        encoding='utf-8',
    )
    launcher.chmod(0o700)
    return ('-ntp', '-gs', str(settings), '-s', str(settings), '-Dmaven.repo.local=' + str(repo))


def run_case(args, candidate: Path, case: str, report: Path) -> tuple[Path, dict]:
    temp = Path(tempfile.mkdtemp(prefix='fd-', dir=Path.home()))
    env = dict(os.environ, TMPDIR=str(temp), CLAUDE_CODE_TMPDIR=str(temp))
    command = [
        'claude', 'plugin', 'eval', '.', '--case', case, '--ablation', 'none',
        '--runs', '1', '--threshold', '1', '--keep-temp', '--no-publish',
        '--trust-plugin', '--scaffold', '--output-dir', str(report),
    ]
    for option, value in (('--model', args.model), ('--judge-model', args.judge_model)):
        if value:
            command.extend([option, value])
    if case != REVIEW:
        command.extend(['--allow-tools', 'Bash', 'Edit', 'Write', 'WebFetch(domain:repo.maven.apache.org)'])
    print(f'Starting {case}; sandbox directory: {temp}', flush=True)
    status = subprocess.run(command, cwd=candidate, env=env, check=False).returncode
    result = check_generation(report / 'aggregate-result.json', case, status)
    grades = {grader['name']: grader['passed'] for grader in result['graders']}
    if not grades or not all(grades.values()):
        raise ValueError(f'{case} failed one or more graders: {grades}')
    return temp, {'case': case, 'grades': grades, 'report': str(report), 'sandbox': str(temp)}


def change_diff(before: Path, after: Path) -> str:
    paths = {file.relative_to(root) for root in (before, after) for file in root.rglob('*') if file.is_file()}
    changes = []
    for path in sorted(paths):
        old, new = before / path, after / path
        changes.extend(difflib.unified_diff(
            old.read_text(encoding='utf-8').splitlines(keepends=True) if old.is_file() else [],
            new.read_text(encoding='utf-8').splitlines(keepends=True) if new.is_file() else [],
            'a/' + path.as_posix() if old.is_file() else '/dev/null',
            'b/' + path.as_posix() if new.is_file() else '/dev/null',
        ))
    return ''.join(changes)


def prepare_review(candidate: Path, baseline: Path, changed: Path) -> str:
    diff = change_diff(baseline, changed)
    if not diff:
        raise ValueError('Cancellation produced no source changes to review')
    fixture = candidate / 'evals' / REVIEW / 'fixture'
    copy_project_sources(changed, fixture / 'shop')
    (fixture / 'change.diff').write_text(diff, encoding='utf-8')
    return diff


def verify_review(temp: Path, diff: str, changed: Path) -> None:
    with retained_workspace(temp) as workspace:
        if (workspace / 'change.diff').read_text(encoding='utf-8') != diff:
            raise ValueError('The review changed its input diff')
        if change_diff(changed, workspace / 'shop'):
            raise ValueError('The review changed its input project')


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--model', help='Claude Code model override')
    parser.add_argument('--judge-model', help='read-only review judge model override')
    parser.add_argument('--maven-repo', type=Path, help='prewarmed repository of public Maven artifacts')
    parser.add_argument('--offline', action='store_true', help='use the prewarmed repository for all Maven runs')
    args = parser.parse_args()
    if os.name != 'posix' or sys.platform != 'linux':
        parser.error('the full workflow uses a Linux or WSL2 shell sandbox')
    if args.offline and args.maven_repo is None:
        parser.error('--offline needs --maven-repo')

    results = EVALS / 'results'
    results.mkdir(exist_ok=True)
    output = Path(tempfile.mkdtemp(prefix='acceptance-', dir=results))
    candidate = output / 'candidate'
    summary = {'passed': False, 'stages': []}
    print(f'Acceptance output: {output}', flush=True)
    try:
        prepare_candidate(candidate)
        cache = args.maven_repo.resolve(strict=True) if args.maven_repo is not None else None
        maven = prepare_maven(candidate / 'evals/_toolchain', cache, args.offline)

        temp, login_stage = run_case(args, candidate, LOGIN, output / LOGIN)
        baseline = output / 'baseline-shop'
        with retained_workspace(temp) as workspace:
            copy_project_sources(workspace / 'shop', baseline)
        verify_project(baseline, args.offline, maven_options=maven, reports=output / LOGIN / 'surefire')
        login_stage['independentTests'] = 7
        summary['stages'].append(login_stage)

        fixture = candidate / 'evals' / CANCEL / 'fixture/shop'
        copy_project_sources(baseline, fixture)
        login_test = fixture / 'src/test/java/com/example/shop/security' / TEST_SOURCE.name
        login_test.parent.mkdir(parents=True)
        shutil.copy2(TEST_SOURCE, login_test)

        temp, cancel_stage = run_case(args, candidate, CANCEL, output / CANCEL)
        changed = output / 'changed-shop'
        with retained_workspace(temp) as workspace:
            copy_project_sources(workspace / 'shop', changed)
        verify_project(changed, args.offline, additional_tests=CANCEL_TESTS, maven_options=maven,
                       reports=output / CANCEL / 'surefire')
        cancel_stage['independentTests'] = 14
        summary['stages'].append(cancel_stage)

        diff = prepare_review(candidate, baseline, changed)
        temp, review_stage = run_case(args, candidate, REVIEW, output / REVIEW)
        verify_review(temp, diff, changed)
        summary['stages'].append(review_stage)
        summary['passed'] = True
    except (OSError, ValueError, KeyError, TypeError, ElementTree.ParseError, subprocess.CalledProcessError) as error:
        summary['error'] = str(error)
        print(f'Acceptance failed: {error}', file=sys.stderr, flush=True)
    finally:
        (output / 'summary.json').write_text(json.dumps(summary, indent=2) + '\n', encoding='utf-8')
    print(f'Summary: {output / "summary.json"}', flush=True)
    return int(not summary['passed'])


if __name__ == '__main__':
    raise SystemExit(main())
