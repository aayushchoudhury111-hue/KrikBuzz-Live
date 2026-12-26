# Repository and deployment

- The repository is hosted on GitHub. The deployment branch is `main`.
- Render automatically deploys every push from the root `Dockerfile` as a single Docker container.
- The database is TiDB Cloud, using MySQL-compatible connections.
- Redis is provided by Upstash.
- Deployment settings and credentials are supplied through Render environment variables.

# Working rules

- Never commit secrets or real environment files. Keep `.env.example` limited to placeholders.
- Keep the API contract unchanged.
- Stay within free-tier limits.
- Do not run Maven, npm, Git, or Docker in this environment.
- After every change, tell the user to run `.\deploy.ps1` from the repository root.
