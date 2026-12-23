# Repository agent guidance

For backend work in this repository, follow [`backend-development-best-practices.md`](backend-development-best-practices.md). In particular, preserve the web/console persistence boundary, keep SQL migrations authoritative, rebase feature branches on the latest `origin/main` before opening a PR, and pass the isolated PostgreSQL, frontend, browser, and 92% JaCoCo coverage checks before opening a PR.
