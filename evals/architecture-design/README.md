# Design the architecture of a system

Start from the repository root:

```sh
claude plugin eval . --case architecture-design --allow-tools Write --no-publish
```

The case is portable: the run reads the three skills, decides and writes one document (`docs/architecture/design.md`). It has no shell and no network, and it does not execute the command it designs. Writing the document needs the `Write` grant on the command line — a case cannot grant a tool to itself. The judge model defaults to `haiku`; pass `--judge-model` when your account cannot use it.

The requirements contain the situations the `fastddd-architecture-design` skill exists for: two client ends and no login in the first phase, three contexts with state machines next to two CRUD-shaped ones, a hand-over to the warehouse's system that has to be reliable, a kebab-case context name, infrastructure that exists but is not required (Redis, a search engine), and a project name that would collide with a class the scaffold generates.

The graders check the document against the plugin's statements, not against one sample design:

| Group | Graders |
|---|---|
| Skill | `fastddd-architecture-design` was invoked |
| Command | plugin 1.0.8, both version parameters, `modelType=RICH`, `postgresql`, `language=en` |
| Module switches | all five written explicitly, as the request asks; events on, security off, search off — the values the requirements call for |
| Naming | `return_request` in `init.contexts`, `after_sales` in the document, no `after-sales` in `init.contexts`; the `artifactId` is not `return-request-service` |
| POM | no `fastddd-bom` import and no `fast-ddd-starter` on top of the generated POM |
| Configuration and gates | the datasource through the environment; the gates in two groups; no template note in the document |
| Reply (graded by a model) | thirteen sections and Chinese; module table and command agree; the reason for the `artifactId` |

The values of the cache and monitor switches are not graded — the requirements leave both open; only their presence in the command is.

The case grades one design document. Executing a design's command — generation, reconciliation with the document, compile, startup — is the acceptance line the repository's README lists for this skill under "Version baseline"; the eval does not replace it.
