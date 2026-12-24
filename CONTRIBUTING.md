# Contributing to KiteCore

This guide covers building and contributing to KiteCore.

## Building

KiteCore builds with the [Kotlin Toolchain](https://kotlin-toolchain.org). The `./kotlin` script in the
repository root downloads the toolchain, the JDKs and the other tools on the first run.

| Task | Command |
| --- | --- |
| Build every target | `./kotlin build` |
| Run the tests | `./kotlin test` (one platform: `./kotlin test -p jvm`) |
| Run the tests, the API check and the version check | `./kotlin build`, then `./kotlin check` |
| Make the API reference in `build/dokka/html` | `./kotlin do dokka` |
| Show the guide site | `pip install -r docs/requirements.txt`, then `mkdocs serve` |

- Android needs an Android SDK with accepted licenses. Set `ANDROID_HOME` to it, for example
  to the SDK of Android Studio.
- Apple targets build and run their tests only on macOS with Xcode.
- The Wasm tests run in a headless Chrome that the toolchain downloads.
- The toolchain cannot run JS tests yet, and it runs the Wasm tests only in a browser. Run the
  JS tests (Node and headless Chrome) and the Wasm tests in Node with Gradle 9.9.4 or later:
  `gradle -p tools/js-tests jsTest wasmJsNodeTest`. Remove `tools/js-tests` when
  `./kotlin test` covers both.
- CI also tests the optimized code: `./kotlin test -v release` for Wasm and macOS, and
  `gradle -p tools/js-tests jsNodeTest wasmJsNodeTest -Poptimized`.
- `./kotlin check` runs the tests of Android and of the Kotlin/Native targets twice: once for the
  debug build and once for the release build.

## Rules

- **Public API is guarded.** Explicit API mode is on, and two ABI dumps are committed:
  - `kitecore/api/jvm/kitecore.api` holds the JVM API. `./kotlin check abi` compares it with
    the build. `./kotlin do updateAbi` writes it. No dump covers the Android classes, so public
    Android code belongs into `src@jvmAndAndroid`. `./kotlin check androidApi` checks this.
  - `kitecore/api/kitecore.klib.api` holds the klib API of iOS, macOS, JS and Wasm, and the
    unique name of the klibs. `./kotlin check klibAbi` compares it with the build, and
    `./kotlin do updateKlibAbi` writes it. Both read the klibs from the build folder, so run
    `./kotlin build -p <platform>` for the six klib platforms first. Build the native
    platforms one at a time on a machine with little memory.

  If you change the public API on purpose, update both dumps and commit them in the same
  commit.
- Every public declaration carries KDoc. README examples must be real outputs
  of the code, not aspirational ones.
- Tests accompany behavior changes, especially on the web targets.

## Releasing

1. Set `settings.publishing.version` in `kitecore/module.yaml`.
2. Run `./kotlin do updateVersion`. It writes the same version into `KiteCore.VERSION`.
3. Update the version in `README.md`, `docs/index.md` and `docs/getting-started.md`, and turn the
   Unreleased heading of the changelog into the version.
4. Run `./kotlin build`, then `./kotlin check`. The klib API check reads the klibs that the build
   writes. It does not build them, so it fails or checks old klibs without the build first.
5. Commit the change, push it to `main` and tag the commit as `v<version>`. Pushing the tag starts
   the Release workflow. It checks the tag, runs the complete CI, and then publishes to Maven Central.

To publish from your own machine instead, set these four environment variables and run
`./kotlin publish mavenCentral -m kitecore`:

- `KOTLIN_TOOLCHAIN_MAVEN_CENTRAL_USERNAME` and `KOTLIN_TOOLCHAIN_MAVEN_CENTRAL_PASSWORD`: a
  Maven Central Portal user token.
- `KOTLIN_TOOLCHAIN_SIGNING_KEY`: the ASCII-armored PGP private key.
- `KOTLIN_TOOLCHAIN_SIGNING_KEY_PASSPHRASE`: the passphrase of that key.

To try a build in another project first, run `./kotlin publish mavenLocal -m kitecore`. It
needs only the two signing variables.

## Commits

Small, focused commits with imperative subjects. Reference the issue that the
commit fixes, if there is one.
