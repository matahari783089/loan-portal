# Security policy

loan-portal is a learning project. It is not deployed anywhere, holds no real customer data, and is not meant for
production use.

## Reporting a vulnerability

Please report a vulnerability privately through GitHub's
[private vulnerability reporting](https://docs.github.com/en/code-security/security-advisories/guidance-on-reporting-and-writing-information-about-vulnerabilities/privately-reporting-a-security-vulnerability)
(the repository's **Security** tab → **Report a vulnerability**), not in a public issue.

Reports are handled on a best-effort basis; there is no response-time commitment.

## What is in place

- Secrets come from environment variables or a git-ignored `.env` file; `.env.example` lists the names only.
- GitHub secret scanning with push protection, and Dependabot alerts and security updates, are turned on.
- Only the latest version on `main` is maintained.
