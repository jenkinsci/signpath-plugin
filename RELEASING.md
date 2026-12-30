# Releasing the plugin

Releases are made directly from `main`. There are no release branches and no manually created tags.

## Release process

1. **Set the version.** Change `<revision>` in `pom.xml` (e.g. to `5.3.0`) in a pull request and merge it into `main`.
2. **Wait for the build.** The `Jenkins` check of the merge commit on `main` must have passed. The build runs on [ci.jenkins.io](https://ci.jenkins.io/job/Plugins/job/signpath-plugin/job/main/) (login required) and takes about 15 minutes. The result is also shown at the commit on GitHub.
3. **Start the release.** Open [Actions > cd](https://github.com/jenkinsci/signpath-plugin/actions/workflows/cd.yaml), select **Run workflow** and choose the branch `main`.
4. **Check the result.** The new version is listed under [Releases](https://github.com/jenkinsci/signpath-plugin/releases) and in the [Jenkins Maven repository](https://repo.jenkins-ci.org/releases/io/jenkins/plugins/signpath/). It can take a while until it appears on [plugins.jenkins.io](https://plugins.jenkins.io/signpath/).

The release contains everything that is on `main` at that time. Only merge changes that can be released.

## Versions

A released version looks like `5.2.0.407.ve0032819b_8d0`:

| Part | Meaning |
|---|---|
| `5.2.0` | Semantic version, set manually with `<revision>` in `pom.xml` |
| `407` | Number of commits in the Git history, added by the release |
| `ve0032819b_8d0` | Hash of the released commit, added by the release |

The release also creates the Git tag and the GitHub release with this version. Don't create additional tags such as `signpath-5.2.0`.

## Patch an older version

Usually, a patch is a normal release from `main` (e.g. `5.2.1`). A branch is only needed if `main` already contains changes that must not be part of the patch:

1. Create a branch from the tag of the released version: `git switch -c release/5.2 5.2.0.407.ve0032819b_8d0`
2. Add the fix, set `<revision>` to `5.2.1` and push the branch. For version 5.2.0 and older, also copy `.github/workflows/cd.yaml` from `main`, because the old workflow doesn't have the checks against accidental releases.
3. Wait for the `Jenkins` check of the latest commit on the branch, then run the `cd` workflow on this branch.
4. Merge the fix into `main` as well, but only after the release (see below). Keep the version of `main` if it is already higher.

## Testing pre-releases

Pre-releases are not published. Build the plugin with `mvn package` and upload `target/signpath.hpi` to a Jenkins server (**Manage Jenkins > Plugins > Advanced settings > Deploy Plugin**).

## Publishing credentials

* **Type:** username and token for the Jenkins Maven repository, stored as the secrets `MAVEN_USERNAME` and `MAVEN_TOKEN` of the GitHub repository.
* **Creation:** the Jenkins project creates the secrets, because continuous delivery is enabled for the plugin (`cd: enabled` in [plugin-signpath.yml](https://github.com/jenkins-infra/repository-permissions-updater/blob/master/permissions/plugin-signpath.yml)). Personal credentials are not needed.
* **Permissions:** upload to the path of the plugin in the Maven repository. To start the `cd` workflow, a user needs write access to the GitHub repository.
* **Rotation:** not done by us. If the upload fails with `Unauthorized`, the secrets have usually expired, see the [Jenkins documentation](https://www.jenkins.io/doc/developer/publishing/releasing-cd/).

## Troubleshooting

**The job `verify-release` fails.** Nothing was released. The job prevents accidental releases, the error message shows the reason:

* Wrong branch: releases are only allowed from `main` and `release/*` branches.
* The version has already been released: change `<revision>` in `pom.xml`.
* The latest `Jenkins` check of the commit has not passed:
  * The build is still running: wait until it has passed and start the workflow again.
  * The build failed: fix the problem and start again with the new commit.
  * The check never finishes: push a new commit to get a new build, see below.

The `Jenkins` check belongs to the commit, not to the branch. A new branch or pull request with the same commit starts another build and blocks the release until that build has passed.

**Start a new build without changing anything.** Push an empty commit: `git commit --allow-empty -m "Trigger build"`
