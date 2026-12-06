# CI and release workflows

This document describes the active workflow entry points. Version-specific workflows from earlier releases are preserved under `docs/archive/github-workflows/` for audit and are not discovered by GitHub Actions.

## Active paths

| Workflow | Trigger | Purpose |
|---|---|---|
| `.github/workflows/postilla-ci.yml` | Pull requests to `main`; pushes to `main` and `integration/**` | Unit tests only. No signing, artifact publication or release creation. |
| `.github/workflows/postilla-staging.yml` | Pushes to the current integration branch or `staging/**`; manual dispatch | Signed staging build, unit tests, package/version/certificate verification and CI artifact upload. Never creates a GitHub Release. |
| `.github/workflows/postilla-release-candidate.yml` | Push to `release/postilla-v2.0.18` | Builds the signed production APK, repeats unit tests, verifies package/certificate and uploads a build-only candidate artifact. No tag, GitHub Release or Zapstore publication. |
| `.github/workflows/postilla-release.yml` | Manual dispatch only | Protected release build from `release/postilla-vX.Y.Z`; verifies package, Gradle version, APK signature and permanent certificate before creating a GitHub Release. |
| `.github/workflows/zapstore-publish.yml` | Reusable call from a successful stable release job; manual dispatch with an exact tag for recovery | Checks the exact stable APK and Zapstore metadata, verifies the delegated NIP-46 identity, publishes and checks the catalog. This is a public publishing action. |
| `.github/workflows/zapstore-bunker-check.yml` | Manual dispatch only | Read-only NIP-46 identity check. It does not sign or publish an event. |

## Release safeguards

- A push to `main`, a feature branch or an integration branch cannot publish a stable release.
- The release workflow accepts only a versioned `release/postilla-vX.Y.Z` branch and a new `vX.Y.Z` tag.
- The production package remains `com.isolabellart.darkwispenhanced`; staging remains `com.isolabellart.darkwispenhanced.staging`.
- The permanent APK certificate SHA-256 remains `86868a3659729a6531f3e8a31d5dcfe04405e2a86866f3e0eb0abb6965cdb841`.
- Zapstore publication runs only after the GitHub Release job succeeds and only for stable releases. The reusable publisher requires the exact published `Postilla-vX.Y.Z.apk` asset and checks app ID, version, version code, APK hash and signing certificate.
- The release pipeline calls the Zapstore workflow directly with `workflow_call`; it does not rely on a second `release` webhook event. Manual dispatch remains available for an exact-tag recovery.
- The staging artifact is for testing only. It is not a public production release.

## Historical workflow snapshots

Older branch- and version-specific YAML files are retained in `docs/archive/github-workflows/`. Their corresponding release branches, tags, CI runs and Git history are also retained. Do not reactivate or dispatch an archived workflow without first checking its pinned source SHA, version, triggers and publication side effects.

## Secrets

Only GitHub Actions secret names are documented. Values must remain in repository secrets or a local password manager; never add them to the source tree.

Android release secrets retain their legacy names for compatibility:
- `DARK_WISP_ENHANCED_KEYSTORE_BASE64`
- `DARK_WISP_ENHANCED_STORE_PASSWORD`
- `DARK_WISP_ENHANCED_KEY_ALIAS`
- `DARK_WISP_ENHANCED_KEY_PASSWORD`

Zapstore:
- `ZAPSTORE_SIGN_WITH`
- `ZAPSTORE_BUNKER_CLIENT_KEY`

The release job uses the ephemeral `GITHUB_TOKEN` with `contents: write` scoped to that job. Before the build, it creates and removes a uniquely named temporary Git ref to verify that repository Actions settings actually grant write access; the workflow stops if this probe fails. The reusable Zapstore publisher receives only `ZAPSTORE_SIGN_WITH` and `ZAPSTORE_BUNKER_CLIENT_KEY`; no release PAT is required. Do not run either publication path during ordinary development, repository integration or staging validation.
