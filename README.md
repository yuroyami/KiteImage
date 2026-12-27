# KiteImage

An image loader for Compose Multiplatform. One call shows a picture from the network, a file or a resource. It works the
same on Android, iOS, macOS, the desktop and the web.

<sub>AI tools write much of the code, tests and documentation in this project, under the
direction and review of its author.</sub>

[![Kotlin](https://img.shields.io/badge/Kotlin-2.5.0-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![License](https://img.shields.io/badge/license-Apache--2.0-blue)](LICENSE)

![The sample app with a grid of photos](docs/images/sample.webp)

```kotlin
KiteImage("https://example.com/cat.jpg", contentDescription = "My cat")
```

That is all. There is no setup, no HTTP library to add and no context to pass.

## Installation

In Gradle:

```kotlin
commonMain.dependencies {
    implementation("io.github.yuroyami:kiteimage:0.2.0")
}
```

In the Kotlin Toolchain:

```yaml
dependencies:
  - io.github.yuroyami:kiteimage:0.2.0
```

You need Kotlin 2.5.0 or later in Gradle, or Kotlin Toolchain 0.15.0 or later. KiteImage is published as a Kotlin Archive
(KAR), and older versions cannot read that format. Android needs API 24 or later.

Version 0.1.0 of `kiteimage` and `kiteimage-compose` is not this library. It is an old version of the image codec that is
now called [ImageKodec](https://github.com/yuroyami/ImageKodec).

## State

This is an early version, and its API can still change. It is tested on the JVM, on macOS, in a browser (Wasm) and on an
Android 15 phone. The iOS and JS parts compile, but no test has run on them yet.

## What it does

- **It decodes at the size that you show.** A photo of 12 megapixels in a small avatar takes the memory of a small avatar.
- **It reads more formats.** JPEG, PNG, WebP, GIF, BMP, TIFF, JPEG 2000 and AVIF work on every platform. HEIC needs one more module.
- **Animations play everywhere.** GIF, WebP and PNG animations can stop, seek, repeat and change their speed.
- **Pictures appear at once.** A picture in memory is there in the first frame. A stored picture is shown while the loader asks the server for a newer one.
- **It follows the HTTP rules.** `Cache-Control`, `ETag` and `Vary` work without extra setup. Two views that need one address share one download.
- **It says why.** Each result has a trace: where the picture came from, which decoder read it, and why it was not in memory.
- **You can test it.** `FakeImageLoader` gives fixed pictures to your UI tests.

## Examples

Placeholders, shapes and an alternative picture:

```kotlin
KiteImage(
    user.avatarUrl,
    contentDescription = user.name,
    modifier = Modifier.size(48.dp),
    contentScale = ContentScale.Crop,
    placeholder = Placeholder.ThumbHash(user.avatarHash),
    alternative = Res.drawable.nobody, // needs kiteimage-compose-resources
    look = Look { shape = CircleShape },
)
```

Your own content for each phase:

```kotlin
KiteImage(url, contentDescription = null) { phase ->
    if (phase is ImagePhase.Failed) Button(phase.retry) { Text("Try again") }
}
```

Without any UI:

```kotlin
val result = ImageLoader.default.execute(ImageRequest(url) { size(256, 256) })
println(result.trace) // origin, steps and times
```

## Modules

| Module | Contents |
|---|---|
| `kiteimage` | What most apps need: the three modules below |
| `kiteimage-core` | The loader, its caches and the decoders of the platform. It needs no Compose |
| `kiteimage-codecs` | The formats and animations that a platform cannot read, through [ImageKodec](https://github.com/yuroyami/ImageKodec) |
| `kiteimage-compose` | `KiteImage` and everything else for Compose |
| `kiteimage-compose-resources` | Loads `Res.drawable.photo` |
| `kiteimage-heic` | HEIC on systems that cannot read it |
| `kiteimage-ktor` | Loads through your own Ktor client |
| `kiteimage-test` | `FakeImageLoader` for tests |

Every module except `kiteimage-core` and `kiteimage` connects itself. Add it, and it works. Only `kiteimage-ktor` needs a
line of code, because it needs your client.

## Documentation

- [Compose](docs/guide/compose.md): sizes, placeholders, animations, lists
- [Caching](docs/guide/caching.md): memory, disk, freshness and signed addresses
- [Loader](docs/guide/loader.md): settings, your own types, headers, errors, servers
- [Testing](docs/guide/testing.md): fixed pictures in UI tests

The desktop app in [`sample`](sample) shows most of it: `./kotlin run -m sample`.
The Android app in [`sample-android`](sample-android) also has a screen that checks every format on the phone: `./kotlin run -m sample-android -d <serial>`.

## License

Apache 2.0. See [NOTICE](NOTICE).
