# KiteImage

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="art/readme/hero-dark.svg">
    <img src="art/readme/hero-light.svg" width="960" alt="KiteImage, an image loader for Compose Multiplatform. Five pictures in different formats load one after the other, and the GIF plays.">
  </picture>
</p>

An image loader for Compose Multiplatform. It shows a picture from the network, a file or a resource with one call. [ImageKodec](https://github.com/yuroyami/ImageKodec) powers it, so formats that a system cannot read work too, and animations play.

<sub>AI tools write much of the code, tests and documentation in this project, under the
direction and review of its author.</sub>

## Install

```kotlin
implementation("io.github.yuroyami:kiteimage:0.2.0")
```

You need Kotlin 2.5.0 or later in Gradle, or Kotlin Toolchain 0.15.0 or later. Android needs API 24 or later.

## Show a picture

```kotlin
KiteImage("https://example.com/cat.jpg", contentDescription = "My cat")
```

There is no setup and no HTTP library to add.

A round avatar, with a blurred preview while it loads:

```kotlin
KiteImage(
    user.avatarUrl,
    contentDescription = user.name,
    modifier = Modifier.size(48.dp),
    contentScale = ContentScale.Crop,
    placeholder = Placeholder.ThumbHash(user.avatarHash),
    look = Look { shape = CircleShape },
)
```

A button to try again when it fails:

```kotlin
KiteImage(url, contentDescription = null) { phase ->
    if (phase is ImagePhase.Failed) Button(phase.retry) { Text("Try again") }
}
```

## What it does

- **Many formats:** JPEG, PNG, WebP, GIF, BMP, TIFF, JPEG 2000 and AVIF work on every platform. HEIC needs one more module.
- **Animations:** GIF, WebP and PNG animations play, and they can stop, seek, repeat and change their speed.
- **Small in memory:** a photo of 12 megapixels in a small avatar takes the memory of a small avatar.
- **Caching:** it keeps pictures in memory and on disk, and follows the HTTP rules of the server.
- **Clear answers:** each result says where the picture came from and what went wrong.

## Guides

- [Compose](docs/guide/compose.md): sizes, placeholders, animations, lists
- [Caching](docs/guide/caching.md): memory, disk and freshness
- [Loader](docs/guide/loader.md): settings, headers, errors, and loading without any UI
- [Testing](docs/guide/testing.md): fixed pictures in UI tests

To see it run on your computer, clone the repository and start the sample: `./kotlin run -m sample`.

## State

This is an early version, and its API can still change. It is tested on the JVM, on macOS, in a browser (Wasm) and on an
Android 15 phone. The iOS and JS parts compile, but no test has run on them yet.

Version 0.1.0 of `kiteimage` is a different library, the image codec that is now called
[ImageKodec](https://github.com/yuroyami/ImageKodec).

<details>
<summary><b>All modules</b></summary>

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

`kiteimage-ktor` needs one line of code, because it needs your client. The other extra modules work as soon as you add them.

</details>

## License

Apache 2.0. See [NOTICE](NOTICE).
