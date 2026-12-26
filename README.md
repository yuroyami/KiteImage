# KiteImage

An image loader for Kotlin Multiplatform. It is planned to be as easy as [Coil](https://github.com/coil-kt/coil), to
work the same on every platform, and to read more formats.

<sub>AI tools write much of the code, tests and documentation in this project, under the
direction and review of its author.</sub>

[![Kotlin](https://img.shields.io/badge/Kotlin-2.5.0-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![License](https://img.shields.io/badge/license-Apache--2.0-blue)](LICENSE)

## State

KiteImage is in design. There is no working code yet, and this library is not published to Maven Central.

[Issue 1](https://github.com/yuroyami/KiteImage/issues/1) holds the plan: what KiteImage promises, how it works inside,
and the order of work.

The artifact `io.github.yuroyami:kiteimage` 0.1.0 on Maven Central is not this library. It is an old version of the image
codec that is now called [ImageKodec](https://github.com/yuroyami/ImageKodec). The first version of this library will be
0.2.0.

## Planned

- One call shows a picture from an address, a file or a resource: `KiteImage(user.avatarUrl, contentDescription = user.name)`.
- A picture is decoded at the size that you show, on every platform.
- HEIC, AVIF, JPEG XL and TIFF work everywhere. ImageKodec reads them where the platform cannot.
- Animations play on every platform, with pause, seek and speed.
- A stored picture appears at once. A newer one from the server follows.
- Each result says where the picture came from, and why.

## What is in this repository

| Folder | Contents |
|---|---|
| [`api-draft`](api-draft) | The planned public API as Kotlin declarations without bodies, and examples that use it |
| [`research`](research) | Six studies of Coil, its rivals and ImageKodec, and the programs behind their measurements |

## License

Apache 2.0. See [NOTICE](NOTICE).
