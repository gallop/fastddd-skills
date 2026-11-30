# Security policy

## Scope

This repository publishes agent skills: text, Java templates and eval cases. It runs no service of its own. This policy covers the content of this repository. FastDDD Framework and FastDDD Tooling are maintained by the same owner in their own repositories.

Supported content: the `main` branch, for the versions named in the README's [version baseline](README.md#version-baseline).

## Report a vulnerability

Please do not open a public issue for a security problem. Use GitHub's private vulnerability reporting instead: the repository's **Security** tab, **Report a vulnerability**. A vulnerability in FastDDD Framework or FastDDD Tooling is reported the same way, in the repository it belongs to.

Reports that belong here:

- a secret, an internal address or personal data committed to this repository;
- a template, sample or instruction in a skill that leads whoever follows it to an insecure result — for example a credential placed on a command line, SQL built from untrusted input, or an authorization check that passes when its input is missing.

Include the file and line, the conditions under which the problem appears and what you observed. If you have a fix, a pull request is welcome once the report has been acknowledged.

Behaviour of the Framework that the skills document as it is — for example that a failed login answers HTTP 200 with `code: 401` — is a design decision to discuss in a regular issue, not a vulnerability of this repository.
