# Full acceptance workflow

Run from the repository root on Linux or WSL2 with a working Claude Code shell sandbox, JDK 21, Maven 3.9+, and Python 3.9+. Configure Claude Code with your own model credentials. Run the workflow in a test environment where you can execute the generated Java code and trust the repository's eval scaffold.

```sh
python3 evals/run_acceptance.py
```

Use `--model` and `--judge-model` to select the agent and judge. The workflow uses public Maven Central artifacts. To reuse a cache containing the required public artifacts, pass `--offline --maven-repo /path/to/repository`. The runner copies that cache into the scratch toolchain.

Every stage starts a fresh Claude Code session with the same snapshot of the plugin.

1. Create the RICH `shop` project from the [pinned login case](../create-project-login/case.yaml). Rebuild the application and independently run the seven local login checks. This verified source snapshot becomes the business baseline.
2. Implement the [cancellation request](case.yaml) in that baseline. Independently run the seven cancellation checks and seven login checks against a fresh H2 database. The checks cover persistence and readback, repeat cancellation, disallowed states, permission-denied requests without a state change, and the seeded grant.
3. Review the actual production-source diff in a fresh read-only session. The reviewer must open the diff and cite changed files or symbols when discussing state rules, the write boundary, and permissions. The resulting sources and configuration are available to check context outside the diff. The runner verifies that the review leaves its inputs intact.

The command exits nonzero if any generation, independent test or review gate fails. Find the summary, reports, source snapshots and the review diff under the printed `evals/results/acceptance-…` directory. The runner also prints the retained Claude Code sandbox for each stage. Run these pipeline cases through the command above so that each stage receives its input.
