# Pull request checks

[TrisiKol CI](../.github/workflows/ci.yml) runs when a pull request into `main` opens, receives new commits, or reopens. It also runs on pushes to `main` and GitHub merge queue checks.

| Check | What it runs |
| --- | --- |
| Frontend checks | Lockfile install, ESLint, frontend tests, production build, bundle budget, deployment configuration tests, and a scan for known credential patterns |
| Backend checks | Java 17 build, Maven regression tests with isolated H2, and production API packaging |

The jobs use GitHub-hosted runners with read-only repository access. They use test fixtures and do not need Neon or Gmail secrets. Test data stays local to the runner. The secret scan checks known patterns in repository files and has limited coverage. It does not scan Git history.

In a PR, open **Checks** and select the failed job to see which command failed. Fix the cause and push to the same branch. GitHub reruns the checks on the new commit. A failed check leaves the PR open.

After GitHub reports the two jobs for the first time, an admin can make them merge requirements under **Settings → Rules → Rulesets** or **Settings → Branches**. Target `main`, enable **Require status checks to pass**, and select **Frontend checks** and **Backend checks** from GitHub Actions. To enforce a PR workflow, also require a pull request and review the bypass list. See [GitHub branch protection](https://docs.github.com/en/repositories/configuring-branches-and-merges-in-your-repository/managing-protected-branches/about-protected-branches).

Keep the [disposable PostgreSQL suite](NEON_SETUP.md) for database-specific verification. The [manual role checks](MANUAL_ROLE_QA.md) cover the live Neon preview, actual map routing, email delivery, and interaction between roles. Physical-device testing and [tracker integration](GPS_TRACKING.md) remain separate.

The Vercel API rewrite still points at a placeholder until a Java API host is configured. Before a hosted release, verify the real proxy, HTTPS cookies, email delivery, and trip persistence across a restart. The [deployment checklist](DEPLOYMENT.md) covers those checks.
