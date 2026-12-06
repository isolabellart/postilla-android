# Postilla — release process

## 1. Rules

- A public release starts from a staging candidate that passed CI and manual device testing.
- Record the staging commit and create a verifiable `backup/*` reference before preparing the release.
- Keep package IDs, permanent signing certificate, keystore and alias unchanged.
- Never reuse a published version code, Git tag or GitHub Release.
- Do not rebuild or replace a published release to repair a later Zapstore failure.
- Do not run a release or Zapstore workflow as part of ordinary integration work.

## 2. Prepare a candidate

1. Develop and merge changes into `main`.
2. Create `staging/postilla-vX.Y.Z` from the exact candidate commit.
3. Run the Postilla CI and staging workflows.
4. Install the signed Preview APK over the existing Postilla installation and complete the relevant manual regression tests.
5. Record the CI run, APK SHA-256, staging source SHA and device-test result.

## 3. Prepare the release branch

1. Create a verified backup branch at the approved staging commit.
2. Create `release/postilla-vX.Y.Z` from that exact commit.
3. Update `versionName` and `versionCode` in `app/build.gradle.kts` before the candidate is tested; never change application code or build inputs after staging approval.
4. Prepare `docs/releases/vX.Y.Z.md` with the actual English and Italian highlights, fixes and known limitations in that candidate. Do not copy generic notes from an earlier version.
5. Confirm the release tag `vX.Y.Z` does not already exist.
6. Dispatch `.github/workflows/postilla-release.yml` manually from the versioned release branch, with the exact new tag. The workflow refuses to build or publish when the version-specific notes file is missing.

The workflow first requires the matching `docs/releases/vX.Y.Z.md` file, then builds the signed production APK, verifies its package ID, version, version code and permanent signing fingerprint, and creates the stable GitHub Release with the asset named `Postilla-vX.Y.Z.apk`. The English and Italian notes are copied verbatim from that versioned file; the workflow appends the measured APK hash and signing details. GitHub Release creation uses the job-scoped `GITHUB_TOKEN` (`contents: write`); no long-lived release PAT is required. Before building, the workflow creates and removes a temporary Git ref to verify that the token has repository write permission; it stops without publishing if repository Actions settings do not allow this.

After that job succeeds, the same Actions run invokes `zapstore-publish.yml` as a reusable workflow. This direct job dependency is the normal publication path; it does not depend on GitHub emitting a second `release` event. Stable releases continue to Zapstore automatically. Pre-releases do not.

## 4. Zapstore

The dedicated `zapstore-publish.yml` workflow is reusable by the release pipeline and also supports a manual dispatch with the exact tag for recovery.

Before publishing, it checks:
- the GitHub Release is stable, not draft and not a pre-release;
- the exact `Postilla-vX.Y.Z.apk` asset exists;
- package ID, version, version code, APK hash and certificate fingerprint match;
- the Zapstore delegated identity is confirmed through NIP-46.

After publication, the workflow checks that the catalog reports the same version code, APK hash and signing certificate. A successful `zsp publish` command alone is not sufficient confirmation.

Never run this workflow during reorganization, routine CI or staging validation.

## 5. Recovery

If GitHub Release succeeds but Zapstore fails, do not rebuild the APK, move the tag or recreate the release. Inspect the diagnostics and rerun only the Zapstore workflow manually with that already-published tag. Its preflight is designed to avoid duplicate publication and downgrades. The release and APK remain intact while Zapstore is repaired.

## 6. Recordkeeping

For each release record:
- source staging SHA and backup branch/SHA;
- release branch and commit;
- GitHub Actions run and conclusion;
- GitHub Release URL and asset name;
- APK SHA-256 and signing certificate SHA-256;
- Zapstore run and catalog confirmation.
