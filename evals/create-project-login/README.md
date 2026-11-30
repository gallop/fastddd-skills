# Generate a project with working local login

Start from the repository root. The Claude Code generation stage requires a shell sandbox on Linux or WSL2, JDK 21, Maven 3.9+, and a Claude Code account that can run plugin evals. The independent verifier uses Python 3, JDK 21 and Maven and also runs on native Windows.

1. Generate from the case's natural-language request. Keep the workspace and report local.

   ```sh
   claude plugin eval . --case create-project-login --ablation none --runs 1 \
     --keep-temp --allow-tools Bash Edit Write "WebFetch(domain:repo.maven.apache.org)" --no-publish
   ```

   Use the configured repository domain for a Maven mirror. Claude Code prints the retained workspace path. The case score covers Skill invocation and the required project artifacts.
2. Verify the generated application with the repository's own test. Pass the path to the `shop` project inside that workspace.

   ```sh
   python evals/create-project-login/verify.py "/path/to/retained/workspace/shop"
   ```

   Run this from a test environment because Maven executes the generated application's code. The verifier checks the pinned Maven coordinates and copies the generated POM and main sources to a fresh directory. It inserts the repository-owned `LocalRbacSmokeTest` and checks the new Surefire report for all seven named tests. The test runs in-process through MockMvc against a fresh H2 database. Use `--offline` with a prewarmed Maven repository.

Record both outcomes. For repeatability, run the generation case in three fresh sessions and independently verify each retained project's login.
