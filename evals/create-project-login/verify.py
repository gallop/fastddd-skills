"""Run the repository's login contract against the generated application's main sources."""

import argparse
import os
from pathlib import Path
import shutil
import subprocess
import sys
from tempfile import TemporaryDirectory
from xml.etree import ElementTree


ROOT = Path(__file__).resolve().parents[2]
TEST_CLASS = "com.example.shop.security.LocalRbacSmokeTest"
TEST_SOURCE = ROOT / "skills/fastddd-development/assets/local-rbac/LocalRbacSmokeTest.java"
POM_NAMESPACE = {"m": "http://maven.apache.org/POM/4.0.0"}
EXPECTED_POM = {
    "m:groupId": "com.example.shop",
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


def verify_project(project: Path, offline: bool) -> None:
    pom = ElementTree.parse(project / "pom.xml").getroot()
    for field, expected in EXPECTED_POM.items():
        actual = pom.findtext(field, namespaces=POM_NAMESPACE)
        if actual != expected:
            raise ValueError(f"pom.xml {field}: expected {expected!r}, got {actual!r}")

    maven = shutil.which("mvn.cmd" if os.name == "nt" else "mvn")
    if maven is None:
        raise ValueError("Maven was not found on PATH")

    # The agent's test sources, Maven project settings and previous reports stay out of the copy.
    with TemporaryDirectory(prefix="fastddd-login-verify-") as directory:
        target = Path(directory)
        shutil.copy2(project / "pom.xml", target / "pom.xml")
        shutil.copytree(project / "src/main", target / "src/main")
        test_path = target / "src/test/java/com/example/shop/security/LocalRbacSmokeTest.java"
        test_path.parent.mkdir(parents=True)
        shutil.copy2(TEST_SOURCE, test_path)

        env = {
            key: value for key, value in os.environ.items()
            if not key.upper().startswith("RBAC_")
        }
        command = [maven, "-B"]
        if offline:
            command.append("-o")
        command.extend(["-Dtest=LocalRbacSmokeTest", "-DfailIfNoTests=true", "test"])
        subprocess.run(command, cwd=target, env=env, check=True)

        report_path = target / f"target/surefire-reports/TEST-{TEST_CLASS}.xml"
        report = ElementTree.parse(report_path).getroot()
        cases = report.findall("testcase")
        names = {case.get("name") for case in cases if case.get("classname") == TEST_CLASS}
        if names != EXPECTED_TESTS or len(cases) != len(EXPECTED_TESTS):
            raise ValueError(f"Unexpected login tests executed: {sorted(str(name) for name in names)}")
        if any(report.get(key) != "0" for key in ("failures", "errors", "skipped")):
            raise ValueError("The login report contains failures, errors or skipped tests")

    print(f"Independent login verification passed: {len(EXPECTED_TESTS)} tests")


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("project", type=Path, help="path to the generated shop project")
    parser.add_argument("--offline", action="store_true", help="use prewarmed Maven dependencies")
    args = parser.parse_args()
    try:
        verify_project(args.project.resolve(strict=True), args.offline)
    except (OSError, ValueError, ElementTree.ParseError, subprocess.CalledProcessError) as error:
        print(f"Independent login verification failed: {error}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
