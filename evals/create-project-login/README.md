# Generate a project with working local login

Start from the repository root. The Claude Code generation stage requires a shell sandbox on Linux or WSL2, JDK 21, Maven 3.9+, and a Claude Code account that can run plugin evals. The independent verifier uses Python 3, JDK 21 and Maven and also runs on native Windows.

Run both stages from a test environment. The runner trusts this plugin for the Claude Code evaluation, and Maven executes the generated application's code during verification.

```sh
python3 evals/create-project-login/run.py --runs 3
python3 evals/create-project-login/run.py --case create-project-login-split-coordinates
```

Each run starts a fresh Claude Code session and keeps its sandbox and local report. The CLI graders cover Skill invocation, project coordinates, the RICH context, H2 and the Security starter. The runner checks the per-run error and score in the JSON report, independently verifies the generated project, then exits nonzero if any run fails either stage. It prints the actual turns, elapsed time and report locations.

The first case preserves the original natural-language request. The second case requests `io.acme.platform` for `groupId` and `com.example.shop` for the Java base package. Pass `--maven-host` for a mirror, `--model` for a model override, or `--offline` to use a warmed Maven repository for the independent stage.

The independent verifier can also run directly, including on Windows. Pass the path to the generated `shop` project and the matching case name for the split-coordinates case.

```sh
python evals/create-project-login/verify.py "/path/to/retained/workspace/shop"
```

The verifier checks the POM, package declarations and RICH layout, then copies the generated POM and main sources to a fresh directory. It installs the repository-owned `LocalRbacSmokeTest` and runs MockMvc against a fresh H2 database. All seven named tests must run with zero failures, errors and skipped tests.
