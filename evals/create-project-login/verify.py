"""Run the repository's login contract against the generated application's main sources."""

from __future__ import annotations

import argparse
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
from tempfile import TemporaryDirectory
from xml.etree import ElementTree


ROOT = Path(__file__).resolve().parents[2]
TEST_CLASS = "com.example.shop.security.LocalRbacSmokeTest"
TEST_SOURCE = ROOT / "skills/fastddd-development/assets/local-rbac/LocalRbacSmokeTest.java"
POM_NAMESPACE = {"m": "http://maven.apache.org/POM/4.0.0"}
DEFAULT_CASE = "create-project-login"
CASE_GROUP_IDS = {
    DEFAULT_CASE: "com.example.shop",
    "create-project-login-split-coordinates": "io.acme.platform",
}
EXPECTED_POM = {
    "m:artifactId": "shop",
    "m:properties/m:fastddd.version": "1.1.3",
    "m:properties/m:fastddd-tooling.version": "1.0.7",
}
EXPECTED_TESTS = {
    "passwordLoginLoadsTheProfileAndGrants",
    "badCredentialsAndInactiveAccountsReceiveNoToken",
    "anonymousAndUnassignedUsersAreDenied",
    "deletedMembershipDoesNotGrantPermissionsOrRoles",
    "permissionCodeCannotBecomeAnAdminRole",
    "refreshReissuesCurrentRolesAndPermissions",
    "disabledAccountCannotRefresh",
}


def verify_artifacts(project: Path, case: str) -> None:
    pom = ElementTree.parse(project / "pom.xml").getroot()
    for field, expected in {"m:groupId": CASE_GROUP_IDS[case], **EXPECTED_POM}.items():
        actual = pom.findtext(field, namespaces=POM_NAMESPACE)
        if actual != expected:
            raise ValueError(f"pom.xml {field}: expected {expected!r}, got {actual!r}")

    dependencies = pom.findall("m:dependencies/m:dependency/m:artifactId", POM_NAMESPACE)
    if "fast-ddd-security-starter" not in {dependency.text for dependency in dependencies}:
        raise ValueError("pom.xml is missing the FastDDD Security starter dependency")

    base = project / "src/main/java/com/example/shop"
    context = base / "orderItem"
    for path, expected_package in (
        (base / "Shop.java", "com.example.shop"),
        (context / "domain/OrderItem.java", "com.example.shop.orderItem.domain"),
    ):
        declaration = re.search(r"(?m)^\s*package\s+([\w.]+)\s*;", path.read_text(encoding="utf-8"))
        if declaration is None or declaration.group(1) != expected_package:
            raise ValueError(f"{path.relative_to(project)}: expected package {expected_package}")
    for layer in ("domain", "application", "infrastructure", "interfaces"):
        if not (context / layer).is_dir():
            raise ValueError(f"Missing RICH order_item layer: {layer}")


def copy_project_sources(project: Path, target: Path) -> None:
    pom = project / "pom.xml"
    source = project / "src/main"
    if any(path.is_symlink() for path in (project, pom, source.parent, source, *source.rglob("*"))):
        raise ValueError(f"Project sources contain symlinks: {project}")
    target.mkdir(parents=True, exist_ok=True)
    shutil.copy2(pom, target / "pom.xml")
    shutil.copytree(source, target / "src/main")


def verify_project(
    project: Path, offline: bool, case: str = DEFAULT_CASE, *,
    additional_tests: dict[str, tuple[Path, set[str]]] | None = None,
    maven_options: tuple[str, ...] = (), reports: Path | None = None,
) -> None:
    maven = shutil.which("mvn.cmd" if os.name == "nt" else "mvn")
    if maven is None:
        raise ValueError("Maven was not found on PATH")

    tests = {TEST_CLASS: (TEST_SOURCE, EXPECTED_TESTS), **(additional_tests or {})}
    # The agent's test sources, Maven project settings and previous reports stay out of the copy.
    with TemporaryDirectory(prefix="fastddd-login-verify-") as directory:
        target = Path(directory)
        copy_project_sources(project, target)
        verify_artifacts(target, case)
        for class_name, (source, _) in tests.items():
            test_path = target / "src/test/java" / (class_name.replace(".", "/") + ".java")
            test_path.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(source, test_path)

        env = {
            key: value for key, value in os.environ.items()
            if not key.upper().startswith(("RBAC_", "ANTHROPIC_", "CLAUDE_CODE_"))
        }
        command = [maven, "-B", *maven_options]
        if offline:
            command.append("-o")
        command.extend(["-Dtest=" + ",".join(tests), "-DfailIfNoTests=true", "test"])
        subprocess.run(command, cwd=target, env=env, check=True)

        for class_name, (_, expected) in tests.items():
            report_path = target / f"target/surefire-reports/TEST-{class_name}.xml"
            report = ElementTree.parse(report_path).getroot()
            cases = report.findall("testcase")
            names = {case.get("name") for case in cases if case.get("classname") == class_name}
            if names != expected or len(cases) != len(expected):
                raise ValueError(f"Unexpected tests for {class_name}: {sorted(str(name) for name in names)}")
            if any(report.get(key) != "0" for key in ("failures", "errors", "skipped")):
                raise ValueError(f"{class_name} has failures, errors or skipped tests")
            if reports is not None:
                reports.mkdir(parents=True, exist_ok=True)
                shutil.copy2(report_path, reports / report_path.name)
    print(f"Independent verification passed: {sum(len(expected) for _, expected in tests.values())} tests", flush=True)


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("project", type=Path, help="path to the generated shop project")
    parser.add_argument("--case", choices=CASE_GROUP_IDS, default=DEFAULT_CASE)
    parser.add_argument("--offline", action="store_true", help="use prewarmed Maven dependencies")
    args = parser.parse_args()
    try:
        verify_project(args.project.resolve(strict=True), args.offline, args.case)
    except (OSError, ValueError, ElementTree.ParseError, subprocess.CalledProcessError) as error:
        print(f"Independent login verification failed: {error}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
