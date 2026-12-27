# Contributing to KiteImage

KiteImage is an image loader for Kotlin Multiplatform. This file has the rules for a change and the commands to run before a commit.

## The gate

Every change must pass these commands:

```sh
./kotlin build -p jvm
./kotlin test -p jvm
./kotlin check abi
```

A Kotlin/Native build starts one compiler process for each target, and each process can use 3 GB of memory. Build only the platforms that your change touches, one module and one platform for each call:

```sh
./kotlin task :<module>:compileMacosArm64Release
```

## Tests

Unit tests are in `test` and `test@<platform>` of each module. The Compose tests draw real pixels on the JVM.

The pictures in `test-images` are small generated files, one for each case, such as a rotation tag or an animation.

## Public API

Every module uses the explicit API mode of Kotlin, so each public declaration states its visibility and its type.

The committed dumps in `<module>/api` record the public API. `./kotlin check abi` fails when the code and the JVM dump differ.

1. Change the public declaration.
2. Run `./kotlin do updateAbi`.
3. Commit the changed dump with the code.

The klib dump covers the native and web platforms. Compile each platform first, then run `./kotlin do updateKlibAbi` and `./kotlin check klibAbi`.

## Publishing

Every library module is published as a Kotlin Archive (KAR), one file that holds all targets except the JVM and Android.
The [kar-publish](https://github.com/yuroyami/kar-publish) plugin does this.

1. Set `settings.publishing.version` in `library.module-template.yaml`, and add the version to `CHANGELOG.md`.
2. Publish a GitHub release with the tag `v<version>`.

`.github/workflows/publish.yml` then tests and builds every module, and uploads them to Maven Central in one deployment.
Started by hand, the workflow does everything except the upload.

## Versions

- Kotlin: `settings.kotlin.version` in `library.module-template.yaml` and in each `build-plugins/*/module.yaml`.
- Kotlin Toolchain: `kotlin_cli_version` in the `kotlin` script. Change it with `./kotlin update`.
- Libraries: `libs.versions.toml`.

## Commits

- Write the commit message in lower case.
- A commit that solves an issue ends with a `Closes #N` line, one line for each issue.
- Work on `main`.

## Plans

Plans, audits and task lists live in the [issues](https://github.com/yuroyami/KiteImage/issues), not in files.
