# Supply chain notes

- Java is pinned to 21 in the devcontainer, in CI, in the Dockerfile and by a Maven Enforcer rule.
- Dependabot watches Maven, GitHub Actions and Docker weekly.
- Every CI run publishes a CycloneDX SBOM (`sbom` artifact).
- The CI token is read only (`permissions: contents: read`).
- Third party actions are pinned to commit SHAs. Version comments record what was intended.
- The container runs as uid 10001; `.dockerignore` keeps `.git`, build output and local data out.
- The smoke test runs the real demo agent against the packaged system on every push.

## Known gaps
- Base images follow major tags (`21-jre-noble`). Dependabot proposes updates; digests are not pinned.
- No image scan in the default pipeline (see the Trivy incident of March 2026).
- Keycloak runs in development mode with development secrets. This is a demo setup.
- No image signing or provenance attestation yet.