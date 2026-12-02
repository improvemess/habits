# Release Process (fork)

This fork releases automatically with [semantic-release](https://semantic-release.gitbook.io/).
Versions are derived from [Conventional Commit](https://www.conventionalcommits.org/) titles; nobody sets a version number by hand.

## Branches

| Branch | Purpose | Merged by | Rules |
|---|---|---|---|
| `dev` | Default branch. All development happens here. | **Squash** merge of feature pull requests | Pull request required; checks *Validate PR title* and *Quality gate* |
| `main` | Release branch. Every push may create a release. | **Merge commit** of release pull requests `dev → main` | Pull request required, no force push, no deletion; checks *Validate PR title* and *Quality gate* |

Only the release deploy key (`RELEASE_DEPLOY_KEY`) may bypass these rules. The release workflow uses it to push the release commit to `main` and merge it back into `dev`.

## 1. Feature pull requests → `dev`

* Branch off `dev`, open the pull request against `dev`.
* The pull request **title** becomes the commit title on `dev` and decides the next version:

  | Title | Version |
  |---|---|
  | `feat: …` | minor (`2.27.0` → `2.28.0`) |
  | `fix: …`, `perf: …`, `revert: …` | patch (`2.27.0` → `2.27.1`) |
  | `feat!: …` or `BREAKING CHANGE:` in the description | major (`2.27.0` → `3.0.0`) |
  | `chore`, `ci`, `docs`, `refactor`, `style`, `test`, `build` | no release |

* The pull request **description** becomes the commit message. Do not write CI skip markers (`[skip ci]` and similar) in it literally: GitHub would then skip all checks for that commit, and a release pull request with this commit on top would stay blocked.
* Merging into `dev` does **not** create a release. Every merge produces a debug APK as a workflow artifact. Debug APKs use the application ID `com.improvemess.habits.debug` and install next to the released app.

## 2. Release pull request `dev → main`

1. The workflow *Release PR* (`.github/workflows/release-pr.yml`) opens the pull request from `dev` into `main` automatically, titled `chore(release): dev → main`, whenever `dev` is ahead of `main` (it runs on every push to `dev` and keeps the existing open PR instead of creating a duplicate). It needs the repository secret `RELEASE_PR_TOKEN` (a fine-grained PAT with `Pull requests: write` and `Contents: read` on this repo); the default `GITHUB_TOKEN` cannot be used because pull requests it opens do not trigger other workflows, so *Validate PR title* and *Quality gate* would never run. Without the secret, open the pull request by hand instead.
2. Wait for *Quality gate*.
3. Merge with **Create a merge commit** (the only method allowed on `main`). Do not squash: semantic-release needs the individual commits from `dev`. Merging stays manual on purpose: it's the last checkpoint before a signed release build.

## 3. What happens automatically

The workflow *Release* (`.github/workflows/release.yml`) runs on every push to `main`:

1. semantic-release reads the commits since the last tag (`v<version>`). Without `feat`/`fix`/`perf`/`revert` or breaking changes, it stops here: no release.
2. Otherwise `tools/release/prepare.sh` sets `versionName` and `versionCode` (`major * 10000 + minor * 100 + patch`) in `uhabits-android/build.gradle.kts`, updates `CHANGELOG.md` and builds the **release** variant (R8) signed with the release key. It fails unless the APK carries exactly the certificate in `tools/release/release-cert.sha256`.
3. The release commit `chore(release): <version>` is pushed to `main` and tagged; the APK `com.improvemess.habits.<version>.apk` and the R8 mapping `com.improvemess.habits.<version>-mapping.txt` are attached to a GitHub release.
4. `tools/release/back-merge.sh` merges `main` back into `dev` with a merge commit `chore(release): merge main into dev`, so `dev` contains everything on `main`. This step also runs when there was no release.

## Signing

| Build | Key | Where |
|---|---|---|
| Releases (GitHub) | Release key, alias `habits`, SHA-256 in `tools/release/release-cert.sha256` | Secrets `LOOP_KEY_STORE_BASE64` (keystore, base64), `LOOP_KEY_PASSWORD`, `LOOP_STORE_PASSWORD`; the workflow decodes the keystore, passes its path as `LOOP_KEY_STORE`; `tools/release/prepare.sh` sets `LOOP_KEY_ALIAS=habits` (not in the workflow: semantic-release would mask the value in the release notes) |
| Debug APKs (CI) | Fixed debug key | Secret `DEBUG_KEYSTORE_BASE64` |
| F-Droid, local `assembleRelease` | none (unsigned) | Without `LOOP_KEY_*`, Gradle builds an unsigned release APK |

The release keystore must also be kept outside GitHub (secrets cannot be read back). If it is lost, no update with the same signature can ever be built again.

## When something goes wrong

* **Release pull request stays blocked, no checks reported.** The top commit of `dev` probably carries a CI skip marker. Run the quality gates by hand: `gh workflow run quality-gates.yml --ref dev` (manual runs ignore the marker, and the check attaches to the same commit).
* **Back-merge fails with a conflict.** Nothing was pushed. Someone changed the same lines on `dev` (`versionCode`, `versionName`, top of `CHANGELOG.md`). Resolve it by hand as described at the top of `tools/release/back-merge.sh`. A squash pull request does not help, because it loses the link to `main`.
* **Release run fails with "nicht mit dem Release-Zertifikat signiert" or "ist nicht gesetzt".** A secret (`LOOP_KEY_STORE_BASE64`, `LOOP_KEY_PASSWORD`, `LOOP_STORE_PASSWORD`) is missing or belongs to another key. Set it again from the backup of the release keystore; never change `release-cert.sha256` unless the key is replaced on purpose (that breaks updates for all users).
* **Release run fails while pushing (`GH013`).** The deploy key lost its bypass in the rulesets of `main` or `dev` (repository settings → Rules). Add *Deploy keys* as bypass actor again and re-run the workflow.
