# Coil 3: decoding, image types, animation, SVG, video frames and transformations

Studied at commit `a03f872` (3.8.0-SNAPSHOT, 23 December 2026). The last release is 3.7.0. Android minSdk is 24.

## How to read this report

**Evidence words.** Every claim carries one of these, or a citation that makes it obvious.

| Word | Meaning |
|---|---|
| Run | I executed it: the published Coil 3.7.0 JVM artifact with Skiko 0.156.1, on Linux x64. I compared the decode files of 3.7.0 with the studied commit: they are identical, except one line in the SVG decoder. |
| Code | Read in Coil's source at the commit. |
| Platform source | Read in the source of Skia, Skiko or Android, not executed. |
| Docs | Stated by Android's or MDN's documentation. |
| Not established | I could not confirm it. |

Nothing was run on an Android device, on Apple hardware or in a browser. Timings are rough: one low-priority core on a shared machine, best of three.

**Paths.** Citations use short prefixes.

| Prefix | Stands for |
|---|---|
| `core:` | `coil-core/src/commonMain/kotlin/coil3/` |
| `coreA:` | `coil-core/src/androidMain/kotlin/coil3/` |
| `coreN:` | `coil-core/src/nonAndroidMain/kotlin/coil3/` |
| `coreJ:` | `coil-core/src/jsCommonMain/kotlin/coil3/` |
| `coreV:` | `coil-core/src/jvmCommonMain/kotlin/coil3/` |
| `gif:` | `coil-gif/src/main/java/coil3/gif/` |
| `svg:` `svgA:` `svgN:` | `coil-svg/src/{commonMain,androidMain,nonAndroidMain}/kotlin/coil3/svg/` |
| `video:` | `coil-video/src/main/java/coil3/video/` |
| `comp:` `compA:` `compN:` | `coil-compose-core/src/{commonMain,androidMain,nonAndroidMain}/kotlin/coil3/compose/` |
| `skia:` | `https://raw.githubusercontent.com/JetBrains/skia/m156-6416302ae5/` (the Skia that Skiko 0.156.1 uses) |
| `skiko:` | `https://raw.githubusercontent.com/JetBrains/skiko/v0.156.1/skiko/` |
| `aosp:` | `https://raw.githubusercontent.com/aosp-mirror/platform_frameworks_base/main/` (main branch, so newer than any shipped release) |

Other paths are relative to the Coil repository root. A bare `:123` means a line in the file named just before it. "Skiko targets" means iOS, macOS, tvOS, desktop JVM and Linux, which share one decode path. "Web" means js and wasmJs.

## The short version

Coil is two libraries. On Android it is a careful wrapper around mature platform decoders. Everywhere else it is a thin call into Skia, and that half is weak in ways that running it makes plain:

| Off Android, Coil 3.7.0 | Measured |
|---|---|
| 12 MP phone photo stored sideways, loaded at 378x504 | peak 151.5 MB above the start, about 300 ms |
| The same photo stored upright | 46.5 MB, about 120 ms |
| The same JPEG through Skiko's own `Codec` at 1/8 size | under 1 MB, about 40 ms |
| Photo reduced to a quarter, compared with a true average | 27.1 dB; Skia's mipmaps reach 39.3 dB |
| JPEG, PNG or WebP cut in half, or a PNG with one damaged byte | success, more than half the picture transparent, and the memory cache keeps it |
| Display P3 colour `C86432` | stays `C86432`; correct sRGB is `D75D1F` |
| AVIF, HEIC, JPEG XL, TIFF, JPEG 2000 | all fail |
| Decodes running at the same time | 64 |

Two warnings for the design. First, Coil could fix most of that table itself in a few small changes (section 10.1), and its maintainer is already building animated GIF and WebP for JVM and native (section 4.6). Second, on Android the platform decoders do things that a pure Kotlin decoder cannot easily match (section 10.2). The lasting openings are in the shape of the API: what `Image`, `Decoder`, `DecodeResult` and `Transformation` cannot express.

## 1. Parity checklist

### 1.1 Artifacts and targets

| Artifact | Targets | Source |
|---|---|---|
| `coil-core`, `coil-svg` | Android, JVM, js, wasmJs, iosArm64, iosSimulatorArm64, tvosArm64, tvosSimulatorArm64, macosArm64, linuxX64, linuxArm64 | `buildSrc/src/main/kotlin/coil3/multiplatform.kt:25-105` |
| `coil-compose`, `coil-compose-core` | the same without tvOS and Linux native | `coil-compose-core/build.gradle.kts:14` |
| `coil-gif`, `coil-video` | Android only | `coil-gif/README.md:3`, `coil-video/README.md:3` |

Not supported: iosX64, macosX64, Windows native, watchOS. Off Android, `coil-core` exposes Skiko as an `api` dependency (`coil-core/build.gradle.kts:40`), which is why Compose users see Skiko version warnings (`docs/faq.md:77-113`). A core without Skiko in its public API would avoid that whole class of problem.

### 1.2 Extension points (common)

| API | Shape and default | Behaviour | Source |
|---|---|---|---|
| `Decoder` | `fun interface { suspend fun decode(): DecodeResult? }` | `null` means "let the next factory try" | `core:decode/Decoder.kt:14-22` |
| `Decoder.Factory` | `create(SourceFetchResult, Options, ImageLoader): Decoder?` | must not consume the source | `core:decode/Decoder.kt:24-46` |
| `DecodeResult` | `(image: Image, isSampled: Boolean)` | nothing else can be reported | `core:decode/DecodeResult.kt:15-19` |
| `ComponentRegistry.Builder.add(Decoder.Factory)`, `addDecoderFactories(() -> List)` | | first factory that returns a decoder wins | `core:ComponentRegistry.kt:104-113`, `:177-184` |
| `ComponentRegistry.newDecoder(result, options, imageLoader, startIndex)` | returns `Pair<Decoder, Int>?` | lets a decoder delegate to later ones | `core:ComponentRegistry.kt:97-113` |
| `ImageRequest.Builder.decoderFactory(factory)` | `null` | tried before all registered decoders | `core:request/ImageRequest.kt:604-606`, `core:intercept/EngineInterceptor.kt:117-122` |
| `DecoderServiceLoaderTarget` | `factory(): Decoder.Factory?`, `priority(): Int = 0` | automatic registration on every target, highest priority first. Marked `@InternalCoilApi`, so not a promised API for third parties | `core:util/ServiceLoaderComponentRegistry.kt:25-29`, `core:RealImageLoader.kt:270-276` |
| `ImageLoader.Builder.serviceLoaderEnabled(Boolean)` | `true` | turns that off | `core:RealImageLoader.kt:258` |
| `BlackholeDecoder`, `BlackholeDecoder.Factory(imageFactory = EMPTY_IMAGE)` | | skips decoding, for a disk-only preload | `core:decode/BlackholeDecoder.kt:17-39`, `docs/faq.md:20-33` |
| `Transformation` | abstract class: `cacheKey: String`, `suspend transform(input: Bitmap, size: Size): Bitmap` | equality by `cacheKey` | `core:transform/Transformation.kt:20-51` |
| `Svg.Parser` (experimental) | `fun interface { parse(BufferedSource): Svg }` | replaces the SVG library | `svg:Svg.kt:17-52` |
| `AnimatedTransformation` (experimental, Android) | `fun interface { transform(Canvas): PixelOpacity }` | drawn over every frame | `gif:AnimatedTransformation.kt` |
| `ExifOrientationStrategy` (Android) | `fun interface { supports(mimeType, source): Boolean }` | custom orientation policy | `coreA:decode/ExifOrientationStrategy.kt:14-22` |

Order of registered decoders: user, then service loader, then Android, JVM, Apple, common (`core:RealImageLoader.kt:55-62`).

Events for this area: `decodeStart`, `decodeEnd` (its result may be `null`), `transformStart`, `transformEnd` (`core:EventListener.kt:92-129`).

### 1.3 Size, scale and precision

| API | Behaviour | Source |
|---|---|---|
| `Size(width, height)`, `Size.ORIGINAL` | each side is `Dimension.Pixels` (above 0) or `Dimension.Undefined` | `core:size/Dimension.kt:9-33` |
| `Scale.FILL` / `Scale.FIT` | at least / at most the requested sides. Default `FIT` | `core:size/Scale.kt:14-29`, `core:request/ImageRequest.kt:228` |
| `Precision.EXACT` / `INEXACT` | `INEXACT` never upscales, and accepts a larger cached image. Default `EXACT`; `INEXACT` for `ImageView`, for Compose and when the size is original | `core:size/Precision.kt:10-29`, `coreA:request/RequestService.android.kt:133-151` |
| `DecodeUtils.computeDstSize` | target clipped to `maxBitmapSize`; an undefined side becomes `Int.MIN_VALUE` for `FILL` and `Int.MAX_VALUE` for `FIT` | `core:decode/DecodeUtils.kt:167-197` |
| `DecodeUtils.computeSizeMultiplier` | Int, Float and Double overloads; those without `maxSize` are deprecated | `core:decode/DecodeUtils.kt:54-159` |
| `DecodeUtils.calculateInSampleSize` | largest power of two that keeps the image at least as large as the target | `core:decode/DecodeUtils.kt:20-33` |
| `ImageView` scale types | `CENTER` and `MATRIX` load at original size | `coreA:request/RequestService.android.kt:108-121` |
| Compose `ContentScale` | `Fit` and `Inside` give `FIT`; all others, including `None`, give `FILL` | `comp:internal/utils.kt:177-181` |

### 1.4 Options that reach the decoder

"Both" means the option exists on `ImageRequest.Builder` and on `ImageLoader.Builder`. The last column matters most: an option that changes pixels but is not in the memory cache key can return the wrong cached picture.

| Option | Where | Default | Who honours it | In the memory key |
|---|---|---|---|---|
| `transformations(...)` | request | empty | engine, all platforms | yes (`core:request/imageRequests.kt:42-48`) |
| `allowConversionToBitmap` | both | `true` | engine: may an animated or vector image be flattened for a transformation | no (`core:request/imageRequests.kt:134-151`) |
| `maxBitmapSize` | both | 4096x4096 | all decoders except `GifDecoder`; not `BitmapFetcher` | no (`core:request/imageRequests.kt:74-92`) |
| `decoderCoroutineContext` | both | `Dispatchers.IO`; `Dispatchers.Default` on the web | engine | no (`core:ImageLoader.kt:265-272`) |
| `bitmapConfig` (Android) | both | `HARDWARE` on API 26+, else `ARGB_8888` | bitmap, GIF, video and drawable decoders; not SVG | no, only hardware or not is checked (`coreA:request/imageRequests.android.kt:125-142`, `coreA:request/RequestService.android.kt:201-208`) |
| `allowHardware` (Android) | both | `true` | engine turns `HARDWARE` into `ARGB_8888` | checked on read (`coreA:request/imageRequests.android.kt:299-316`) |
| `colorSpace` (Android, API 26+) | both | none, keep the source's | `BitmapFactoryDecoder`, `StaticImageDecoder`, `AnimatedImageDecoder` | no (`coreA:request/imageRequests.android.kt:152-171`) |
| `premultipliedAlpha` (Android) | both | `true` | the two static decoders; `AnimatedImageDecoder` ignores it | no (`coreA:request/imageRequests.android.kt:183-200`) |
| `allowRgb565` (Android) | both | `false` | JPEG in `BitmapFactoryDecoder`; a low-memory hint in `ImageDecoder`; opaque GIFs in `GifDecoder`. Forced off with transformations or `ALPHA_8` | no (`coreA:request/imageRequests.android.kt:329-346`, `coreA:request/RequestService.android.kt:162-167`) |
| `allowPartialImage` (Android) | both | `true` | `StaticImageDecoder` only | no (`coreA:request/imageRequests.android.kt:268-285`, `coreA:decode/StaticImageDecoder.kt:88`) |
| `bitmapFactoryMaxParallelism` (Android) | loader | 4 | shared by the two static decoders | n/a (`coreA:imageLoaders.android.kt:21-29`) |
| `bitmapFactoryExifOrientationStrategy` (Android) | loader | `RESPECT_PERFORMANCE` | `BitmapFactoryDecoder`; any other value also switches `ImageDecoder` off | n/a (`coreA:imageLoaders.android.kt:38-45`, `coreA:RealImageLoader.android.kt:104-108`) |
| `imageDecoderEnabled` (Android) | loader | `true` | use `ImageDecoder` on API 29+ | n/a (`coreA:imageLoaders.android.kt:54-61`) |
| `repeatCount` (`coil-gif`) | both | infinite (-1); `ENCODED_LOOP_COUNT` = -2 on API 28+ | both animated decoders | no (`gif:imageRequests.kt:22-49`) |
| `animatedTransformation` (`coil-gif`, experimental) | request | `null` | both animated decoders | no (`gif:imageRequests.kt:57-76`) |
| `onAnimationStart`, `onAnimationEnd` (`coil-gif`) | request | `null` | both animated decoders | no (`gif:imageRequests.kt:81-112`) |
| `css(String?)` (`coil-svg`, **Android only**) | request | `null` | `SvgDecoder` | yes (`svgA:imageRequests.android.kt:12-15`) |
| `videoFrameIndex(Int)` (API 28+) | request | -1 | `VideoFrameDecoder` | yes (`video:imageRequests.kt:23-41`) |
| `videoFrameMillis`, `videoFrameMicros(Long)` | request | -1 | `VideoFrameDecoder` | yes (`video:imageRequests.kt:68-92`) |
| `videoFramePercent(Double)`, 0 to 1 | request | -1.0 | `VideoFrameDecoder` | yes (`video:imageRequests.kt:103-118`) |
| `videoFrameOption(Int)` | request | `OPTION_CLOSEST_SYNC` | `VideoFrameDecoder` | yes (`video:imageRequests.kt:130-150`) |
| `preferVideoFrameEmbeddedThumbnailKey(Boolean)` | request | `false` | `VideoFrameDecoder` | yes (`video:imageRequests.kt:49-60`) |

Every option also has a getter on `ImageRequest` and `Options` and an `Extras.Key`. One gap: the embedded thumbnail option has no `ImageRequest` getter (`video:imageRequests.kt:54-57`).

`Options` itself carries `context`, `size`, `scale`, `precision`, `diskCacheKey`, `fileSystem`, three cache policies and `extras` (`core:request/Options.kt:19-75`).

### 1.5 Decoders

| Decoder | Platforms | Parameters and defaults | Takes the image when |
|---|---|---|---|
| `BitmapFactoryDecoder` | Android 24+ | `parallelismLock = Semaphore(Int.MAX_VALUE)`, `exifOrientationStrategy = RESPECT_PERFORMANCE`; the `Factory` default is `Semaphore(4)` | always, as the last resort (`coreA:decode/BitmapFactoryDecoder.kt:32-37`, `:173-190`) |
| `StaticImageDecoder` | Android 29+ | `Factory(parallelismLock = Semaphore(4))` | the config is `ARGB_8888` or `HARDWARE`, and the source is a system file, asset, seekable content URI, resource of the same package, or `ByteBuffer` (`coreA:decode/StaticImageDecoder.kt:105-168`) |
| `SkiaImageDecoder` | all others | none | always (`coreN:decode/SkiaImageDecoder.kt:23-32`) |
| `BlackholeDecoder` | all | `imageFactory` | always, when chosen |
| `AnimatedImageDecoder` | Android 28+ | `enforceMinimumFrameDelay = SDK_INT < 34` | GIF, animated WebP; animated HEIF on 30+ (`gif:AnimatedImageDecoder.kt:49-54`, `:160-164`) |
| `GifDecoder` | Android 24+ | `enforceMinimumFrameDelay = true` | GIF (`gif:GifDecoder.kt:31-35`, `:82`) |
| `SvgDecoder` | all | `parser = Svg.Parser.DEFAULT`, `density = NO_DENSITY`, `useViewBoundsAsIntrinsicSize = true`, `renderToBitmap = true`; deprecated `scaleToDensity = false` | MIME `image/svg+xml`, or `<svg` in the first 1024 bytes (`svg:SvgDecoder.kt:40-66`, `:134-175`) |
| `VideoFrameDecoder` | Android 24+ | none | MIME starts with `video/` (`video:VideoFrameDecoder.kt:271-285`) |

Public format checks, all without consuming the source: `DecodeUtils.isGif`, `isWebP`, `isAnimatedWebP`, `isHeif`, `isAnimatedHeif` (Android, `gif:decodeUtils.kt:26-67`) and `isSvg` (common, `svg:decodeUtils.kt:17-34`).

### 1.6 Sources

| API | Behaviour | Source |
|---|---|---|
| `ImageSource(file, fileSystem, diskCacheKey, closeable, metadata)`, `ImageSource(source, fileSystem, metadata)` | the two factory functions | `core:decode/ImageSource.kt:23-42` |
| `source()`, `sourceOrNull()` | a buffered stream; repeated calls return the same one, there is no rewind | `core:decode/ImageSource.kt:112-116` |
| `file()`, `fileOrNull()` | `file()` copies a stream to a temporary file, deleted on `close()` | `core:decode/ImageSource.kt:160-182` |
| `ImageSource.Metadata` | open for custom subclasses | `core:decode/ImageSource.kt:47-98` |
| `AssetMetadata`, `ContentMetadata`, `ResourceMetadata` | Android; let the platform decoder open the original instead of a copy | `coreA:decode/ImageSource.kt:10-29` |
| `ByteBufferMetadata` (experimental) | JVM and Android | `coreV:decode/ImageSource.kt:9-12` |
| `MediaSourceMetadata` | Android video | `video:MediaDataSourceFetcher.kt:78` |
| `DataSource` | `MEMORY_CACHE`, `MEMORY`, `DISK`, `NETWORK` | `core:decode/DataSource.kt` |

### 1.7 Fetchers that shape decoding

| Data | What happens | Source |
|---|---|---|
| `Bitmap` | wrapped as it is: no resize, no `maxBitmapSize` | `core:fetch/BitmapFetcher.kt:9-27` |
| `ByteArray` | copied into an okio buffer, no MIME type | `core:fetch/ByteArrayFetcher.kt:14-23` |
| `ByteBuffer` (JVM, Android) | read without a copy, no MIME type | `coreV:fetch/ByteBufferFetcher.kt:19-29` |
| `data:` URI | only `;base64,`; other forms throw | `core:fetch/DataUriFetcher.kt:19-41` |
| `Drawable`, XML resource | vectors are rasterised at the request size; other XML drawables stay live and are not shared | `coreA:fetch/DrawableFetcher.kt:20-38`, `coreA:fetch/ResourceUriFetcher.kt:45-69` |
| Resource id or `android.resource://pkg/123` | other packages work; name-based URIs were removed | `coreA:fetch/ResourceUriFetcher.kt:31-43`, `docs/upgrading_to_coil3.md:55` |
| `content://` | contact photos; on API 29+ album thumbnails are asked for at the request size | `coreA:fetch/ContentUriFetcher.kt:30-89` |
| `file:///android_asset/` | asset streams | `coreA:fetch/AssetUriFetcher.kt:20-32` |
| `MediaDataSource` | needs an explicit `decoderFactory`, see 8.2.4 | `video:MediaDataSourceFetcher.kt:21-33` |
| `blob:` URL (web) | since 3.6.0 | `coreJ:fetch/BlobUriFetcher.kt` |

MIME types come from the fetcher or from an extension table that knows `avif`, `avifs`, `heic`, `heif`, `webp`, `svg`, `svgz`, `ico`, `tif`, `psd`, many RAW types and many video types, but not `jxl`, `jp2`, `jxr` or `apng` (`core:util/mimeTypes.kt:35-173`). Off Android there is no system table behind it.

### 1.8 Image types and conversions

| API | Platforms | Notes | Source |
|---|---|---|---|
| `Image { size, width, height, shareable, draw(Canvas) }` | all | -1 means "no intrinsic size" | `core:Image.kt:8-45` |
| `BitmapImage` | all | wraps the platform bitmap | `coreA:Image.android.kt:58-75`, `coreN:Image.nonAndroid.kt:68-92` |
| `ColorImage(color, width = -1, height = -1, size = 0, shareable = true)` | all | | `core:ColorImage.kt:12-25` |
| `DrawableImage` with `SizeProvider` | Android | `Drawable.asImage()` is not shareable unless it is a `BitmapDrawable` | `coreA:Image.android.kt:77-137` |
| `SvgImage` | all | only with `renderToBitmap = false` | `svgA:SvgImage.android.kt:11-27`, `svgN:SvgImage.nonAndroid.kt:10-30` |
| `MovieDrawable(movie, config = ARGB_8888, scale = FIT)` | Android | `start`, `stop`, `isRunning`, repeat count, animated transformation, alpha, colour filter, callbacks | `gif:MovieDrawable.kt:33-298` |
| `ScaleDrawable(child, scale = FIT)` | Android | wraps `AnimatedImageDrawable` so that it fills its bounds | `coreA:size/ScaleDrawable.kt:21-133` |
| `ImageDrawable` | Android | result of `Image.asDrawable(resources)` for custom images | `coreA:Image.android.kt:142-160` |
| `Bitmap.asImage(shareable = true)`, `Image.toBitmap(width, height)` | all | Android adds a `Config`; the others add colour type, alpha type and colour space | `coreA:Image.android.kt:28-55`, `coreN:Image.nonAndroid.kt:20-65` |
| `Image.asPainter(context, filterQuality)` | Compose | the reverse does not exist by design (`docs/getting_started.md:102-103`) | `comp:ImagePainter.kt:39`, `compA:ImagePainter.android.kt:16-32`, `compN:ImagePainter.nonAndroid.kt:14-23` |

### 1.9 Built-in transformations

| Transformation | Platforms | Behaviour | Source |
|---|---|---|---|
| `CircleCropTransformation()` | **Android only** | centre crop to the smaller side | `coreA:transform/CircleCropTransformation.kt:15-27` |
| `RoundedCornersTransformation(topLeft, topRight, bottomLeft, bottomRight)` or `(radius)` | **Android only** | crops to exactly the request size, may upscale, then rounds | `coreA:transform/RoundedCornersTransformation.kt:33-90` |

Blur and grayscale were removed in 2.0 (`CHANGELOG.md:573`). The changelog says "Support `Transformation`s on all multiplatform targets" (`CHANGELOG.md:212`); that is true of the interface only, since no implementation ships off Android.

### 1.10 Where the docs and the code disagree

| Statement | Reality |
|---|---|
| "If either dimension is Undefined, `Options.scale` is always `Scale.FIT`" (`core:size/Dimension.kt:30`) | False. The request's scale is passed on unchanged, and Compose produces `FILL` with an undefined side in ordinary layouts. This causes the fault in 8.1.1. |
| "Coil detects SVGs by looking for the `<svg ` marker in the first 1 KB" (`coil-svg/README.md:9`) | It looks for `<svg` without the space, and only if the file starts with `<` after an optional byte order mark and whitespace (`svg:decodeUtils.kt:17-34`). |
| `ResourceMetadata.density` "containing the density of a resource" | Written, never read (`coreA:fetch/ResourceUriFetcher.kt:77`). |
| Supported platforms list in `docs/upgrading_to_coil3.md:28` | Omits tvOS and Linux native. |

## 2. Format matrix

### 2.1 What is decoded, and does it move

The Skiko column was run on the JVM. iOS, macOS, tvOS and Linux native use the same Coil code and the same Skia build flags, so I expect the same results there, but did not run them. Cells without a mark come from Coil's code together with the source of the platform decoder.

| Format | Android | Skiko targets | Web |
|---|---|---|---|
| JPEG | yes, all API levels | yes (Run) | yes |
| PNG | yes | yes (Run) | yes |
| PNG, 16 bits per channel | kept as `RGBA_F16` on API 26+ (device test `AndroidDecoderTest.kt:332`) | reduced to 8 bits (Run) | reduced to 8 bits |
| APNG | first picture only | first picture only (Run) | first picture only |
| GIF | first picture; **animated with `coil-gif`** | first picture only (Run) | first picture only |
| WebP, still | yes | yes (Run) | yes |
| WebP, animated | **animated with `coil-gif` on API 28+** | first picture only (Run) | first picture only |
| AVIF, still | API 31+ for 8-bit; 10-bit is optional per device (Docs) | **no** (Run) | **no**, although browsers can decode it, see 8.2.1 |
| AVIF, animated | not recognised as animated, treated as a still | no (Run) | no |
| HEIC / HEIF, still | API 28+, "device optional" (Docs) | **no** (Run), even on Apple systems whose own decoder can | no |
| HEIF sequence | animated with `coil-gif` on API 30+, if the major brand is `msf1`, `hevc` or `hevx` | no | no |
| JPEG XL | no evidence of platform support | no (Run) | no |
| JPEG 2000 | no | no (Run) | no |
| TIFF | no | no (Run) | no |
| BMP | yes | yes (Run) | yes |
| ICO | yes | yes, the largest entry (Run) | size is read through Skia; the browser's own support decides |
| DNG and camera RAW | not established | compiled in, not run (`skia:gn/skia.gni:181`) | no, switched off in the build |
| SVG | with `coil-svg`, through AndroidSVG | with `coil-svg`, through Skia, with gaps, see 5.1 | same as Skiko |
| SVGZ | only with the MIME type `image/svg+xml` | no | no |
| PDF | no | no | no |
| Video frame | with `coil-video` | no | no |

Why the Skiko column has these gaps: the Skia build has AVIF, HEIF and JPEG XL switched off (`skia:gn/skia.gni:50`, `:68`, `:73`), the PNG codec states that it does not support APNG (`skia:src/codec/SkPngCodec.cpp:971`), and Skiko never registers Apple's system decoder as a fallback (`skiko:src/nativeJsMain/cpp/Image.cc` calls Skia's default loader directly; `skia:src/codec/SkImageGenerator_FromEncoded.cpp:35-45` would use a registered one).

Android sources: https://developer.android.com/media/platform/supported-formats and https://developer.android.com/reference/android/graphics/ImageDecoder. They list no JPEG XL, APNG, TIFF or JPEG 2000.

### 2.2 How each path treats the pixels

| | Android `BitmapFactory` | Android `ImageDecoder` | Skiko targets | Web |
|---|---|---|---|---|
| Used for | API 24-28; on 29+ for special configs, plain streams, or when `ImageDecoder` is off | API 29+ | everything | everything |
| Shrinks while decoding | yes, by a power of two, see 2.3 | yes, by the nearest size the codec offers | **no**: full size, then scaled | the browser decides |
| Final resize filter | bilinear (`aosp:libs/hwui/jni/BitmapFactory.cpp:592-595`) | bilinear (`aosp:libs/hwui/hwui/ImageDecoder.cpp:497`) | **nearest neighbour**, no mipmaps (Run) | browser, `resizeQuality: 'high'` (`coreJ:decode/WebWorker.kt:65-69`) |
| Orientation, JPEG | by Coil, in a second bitmap | by the platform | by Skia, in two extra buffers (Run) | by the browser |
| Orientation, WebP | by Coil | by the platform | by Skia (Run) | by the browser |
| Orientation, PNG | ignored unless `RESPECT_ALL` | ignored (device test `AndroidDecoderTest.kt:285-300`) | ignored (Run) | applied, where the browser does |
| Colour profile | kept and tagged on the bitmap | same | **dropped** (Run) | converted to sRGB |
| Bit depth | `RGBA_F16` for deep sources on 26+ | platform's choice | 8 bits | 8 bits |
| Ultra HDR gain map | kept on API 34+, lost if Coil rotates or transforms | kept on 34+ unless the low-memory hint is on | dropped | dropped |
| Cut-off file | accepted | accepted by default, `allowPartialImage(false)` refuses it | accepted silently (Run) | the browser decides |

The same PNG with an orientation tag therefore shows upright in a browser and sideways everywhere else.

Gain map facts are from platform source: `aosp:libs/hwui/jni/BitmapFactory.cpp:609-662` and `aosp:libs/hwui/jni/ImageDecoder.cpp:362-368`. Coil never mentions gain maps, HDR or wide gamut anywhere in its code or docs. It keeps them only when it happens not to touch the bitmap: its rotation (`coreA:decode/ExifUtils.kt:59-68`) and all transformations draw into a new bitmap, which has no gain map.

### 2.3 How far each format shrinks during decoding on Android

| Format | How (platform source) |
|---|---|
| JPEG | natively to 1/2, 1/4 or 1/8, sharp and cheap |
| WebP, still | natively to any size |
| PNG, BMP, ICO | rows and columns are skipped, so memory is saved but fine detail aliases |
| GIF | to a whole fraction (1/2, 1/3, ...), by skipping; a full-size index buffer stays |
| WebP, animated | never (`skia:src/codec/SkAndroidCodec.cpp:190-196`, "Cannot downscale animated webp") |
| HEIF, AVIF | through `MediaCodec` in the current main branch; which releases ship that is not established |

The grouping is in `skia:src/codec/SkAndroidCodec.cpp:53-71`.

### 2.4 What I could not confirm

- The first Android release that animates AVIF, and whether any does so through `ImageDecoder.decodeDrawable`.
- What `BitmapFactory` returns for animated WebP below API 28.
- Per-device HEIC support. Coil's own test comments disagree ("not supported before API 30" against "only supported on API 29+"), and its large HEIC test is skipped on API 32 and later with "Figure out why this fails on recent emulators" (`AndroidDecoderTest.kt:145`, `:365-369`).
- Whether HEIC is rotated twice on the `BitmapFactory` path (once by the platform from the container, once by Coil from EXIF).
- RAW formats on any platform.
- Any browser behaviour by execution.

## 3. How each decoder works

### 3.1 The shared path

1. `EngineInterceptor` checks the memory cache, then switches to `fetcherCoroutineContext` (`core:intercept/EngineInterceptor.kt:66-75`).
2. The fetched source is decoded in `decoderCoroutineContext` (`:129-131`). Both contexts default to `Dispatchers.IO`, so up to 64 threads on JVM, Android and native.
3. The engine asks factories in order. `null` from `decode()` moves on to the next one; **an exception ends the request** (`:195-209`).
4. The source is always closed (`:141-144`).
5. Transformations and `prepareToDraw()` run in the fetcher context (`:147-148`).

Nothing in this path limits how many decodes run. Each decoder has to do that itself, and only two do. With a custom decoder that sleeps, 200 requests ran 64 at a time (Run).

### 3.2 Peak memory at a glance

For a 12.2 MP photo (4032x3024, 46.5 MB as 32-bit pixels) shown at about 1080 px wide (3.3 MB):

| Path | Buffers alive at the peak | Peak |
|---|---|---|
| Android 29+, file source | reduced decode buffer (2016x1512) + output; + a graphics buffer when `HARDWARE` | about 15 to 18 MB (computed) |
| Android 24-28, `FIT` | the same | about 15 to 18 MB (computed) |
| Android, `BitmapFactory`, `FILL` with one unbounded side | **full size** + output | about 50 MB (computed), see 8.1.1 |
| Android, `BitmapFactory`, rotated by EXIF | the above, then output twice | adds one output |
| Skiko targets, upright | encoded bytes twice + full size + output | 46.5 MB for a small target (Run) |
| Skiko targets, rotated | encoded bytes twice + **three** full-size buffers + output | 151.5 MB for a small target (Run) |
| Web | browser's own decode + `ImageBitmap` + canvas + `ImageData` + the copy in wasm memory | four output-size buffers plus the browser's decode |

A 48 MP photo is four times that: 186 MB upright and about 560 MB rotated off Android (computed from the same buffer counts).

### 3.3 `BitmapFactoryDecoder`

- **Reading.** Streams. It reads the header through `peek()` for the bounds (`coreA:decode/BitmapFactoryDecoder.kt:47-51`), again through `peek()` for EXIF (`:54`), then decodes from the start (`:69-71`). Every byte that a peek touches stays in okio's buffer.
- **Sample size.** `computeDstSize` gives the target after `maxBitmapSize` (`:127-133`). `calculateInSampleSize` gives a power of two (`:136-142`). The rest is a fractional scale that Coil smuggles in through `inDensity` and `inTargetDensity`, using `Int.MAX_VALUE` as the base for precision (`:159-170`), then it repairs the bitmap's density (`:80`).
- **Precision.** `INEXACT` caps the fractional scale at 1.0 (`:155-157`). `EXACT` may upscale.
- **Config.** Rotated images are forced to software (`:96-98`); `RGB_565` only for JPEG (`:101-103`); deep sources become `RGBA_F16` unless hardware (`:106-108`).
- **Orientation.** androidx `ExifInterface` for JPEG, WebP, HEIC and HEIF by default (`coreA:decode/ExifOrientationStrategy.kt:42-49`). Coil then draws into a second bitmap and recycles the first (`coreA:decode/ExifUtils.kt:37-70`).
- **Parallelism.** A semaphore, 4 by default, shared with `StaticImageDecoder` through the loader (`coreA:RealImageLoader.android.kt:88-101`).
- **Cancellation.** `runInterruptible` (`:40`). An interrupt is noticed only while reading the stream, not inside the native decode.
- **Errors.** `BitmapFactory` swallows stream exceptions, so Coil catches and rethrows them (`:192-206`).

### 3.4 `StaticImageDecoder`

- **Reading.** From a file descriptor or a direct source where possible (`coreA:decode/StaticImageDecoder.kt:131-168`); otherwise its factory returns `null` and `BitmapFactory` takes over.
- **Size.** `setTargetSize` with rounded sides (`:55-75`). The platform picks the closest reduced decode, then scales with a bilinear filter through a temporary heap buffer (`aosp:libs/hwui/hwui/ImageDecoder.cpp:419-497`, which carries its own FIXME about that memory).
- **Settings.** Hardware or software allocator, low-memory hint, colour space, unpremultiplied (`:87-103`).
- **Parallelism.** The same semaphore (`:42`).
- **Cancellation.** None: there is no `runInterruptible` around the decode (`:42-45`), so a cancelled request holds its permit until the decode ends.

### 3.5 Hardware bitmaps

Default config on API 26+ (`coreA:util/utils.android.kt:82-86`). The rules (`coreA:util/hardwareBitmaps.kt`):

- API 24-25: never (`:14-18`).
- API 26-27: only if both sides are over 100 px (`:45-56`), the device is not on a block list (`:115-214`), and the process has fewer than 800 open file descriptors. That count is read by listing `/proc/self/fd`, at most every 30 decodes or 30 seconds (`:59-88`).
- API 28+: always, except one blocked device on API 33 (`:216`).
- Never with transformations, an unaccelerated view, or `allowHardware(false)` (`coreA:request/RequestService.android.kt:201-259`).

### 3.6 `SkiaImageDecoder` on Skiko targets

The whole decoder is short enough to state (`coreN:decode/SkiaImageDecoder.kt:17-54`, `coreN:util/utils.nonAndroid.kt:24-73`):

1. Read the entire file into a `ByteArray`. Skiko copies it again (`skiko:src/jvmMain/cpp/common/Image.cc:59-64`, `skiko:src/nativeJsMain/cpp/Image.cc:56-59`).
2. `Image.makeFromEncoded(bytes)`, which only parses the header.
3. Allocate the output with `allocN32Pixels(width, height)`: 8 bits per channel, no colour space, and the Boolean result ignored (`coreN:util/utils.nonAndroid.kt:55`).
4. `drawImageRect` with `SamplingMode.DEFAULT` (`:57-70`). This is where Skia decodes the full image and then picks the nearest pixel.
5. Close the image.

- **Three buffers when rotated.** Skia decodes into a temporary buffer (`skia:src/codec/SkPixmapUtilsPriv.h:29-50`), copies it again because it is mutable, then draws the turned picture into the final one (`skia:src/codec/SkPixmapUtils.cpp:24-40`).
- **The raster outlives the decode.** It is stored in Skia's process-wide cache. After Coil returned a 200x150 result and closed the image, the cache still held 45.8 MB; it dropped to 0.3 MB only when the next image was drawn (Run). The cache's 32 MB limit does not prevent this: an entry that is in use cannot be removed (`skia:src/core/SkBitmapCache.cpp:105-108`), and the cache looks again only when something else uses it (`skia:src/core/SkResourceCache.cpp:214-238`).
- **Rounding.** Sides are truncated with `.toInt()` (`coreN:util/utils.nonAndroid.kt:51-52`), while Android rounds.
- **Parallelism.** No limit. **Cancellation.** None: one native call (`coil-core/src/jvmMain/kotlin/coil3/decode/SkiaImageDecoder.jvm.kt:5-8`).

### 3.7 js and wasmJs

1. The whole file is a `ByteArray` in wasm or js memory.
2. **On the main thread**, Kotlin parsers read the size of PNG, JPEG and WebP; any other format is opened with Skia just to learn its size (`coreJ:decode/SkiaImageDecoder.jsCommon.kt:64-78`).
3. The bytes are transferred to one shared web worker, built from a blob URL (`coreJ:decode/WebWorker.kt:101-106`, `:138-143`, `:195-198`).
4. The worker calls `createImageBitmap` with the target size, draws the result on an `OffscreenCanvas`, reads it back with `getImageData` and transfers the buffer (`:59-97`).
5. The main thread copies the pixels into wasm memory as unpremultiplied RGBA, sRGB (`:146-172`).

- **Orientation** is left to the browser; Coil only needs to know whether to swap the sides, and probes the browser with tiny images to find out (`coreJ:decode/SkiaImageDecoder.jsCommon.kt:284-315`).
- **Cancellation** skips the steps after `createImageBitmap`, not the browser's decode itself (`coreJ:decode/WebWorker.kt:54-57`, `:70-75`).
- **Parallelism.** No limit; messages interleave inside the one worker.
- **Minimum browsers** by MDN data: Chrome 69, Firefox 105, Safari 16.4, set by `OffscreenCanvas` 2D. A content security policy must allow blob workers.

## 4. Animated images

### 4.1 Who plays what

| Platform | GIF | Animated WebP | Animated HEIF | APNG, animated AVIF |
|---|---|---|---|---|
| Android 24-27 | `GifDecoder`, on the old `android.graphics.Movie` | not animated | no | no |
| Android 28-29 | `AnimatedImageDecoder`, on `ImageDecoder` | same | no | no |
| Android 30+ | same | same | same | no |
| Everything else | first picture, or an error if Skia cannot read the file | same | error | first picture / error |

The service loader picks one of the two decoders by API level. A platform with no animated decoder gives no warning: the request succeeds with a still picture.

### 4.2 `AnimatedImageDecoder` (API 28+)

- Decodes through `ImageDecoder.decodeDrawable` inside `runInterruptible` (`gif:AnimatedImageDecoder.kt:56-104`). It does not use the shared semaphore, so any number may run at once.
- **Reads the whole file into memory on API 28-33.** To enforce the minimum frame delay it wraps the source in a rewriting stream, which throws away the file path, so every GIF is copied into a direct `ByteBuffer` (`gif:internal/FrameDelayRewritingSource.kt:94-108`, `gif:AnimatedImageDecoder.kt:59-62`).
- **Resizing.** `setTargetSize` is called, and the result says `isSampled = true` (`:69-91`). In the platform, GIF frames shrink only by whole fractions and animated WebP frames do not shrink at all (section 2.3); the rest is a scaling matrix at draw time. So the reported state is not what is in memory.
- **Memory.** Android itself counts 3 frame buffers per drawable, 4 when a frame has to be restored (`aosp:libs/hwui/jni/AnimatedImageDrawable.cpp`). Coil's estimate is one frame of the target size (`coreA:Image.android.kt:110-119`).
- **Timing.** One process-wide thread decodes one frame ahead (`aosp:libs/hwui/hwui/AnimatedImageThread.cpp`). The platform's current code turns GIF delays of 10 ms or less into 100 ms (`aosp:libs/hwui/hwui/AnimatedImageDrawable.cpp:334-341`). Coil does the same by rewriting the file below API 34.
- Ignores `allowPartialImage` and `premultipliedAlpha` (`gif:AnimatedImageDecoder.kt:106-121`).
- Wrapped in a `ScaleDrawable`, because `AnimatedImageDrawable` does not fill its bounds (`gif:AnimatedImageDecoder.kt:143`).

### 4.3 `GifDecoder` and `MovieDrawable` (API 24-27)

- Ignores size and `maxBitmapSize` (`gif:GifDecoder.kt:37-71`).
- The platform decodes every frame up front and keeps all index buffers plus two 32-bit bitmaps (`aosp:libs/hwui/jni/GIFMovie.cpp:40`, `:59`, `:381`). Frames are composed during `draw`, on the UI thread (`:405`).
- It asks for another draw on every draw, so it runs at display rate even for a 5 fps GIF (`gif:MovieDrawable.kt:87-88`).
- With an `AnimatedTransformation`, its software bitmap is sized to the whole canvas (`gif:MovieDrawable.kt:74-80`, `:292`). In Compose the canvas is the window or layer, not the image.
- Has start, stop, repeat count and callbacks. No pause, seek or speed. `start()` restarts from the first frame (`:260-271`).

### 4.4 Repeat count

- Default is infinite. **The loop count written in the file is ignored** unless the app sets `ENCODED_LOOP_COUNT`, which throws below API 28 (`gif:imageRequests.kt:22-49`).
- `repeatCount(n)` plays n+1 times (`gif:MovieDrawable.kt:148-150`).

### 4.5 Control, sharing and transformations

**Control.** Nothing in common code. `Image` has no playback concept (`core:Image.kt:8-45`). On Android the app must dig the `Animatable` out of the result. Animations start as soon as they are shown (`compA:ImagePainter.android.kt:25-29` through Accompanist's `DrawablePainter`, `coreA:target/GenericViewTarget.kt:35-56`). In Views they pause with the lifecycle.

**Sharing and memory cache.** A `Drawable` holds its own playback position, so Coil marks it as not shareable and never caches it (`coreA:Image.android.kt:81`, `core:memory/MemoryCacheService.kt:209-214`). A GIF that scrolls out and back in a list is decoded again, and starts again from the first frame. Ten copies on screen are ten decoders.

**Transformations.** A normal `Transformation` turns the animation into a still of its first frame (`core:transform/Transformation.kt:14-16`). `allowConversionToBitmap(false)` keeps it moving and drops the transformation. `AnimatedTransformation` draws over each frame, but only on Android, and gives neither the pixels nor the frame index (`gif:AnimatedTransformation.kt`). `CircleCropTransformation` cannot be used on both.

**Crossfade** forwards start, stop and callbacks to the inner drawable (`coreA:transition/CrossfadeDrawable.kt:214-242`).

**Compose off Android.** A custom animated `Image` would not move even if someone wrote one: `ImagePainter` calls `image.draw` and never invalidates (`comp:ImagePainter.kt:17-36`). It can only move by reading Compose state inside `draw`, which the draft below does.

### 4.6 What is coming: draft pull request #3670

Read at https://github.com/coil-kt/coil/pull/3670 on branch `colin/gif-multiplatform`; file names in the table are from that branch. Opened by Coil's maintainer on 14 November 2026, still a draft, with commits until about 16 December.

| Point | What the draft does |
|---|---|
| Formats and targets | GIF and animated WebP on JVM, iOS, macOS, tvOS, Linux. **Not js or wasmJs**; the author writes that this "introduces a lot of extra performance difficulties and isn't ready to ship". No APNG, AVIF or HEIF |
| API | `AnimatedSkiaImageDecoder(source, options, bufferedFramesCount = 2, timeSource)`; `AnimatedSkiaImage` with `start()`, `stop()`, `isRunning()`, `close()`; `repeatCount`, `animatedTransformation` and callbacks move to common code |
| Playback state | lives inside the image, so `shareable = false`: still not cached, still one decoder per display (`AnimatedSkiaImage.kt:84-85`) |
| Control | `start()` always restarts from the first frame. No pause and resume, seek or speed (`:164-232`) |
| Drawing | a frame that is not ready is **decoded inside `draw`**, on the UI thread (`:409-437`), and `draw` waits for a decode that is already running (`:511`) |
| Whole file | read into memory first (`AnimatedSkiaImageDecoder.kt:52`) |
| Resizing | honours size, scale, precision and `maxBitmapSize`; its resize step also uses nearest neighbour (`WorkingBitmaps.kt:71-79`) |
| Lifetime | nothing in the draft closes the image when it leaves a composition |

A tester reports in the thread that reused frame bitmaps show wrong frames under `Modifier.clip` or `animateItem()`, because a recorded graphics layer still points at pixels that have since been overwritten. Any design that recycles frame buffers has to solve this.

An older request for iOS support, issue #2347, has been open since 1 July 2024.

## 5. SVG and video

### 5.1 SVG

**Pipeline.** `SvgDecoder` parses the source, works out a size, sets the document's view box and size, and by default draws it into an ordinary bitmap (`svg:SvgDecoder.kt:68-132`).

| Question | Answer |
|---|---|
| At what size? | the request's size under the usual scale rules; at original size, the document's own size times the density; 512 px when the document has no size (`:83-93`) |
| Re-rendered when the view grows? | no. The request keeps its first size, in Compose as well (`comp:ConstraintsSizeResolver.kt:36-49`), and the bitmap is stretched |
| Can it stay vector? | `renderToBitmap = false` returns an `SvgImage` that draws the document directly. It is reported as 2 KB whatever its content (`svg:internal/utils.kt:13-16`), its size is fixed at decode time, and on Android it is drawn at the wrong size, see 8.2.3 |
| Bitmap options | always 32-bit software on Android; `bitmapConfig` and `allowHardware` have no effect (`svg:SvgDecoder.kt:124-126`) |
| Styling | `css(...)`, Android only. The Skia side marks options as unsupported (`svgN:internal/parseSvg.nonAndroid.kt:45-47`) |
| Other library | `Svg.Parser`, experimental |
| Parallelism | no limit |

**Two different renderers.** Android uses AndroidSVG 1.4. All other targets use Skia's SVG module as Skiko exposes it. I rendered small documents through Coil on the JVM:

| Feature | Skia (Run) | AndroidSVG 1.4 (library source) |
|---|---|---|
| Shapes, inline `style`, gradients, `<defs>` with `<use>` | correct | yes |
| `<style>` element with class rules | **ignored**: a red box comes out black | yes |
| `<text>` | **nothing drawn** | yes |
| `<image>` with a data URI | **nothing drawn** | yes |
| `<symbol>` with `<use>` | **nothing drawn** | yes |
| `<marker>`, `<switch>`, `<foreignObject>` | not in Skia's tag table (`skia:modules/svg/src/SkSVGDOM.cpp:249-295`) | marker and switch |
| Size in `em`, `pt`, `mm` | treated as unknown (`svgN:internal/parseSvg.nonAndroid.kt:53-60`) | yes |
| `.svgz` | no | yes, by MIME type |

Design tools commonly export class rules (general knowledge, not measured), so the first gap is not a corner case. By the source, text and images fail because Skiko creates the document without a font manager or resource provider (`skia:modules/svg/src/SkSVGDOM.cpp:468`), and Skiko offers no way to pass one in. Coil cannot fix that without a change in Skiko.

### 5.2 Video frames (Android only)

`VideoFrameDecoder` is built on `MediaMetadataRetriever` (`video:VideoFrameDecoder.kt:53-169`).

**Which frame.** In this order: frame index, time in microseconds, percent of the duration, else the first frame (`:171-184`). The frame index is **silently ignored below API 28** (`:117`). `videoFrameOption` chooses between the nearest key frame (default) and the exact frame. An embedded cover picture can be preferred.

**At what size.** API 27+ asks for a scaled frame (`:125-132`). A frame index, API 24-26 and embedded covers come out at full video size (`:103-124`, `:133-142`). Under `INEXACT`, the default in Compose and `ImageView`, that full-size frame is returned as it is (`:226-227`). A 4K frame is 33 MB for a thumbnail.

**Colour.** HDR video gets whatever the platform produces, with a preferred config on API 30+ (`video:internal/utils.kt:23-52`).

**Costs.** No parallelism limit, no `runInterruptible`. A stream source (a video that is not on disk) is copied to a temporary file first (`video:VideoFrameDecoder.kt:239-269`), and one that comes from the network is downloaded completely, so a thumbnail of a 200 MB video costs 200 MB.

**Selection.** By MIME type only (`video:VideoFrameDecoder.kt:282-284`), so data without a type or a known extension needs `decoderFactory` (`coil-video/README.md:21`).

**Elsewhere.** Nothing. iOS and macOS have `AVAssetImageGenerator` and browsers have the `<video>` element; the JVM has no built-in decoder.

## 6. The `Image` type and transformations

### 6.1 What `Image` is

Five members: byte size, width, height, `shareable`, and `draw(canvas)` (`core:Image.kt:8-38`).

It cannot say: which format it came from, the original dimensions, orientation, colour space, HDR or gain map, opacity, frame count or duration, whether the picture is complete, or that it needs to be redrawn. It has no way to be released.

**In common code the pixels are out of reach.** `Bitmap` and `Canvas` are empty `expect` classes (`core:Image.kt:52-60`). So a `Transformation`, a palette extractor or a custom `Image` cannot be written in `commonMain`; each needs one version per platform. This is probably why Coil's own transformations never left Android.

### 6.2 Conversions

| From | To | What happens |
|---|---|---|
| `BitmapDrawable` | `Image` | becomes a `BitmapImage`; the drawable's own density, gravity and tint are lost (`coreA:Image.android.kt:77-83`) |
| other `Drawable` | `Image` | `DrawableImage`, not shareable unless you say so |
| `BitmapImage` | `Bitmap` of the same size | **the same object**, not a copy (`coreA:Image.android.kt:46-52`, `coreN:Image.nonAndroid.kt:49-57`) |
| any image | `Bitmap` of another size | drawn unscaled at the top left: a larger target is padded, a smaller one crops. A 10x10 image into 20x20 painted 100 of 400 pixels (Run) |
| custom `Image` | `Drawable` | `ImageDrawable`: no intrinsic size, and it ignores bounds, alpha and colour filter (`coreA:Image.android.kt:142-160`) |
| `BitmapImage` | Compose painter | `BitmapPainter` |
| `DrawableImage` | Compose painter | Accompanist's `DrawablePainter`, after `mutate()` |
| any other image | Compose painter | `ImagePainter`, which scales the canvas and calls `draw` once |
| `Painter` | `Image` | not possible |

### 6.3 Sharing and mutation

Decoded pixels are read-only: `inMutable = false` on Android (`coreA:decode/BitmapFactoryDecoder.kt:58`) and `setImmutable()` elsewhere (`coreN:decode/SkiaImageDecoder.kt:44`). But the result of a transformation, an EXIF rotation or an SVG render is a mutable bitmap that is put in the memory cache as shareable (`core:intercept/EngineInterceptor.kt:261`). `result.image.toBitmap()` hands out that same object. An app that draws on it, or calls `recycle()` or `close()` on it, damages every other place that shows the picture. Coil's docs only say that Coil itself does not recycle (`docs/image_loaders.md:81`).

### 6.4 What a transformation costs

- **On Android** the request loses hardware bitmaps and is decoded in software. Each transformation then allocates a new bitmap of its output size, all in 32-bit or `RGBA_F16`. Two chained transformations at 1080x1080 mean three bitmaps of 4.7 MB. The gain map is gone.
- **Order.** They run one after the other in the fetcher context, with a cancellation check between steps but none inside (`core:intercept/EngineInterceptor.kt:255-261`).
- **Cache.** With transformations the size becomes part of the memory key (`core:memory/MemoryCacheService.kt:60-63`), so the same avatar at 40, 48 and 56 dp is loaded and transformed three times.
- **Animated and vector images** are flattened first, or the transformation is skipped.
- **Off Android** no transformation ships. A custom one works on bitmaps, but any other image makes the request **fail with an exception by default** (`coreN:intercept/EngineInterceptor.nonAndroid.kt:16-25`).
- `RoundedCornersTransformation` needs an exact target size to give the right radius, and upscales small images to it. Coil's own docs recommend `Modifier.clip` in Compose instead.

## 7. Limits of the design

Roughly ordered by how much they hurt.

### 7.1 Animation is not part of the model

**Cause.** `Image` has no notion of frames, time or redraw (`core:Image.kt:8-38`). Playback state sits inside the platform drawable, so the image cannot be shared or cached (`coreA:Image.android.kt:81`, `core:memory/MemoryCacheService.kt:209-214`).
**Situation.** A chat with stickers and reactions. Off Android nothing moves. On Android the same reaction shown 30 times is 30 decoders of at least 3 frame buffers each, it restarts when scrolled back, and common code cannot pause it, play it once on tap, or keep copies in step.
**Hurts.** Severely for any product with animated content. The maintainer's draft (4.6) adds playback on more targets but keeps the state inside the image, so sharing and caching stay impossible.

### 7.2 Common code cannot touch pixels

**Cause.** Empty `expect class Bitmap` and `Canvas` (`core:Image.kt:52-60`).
**Situation.** A KMP app wants a duotone effect, a dominant colour or a blurred backdrop on iOS and Android. It writes the pixel work twice, against two unrelated APIs.
**Hurts.** Much. It removes the "multiplatform" from the extension points.

### 7.3 Decoding is only bounded on Android, and only for two decoders

**Cause.** The semaphore belongs to `StaticImageDecoder` and `BitmapFactoryDecoder` (`coreA:RealImageLoader.android.kt:88-101`). It counts decodes, not bytes.
**Situation.** A desktop or iPad gallery opens a folder of 30 phone photos. All decode at once at full size: about 1.4 GB (30 x 46.5 MB, computed; the 64-at-once figure was run). On Android, four 48 MP photos and four icons count the same.
**Hurts.** Severely off Android (crash by memory), moderately on Android.

### 7.4 Wide colour and HDR do not exist

**Cause.** No type carries colour information, and the off-Android path drops it (`coreN:util/utils.nonAndroid.kt:55`).
**Situation.** A photo app on an iPhone. The camera's HEIC files do not open at all, and the same photos as JPEG are in Display P3 (general knowledge) and come out with wrong, duller colours. On Android an Ultra HDR photo keeps its glow until someone adds rounded corners.
**Hurts.** Severely for photo and shopping apps. Many other apps will not notice.

### 7.5 A result cannot say what happened

**Cause.** `DecodeResult` has two fields (`core:decode/DecodeResult.kt:15-19`).
**Situation.** A download is cut short. The user sees half a picture, the app is told "success", and the memory cache keeps it. There is also no way to learn the original size, format or colour of the image just loaded, so apps read the file a second time.
**Hurts.** Much, because it is silent.

### 7.6 No fallback between decoders

**Cause.** An exception ends the request, and a source that has been read cannot be read again (`core:intercept/EngineInterceptor.kt:195-209`, `core:decode/ImageSource.kt:112-116`). The documented `null` return only works if the decoder decides before reading.
**Situation.** You add an AVIF decoder for old phones, or a HEIC decoder for devices that claim support and then fail. Your factory must recognise the format alone, from a peek. The existing third-party bridge for ImageKodec shows the price: it peeks 64 KB, up to 16 MB for HEIF (`yuroyami/imagekodec/imagekodec-coil/src/io/github/yuroyami/imagekodec/coil/KiteImageDecoder.kt:239-281`).
**Hurts.** Moderately; mostly library authors, but also every user of a device with a faulty platform codec.

### 7.7 Decode size is fixed once

**Cause.** The size resolver answers once per request (`comp:ConstraintsSizeResolver.kt:36-49`). There is no region decode.
**Situation.** A desktop window is enlarged and the picture stays blurry. A user zooms into a map scan, and the choices are a full-size decode or another library. An SVG icon grows and is stretched as a bitmap.
**Hurts.** Moderately on phones, much on desktop, web and foldables.

### 7.8 One picture per request, and only when the file is complete

**Cause.** `decode()` returns once (`core:decode/Decoder.kt:14-22`), and the network fetcher stores the whole body before it returns (`coil-network-core/src/commonMain/kotlin/coil3/network/NetworkFetcher.kt:108-131`).
**Situation.** A 3 MB progressive JPEG on a slow connection shows nothing until the last byte, although its first part already holds a rough picture.
**Hurts.** Moderately. Coil's answer is a second, smaller request as the placeholder.

### 7.9 Decodes that nobody needs any more keep running

**Cause.** No cancellation inside `StaticImageDecoder` (`coreA:decode/StaticImageDecoder.kt:42-45`), Skia, or the browser.
**Situation.** A fast fling through a photo grid. On Android 10+ the four permits are held by images that have already left the screen.
**Hurts.** Moderately; it shows as pictures that appear late after a fling.

### 7.10 Options that change pixels are not in the cache key

**Cause.** Extras never enter the key unless their author adds them (`docs/upgrading_to_coil3.md:58`). Coil's own `bitmapConfig`, `colorSpace`, `premultipliedAlpha`, `allowRgb565`, `allowPartialImage` and `maxBitmapSize` do not.
**Situation.** A list loads with `bitmapConfig(RGB_565)` to save memory. A detail page with default settings at the same size gets the banded version (`coreA:request/RequestService.android.kt:201-221`). The ImageKodec bridge had to add its keys by hand (`MaxFrames.kt:21-24` in the folder above).
**Hurts.** A little, but it is hard to diagnose.

### 7.11 Memory is released only by the garbage collector

**Cause.** `Image` cannot be closed, and Coil never closes a Skia bitmap, on eviction either (no such call in `core:memory/`). Skiko frees native memory when the small Kotlin wrapper is collected.
**Situation.** I decoded a 12 MP image 70 times on the JVM, dropping each result, with a default heap. The process reached 762 MB. With `bitmap.close()` after each it stayed at 121 MB. With ordinary 1.5 MP images the difference was small (165 against 89 MB).
**Hurts.** Moderately on desktop with large images. On the web it is worse in principle, because wasm memory never shrinks (general knowledge, not run). Android's own bitmaps tell the collector their real size.

### 7.12 Policies that belong to a request are set on the loader

**Cause.** Orientation strategy, the `ImageDecoder` switch and the parallelism limit exist only on `ImageLoader.Builder`. Any other orientation strategy also switches `ImageDecoder` off for everything (`coreA:RealImageLoader.android.kt:104-108`).
**Situation.** Only user uploads need PNG orientation. The app needs a second loader, with its own caches, or loses the faster decoder everywhere.
**Hurts.** A little.

### 7.13 The `Image` extension point is thinner than it looks

**Cause.** `ImageDrawable` ignores bounds, alpha and colour filter; `ImagePainter` never invalidates; conversions do not scale (section 6.2).
**Situation.** A library provides a Lottie or chart image. In an `ImageView` it is drawn at the wrong size, fades do not work, and in Compose it never moves.
**Hurts.** Mostly library authors.

## 8. Bugs, wasted work and waste of memory

### 8.1 Reproduced by running Coil

**8.1.1 Full-size decode when one side is unbounded (Android).** With `Scale.FILL` and an undefined side, `computeDstSize` returns `Int.MIN_VALUE` for that side, and `calculateInSampleSize` then returns 1 (`core:decode/DecodeUtils.kt:20-33`, `:192-197`). I called the real functions with `Size(1080, Undefined)`:

| Source | Sample size, decoded | With `FIT` | Output |
|---|---|---|---|
| 4032x3024 | 1, 46.5 MB | 2, 11.6 MB | 3.3 MB |
| 8064x6048 | 1, 186.0 MB | 4, 11.6 MB | 3.3 MB |
| 9052x4965 | 1, 171.4 MB | 8, 2.7 MB | 2.4 MB |

It is reached by ordinary code: `Modifier.fillMaxWidth()` in a vertical list with `ContentScale.Crop` or `FillWidth` (`comp:internal/utils.kt:177-203`), or an `ImageView` with `CENTER_CROP` and `WRAP_CONTENT`. It affects `BitmapFactoryDecoder` only: API 24-28, special configs, `imageDecoderEnabled(false)`, a custom orientation strategy, and plain streams. The output size is right, so nobody notices anything except the memory. No test covers it. I ran the functions, not the decode on a device.

**8.1.2 Nearest-neighbour downscaling (Skiko targets).** `SamplingMode.DEFAULT` is nearest neighbour without mipmaps (`coreN:util/utils.nonAndroid.kt:67`). An image of alternating black and white columns shrunk to a quarter came out **pure white**. On a photo reduced to a quarter:

| Method | PSNR against a true average |
|---|---|
| Coil 3.7.0 | 27.1 dB |
| Skia linear | 30.4 dB |
| Skia Mitchell | 29.7 dB |
| Skia mipmaps | 39.3 dB |

Known as issue #2883 since March 2025, still open. Linear filtering barely helps; mipmaps do. **It is a one-argument fix for Coil**, because Coil already passes `strict = false` (`:69`). That matters: with `strict = true` Skia silently drops the mipmaps (`skia:src/core/SkCanvas.cpp:2251-2263`), and my first comparison fell for it.

**8.1.3 Full decode for any target, three times over for rotated photos (Skiko targets).** Numbers in "The short version" and 3.2. The cause is `Image.makeFromEncoded` with `drawImageRect` instead of Skiko's `Codec`, which reads a JPEG at any multiple of 1/8 and a still WebP at any smaller size.

**8.1.4 Colour profiles dropped (Skiko targets).** The output bitmap has no colour space, so Skia skips the conversion (`coreN:util/utils.nonAndroid.kt:55`, `skia:src/core/SkColorSpaceXformSteps.cpp:52-53`). The Display P3 value `C86432` came out unchanged; correct is `D75D1F`.

**8.1.5 Damaged files are successes and are cached (Skiko targets).**

| File | Result | Transparent pixels |
|---|---|---|
| JPEG, first half | success | 57.5 % |
| PNG, first half | success | 56.3 % |
| WebP, first half | success | 65.1 % |
| PNG, one byte inverted in the middle | success | 55.6 % |

The second request came from the memory cache each time. Skia returns the partial picture without an error (`skia:src/codec/SkCodecImageGenerator.cpp:68-77`), and Coil has nothing to check.

**8.1.6 Zero-height bitmap (Skiko targets).** A 2000x1 image fitted into 100x100 gave a successful result of 100x0. A divider line in remote content can have this shape.

**8.1.7 `BitmapImage.draw` ignores the canvas (Skiko targets).** It calls `writePixels`, which skips matrix, clip and blending (`coreN:Image.nonAndroid.kt:89-91`). After `translate(10, 10)` and `scale(2, 2)` the image still landed at the top left, unscaled. By Skia's source it also replaces what is below instead of blending (`skia:src/core/SkCanvas.cpp:391-421`). Compose avoids this by using `BitmapPainter`; a custom image or transformation that calls `draw` does not.

**8.1.8 Missed frame delay (Android 9 to 13).** The GIF rewriter searches 8 KB blocks and misses a marker that crosses a block boundary (`gif:internal/FrameDelayRewritingSource.kt:64-72`). With the marker at offset 8189, 8190 or 8191 the zero delay stayed. Effect: one frame that flashes by. The existing test never puts a marker there. I ran the class itself on the JVM.

### 8.2 Established from the code, not run

1. **AVIF cannot load on the web**, although all current browsers decode it. Coil asks Skia for the size first, and Skia cannot read AVIF (`coreJ:decode/SkiaImageDecoder.jsCommon.kt:74-77`). For GIF, BMP and ICO the same line copies the whole file into Skia on the main thread, only to read the size.
2. **`premultipliedAlpha(false)` fails on Android 10+** for transparent images whose size needs scaling: the platform refuses with "Cannot scale unpremultiplied pixels!" (`aosp:libs/hwui/jni/ImageDecoder.cpp:264-267`), and nothing falls back to `BitmapFactory`, which accepts the combination (though its own source says the colours may be wrong, `aosp:libs/hwui/jni/BitmapFactory.cpp:573`). The device test uses a request that equals the image size (`AndroidDecoderTest.kt:227-258`), so it does not see this.
3. **`SvgDecoder(renderToBitmap = false)` draws at the wrong size on Android.** The document is set to "100%" and drawn without a viewport, so AndroidSVG uses the size of the canvas, which in Compose is the window or layer (`svgA:SvgImage.android.kt:24-26`, `svg:SvgDecoder.kt:119-120`). No test uses this option.
4. **`MediaDataSource` as request data does not decode**: its fetcher returns no MIME type (`video:MediaDataSourceFetcher.kt:28-32`) and the decoder requires one (`video:VideoFrameDecoder.kt:282-284`). It needs an explicit `decoderFactory`.
5. **Full-size video frames** under `INEXACT` for a frame index, embedded covers and API 24-26 (`video:VideoFrameDecoder.kt:103-142`, `:226-227`).
6. **`videoFrameIndex` is ignored without a message below API 28**, and the first frame is cached under the key of the requested one (`video:VideoFrameDecoder.kt:117`).
7. **Very thin images throw on Android 10+**: a side that rounds to 0 is rejected by `setTargetSize` (`coreA:decode/StaticImageDecoder.kt:71-73`, `aosp:graphics/java/android/graphics/ImageDecoder.java:1179-1182`). The same sum in `MovieDrawable` throws inside `draw`, so an odd GIF **crashes the UI thread** on API 24-27 (`gif:MovieDrawable.kt:228-231`).
8. **Transformations on a non-bitmap image fail the request off Android**, by default (`coreN:intercept/EngineInterceptor.nonAndroid.kt:20-25`).
9. **Allocation failure is not noticed off Android**: `allocN32Pixels` returns a Boolean that is ignored (`coreN:util/utils.nonAndroid.kt:55`).
10. **Sides one pixel short.** `.toInt()` instead of rounding, off Android and in SVG. In a model of random sizes about 4 to 5 % of images missed the requested side by one pixel, which then costs a resample while drawing.
11. **`isSampled` means different things.** An enlarged image reports `true` from `BitmapFactoryDecoder` and `false` from `StaticImageDecoder` (`coreA:decode/BitmapFactoryDecoder.kt:87`, `coreA:decode/StaticImageDecoder.kt:69`). Video, GIF and SVG have their own rules.
12. **Resources at original size differ by decoder.** `ImageDecoder` shrinks a resource that is denser than the screen (`aosp:graphics/java/android/graphics/ImageDecoder.java:1903-1950`); the `BitmapFactory` path does not, because `ResourceMetadata.density` is never read. Coil 2 had a fix for this (`CHANGELOG.md:689`).
13. **Opaque JPEGs are marked as transparent off Android** (`allocN32Pixels` without the opaque flag), so every draw blends.
14. **Animated AVIF and some HEIF sequences are treated as stills**, and `isHeif` answers yes for any MP4-family file (`gif:decodeUtils.kt:52-67`).
15. **The web worker's canvas is recreated** whenever either side grows, at exactly the new size, so a mix of portrait and landscape images allocates it again and again (`coreJ:decode/WebWorker.kt:42-50`).
16. **Every GIF is copied whole into native memory on Android 9 to 13**, also when no delay needs changing (4.2).
17. **`MovieDrawable` redraws at display rate** in software for any frame rate (4.3).

### 8.3 Suspected, not established

- **Web: a dead worker is never replaced.** On a worker error all pending requests fail, but the same worker stays in use, and messages to a worker that never started are not answered (`coreJ:decode/WebWorker.kt:128-143`). If that is right, one content security policy violation leaves every later image loading forever. By the HTML specification I expect it; I did not test it.
- HEIC might be rotated twice on the `BitmapFactory` path.
- Reading EXIF from a large WebP or HEIC may pull the whole file into okio's peek buffer, because the metadata sits near the end.
- EXIF rotation and transformations call `createBitmap` without a colour space, which would convert wide-gamut images to sRGB on Android.
- `FileHandleMediaDataSource` may leave its file handle open.

## 9. What Coil gets right, and a rewrite would be likely to break

Each row comes from a bug report, a device fault or a deliberate choice in Coil. The evidence column names the test, comment or changelog line. Turn this list into tests before writing decoders.

### 9.1 Android device and platform faults

| Keep | Evidence |
|---|---|
| Do not use `ImageDecoder` for stills on API 28; its framework bugs are why Coil starts at 29 | `coreA:RealImageLoader.android.kt:104-108` |
| No hardware bitmaps on listed devices with API 26 and 27 (all Samsung SM models on 26, several Motorola, Xperia and others), and one projector on API 33 | `coreA:util/hardwareBitmaps.kt:115-216`, `CHANGELOG.md:1364`, `:1266`, `:436` |
| On API 26-27, count open file descriptors and stop using hardware bitmaps at 800; skip them for small images. Each uses about two of 1024 | `coreA:util/hardwareBitmaps.kt:59-104` |
| No hardware bitmaps for views that are not hardware accelerated, checked again on a cache hit | `coreA:request/RequestService.android.kt:201-237` |
| Allow only a few decodes at once; `BitmapFactory` slows the UI with more | `CHANGELOG.md:575` |
| Test a content descriptor with `lseek` before giving it to `ImageDecoder` | `coreA:decode/StaticImageDecoder.kt:148-156`, issue #2434 |
| `ImageDecoder` needs a direct `ByteBuffer` for animated images below API 30 | `coreA:decode/StaticImageDecoder.kt:162`, `CHANGELOG.md:1360` |
| Close the `ImageDecoder` source and content descriptors on every path | `CHANGELOG.md:690`, device test `AndroidDecoderTest.kt:461-463` |
| `BitmapFactory` hides stream errors: catch and rethrow, or a network failure becomes "corrupt image" | `coreA:decode/BitmapFactoryDecoder.kt:193-206` |
| Repair the bitmap's density after scaling through density | `coreA:decode/BitmapFactoryDecoder.kt:80` |
| `prepareToDraw()` after decoding, to upload before the first frame | `CHANGELOG.md:228` |
| Mutate drawables before use; shared state caused races | `CHANGELOG.md:899` |
| Restore a drawable's bounds after drawing it to a bitmap | `coreA:util/DrawableUtils.kt:73-78` |
| No bitmap pooling. Coil removed it: the gain was small on modern Android and the risk was real | `CHANGELOG.md:831-836` |

### 9.2 Files in the wild

| Keep | Evidence |
|---|---|
| HEIF metadata can send an EXIF reader into an endless loop | device test `AndroidDecoderTest.kt:143`, issue #619 |
| EXIF blocks larger than one buffer | device test `AndroidDecoderTest.kt:134`, `CHANGELOG.md:1404` |
| PNG EXIF is off by default, because reading it buffered whole files and ran out of memory | `CHANGELOG.md:1118-1119`, `coreA:decode/ExifOrientationStrategy.kt:51-57` |
| GIF delays of 0 or 10 ms play at 100 ms, as browsers do; the delay is an unsigned number | `CHANGELOG.md:890`, `:507` |
| Recognise SVG by content: byte order mark, leading whitespace and newlines | `CHANGELOG.md:657`, `:919`, `svg:decodeUtils.kt:17-34` |
| An SVG's aspect ratio comes from its view box; a missing view box is made from its size | `CHANGELOG.md:915`, `:1288` |
| JPEG height that is only known at the end of the scan (DNL marker); WebP chunks with odd length; headers cut short | `ImageSizeExtractionTest.kt:185-220`, `:247-324` |
| Corrupt or split EXIF: only the first segment counts, a wrong checksum is skipped, entries may not run into the next segment | `ImageSizeExtractionTest.kt:101-256` |
| Browsers differ in whether they rotate PNG, WebP and JPEG; test the browser, do not assume | `coreJ:decode/SkiaImageDecoder.jsCommon.kt:284-315` |
| 16-bit images keep their depth | `CHANGELOG.md:1214`, device test `AndroidDecoderTest.kt:332` |
| Rotated videos: swap the sides before computing the size | `CHANGELOG.md:946` |
| Banding in video frames: ask for a config with more depth | `CHANGELOG.md:489` |

Test files: `AndroidDecoderTest.kt` is in `coil-core/src/androidDeviceTest/kotlin/coil3/decode/`, `RealImageLoaderAndroidTest.kt` in `coil-core/src/androidDeviceTest/kotlin/coil3/`, and `ImageSizeExtractionTest.kt` in `coil-core/src/jsCommonTest/kotlin/coil3/decode/`. ImageKodec's header parser should pass the same cases.

### 9.3 Sizes, cache and lifecycle

| Keep | Evidence |
|---|---|
| A cached image that is 1 px off still counts as a match | `core:memory/MemoryCacheService.kt:175` |
| With `INEXACT`, a cached image that is smaller than the request is accepted if it was not shrunk; otherwise small pictures would reload every time | `core:memory/MemoryCacheService.kt:126-129` |
| `maxBitmapSize` has to be part of the cache validity check, or oversize requests never hit | `CHANGELOG.md:223`, `:119`, issue #3259 |
| Cap the output at 4096x4096 by default, against memory crashes and bitmaps too large to draw | `docs/upgrading_to_coil3.md:57`, `CHANGELOG.md:119` |
| `FIT_XY` counts as `FILL` | issue #2669 |
| A cache hit is delivered in the same frame, without a thread switch | `RealImageLoaderAndroidTest.kt:294` |
| Partial images are allowed by default but can be refused | `CHANGELOG.md:227`, `:45` |
| Animations start and stop with the lifecycle, also through a crossfade, and start again on a second load | `CHANGELOG.md:968`, `coreA:transition/CrossfadeDrawable.kt:214-242` |
| Animated images fill their bounds, although `AnimatedImageDrawable` does not | `CHANGELOG.md:1260`, `:1286` |
| Transformation output is a new, correctly cropped bitmap, also for tiny or huge inputs | `CHANGELOG.md:1317-1320`, `coil-core/src/androidDeviceTest/kotlin/coil3/transform/RoundedCornerTransformationTest.kt:54` |

### 9.4 Design choices worth copying

- **Decoders are small and replaceable.** One interface and one factory; adding a format is ten lines.
- **Options travel as typed extras**, so a module such as `coil-video` can add its own without touching the core.
- **Decoding straight to the display size** with `FIT`, `FILL`, `EXACT` and `INEXACT`, and the size taken from layout without any code by the user.
- **`INEXACT` for views and Compose**: never enlarge, accept a larger cached image, let the GPU do the rest.
- **File paths and descriptors reach the platform decoder**, so Android does not copy the file through the Java heap.
- **Automatic registration of modules**, with a switch to turn it off.
- **Web decoding in a worker with the browser's own codec**, and work skipped for cancelled requests.
- **Preview and test hooks**: `ColorImage` and `BlackholeDecoder`.

## 10. What a better design would do

### 10.1 What Coil can fix soon, so do not build the case on it

| Gap today | Size of the fix in Coil |
|---|---|
| Nearest-neighbour scaling | one argument (8.1.2) |
| Memory and speed for JPEG and WebP, wrong colours, damaged files, all off Android | one small decoder: use Skiko's `Codec.readPixels` instead of `Image.makeFromEncoded` |
| Animated GIF and WebP on JVM, Apple and Linux | draft exists (4.6) |
| Full decode with an unbounded side on Android | a few lines in `calculateInSampleSize` |

I tested the second row without Coil. Skiko's `Codec` read a JPEG at 1/8 size, turned the Display P3 test colour into the correct `D75D1F`, and reported "Incomplete input" for the cut JPEG, PNG and WebP and "Error in input" for the PNG with one wrong byte. It does not apply orientation and cannot shrink PNG.

What a patch cannot give Coil, because it needs new types or new codecs:

1. AVIF, HEIC, JPEG XL, TIFF, JPEG 2000 and APNG on every target.
2. Animations that are shared, cached and controlled from common code.
3. Pixels, transformations and effects in common code, also on animations.
4. Results that say what was decoded, in which colour space, and whether it is complete.
5. One set of rules on all platforms.

### 10.2 Where Coil is hard to beat

On Android it hands a file descriptor to native code that shrinks while decoding, uses hardware for HEVC and AV1 where present, keeps pixels outside the Java heap (API 26+), uploads them to the GPU as hardware bitmaps, and keeps Ultra HDR gain maps. ImageKodec takes the complete file as a `ByteArray` and returns an `IntArray` (`yuroyami/imagekodec/README.md:198`), both on the Java heap. For a 48 MP photo that needs a full decode, the `IntArray` alone is 186 MB, against a heap limit that is commonly 256 to 512 MB (general knowledge).

Off Android the bar is Skiko's `Codec`: 12 MP to 1/8 in about 40 ms with under 1 MB. In browsers the bar is `createImageBitmap`.

**So make the decoder a choice per format and platform, decided by measurement, with ImageKodec as the one that is always there.** A reasonable starting table:

| | JPEG, PNG, WebP still, GIF first frame | AVIF, HEIC | JPEG XL, TIFF, JPEG 2000, APNG | Animation |
|---|---|---|---|---|
| Android | `ImageDecoder` (29+), `BitmapFactory` | platform where supported, else ImageKodec | ImageKodec | measure |
| Skiko targets | Skiko `Codec`, then our own scaling and rotation | ImageKodec; Apple's ImageIO as an option | ImageKodec | ImageKodec or `Codec` |
| Web | browser | browser, else ImageKodec | ImageKodec | ImageKodec |

*Cost:* two code paths for common formats and tests that both give the same picture. *Risk:* small differences between them (chroma upsampling, rounding), so comparisons need a tolerance, and a "pure ImageKodec" switch is worth having for reproducible output. If KiteCanvas is meant to keep Skiko out of the core, the Skiko path belongs in a separate module.

### 10.3 Decoder contract

```kotlin
interface ImageDecoder {
    /** Looks at the first bytes only. May ask for more. */
    fun probe(head: HeadBytes): Probe          // Supported(ImageInfo) | NeedBytes(n) | Unsupported

    suspend fun decode(source: ByteSource, info: ImageInfo, spec: DecodeSpec, scope: DecodeScope): Decoded
}

class ImageInfo(
    val format: ImageFormat,
    val width: Int, val height: Int,           // upright
    val orientation: Orientation,
    val frameCount: Int?,                      // null: not known from the header
    val color: ColorInfo,                      // primaries, transfer, bit depth, gain map present
    val hasAlpha: Boolean,
)

class Decoded(val image: Image, val completeness: Completeness, val reduced: Boolean)

sealed interface Completeness {
    data object Complete : Completeness
    data class Partial(val rows: Int) : Completeness
}

interface ByteSource {                         // may be opened any number of times
    fun open(): Source
    val file: Path?
    val length: Long?
}

interface DecodeScope {
    suspend fun <T> withMemory(bytes: Long, block: suspend () -> T): T
    fun checkCancelled()
    suspend fun emit(preview: Image)           // progressive passes
}
```

| Idea | Gains | Costs | What could go wrong |
|---|---|---|---|
| Probe once, keep `ImageInfo` with the result and in the disk cache | apps get size, format and frame count without a second read; no sniffing in every factory | a table entry per cached file | sizes that come late in the file (DNL, large HEIF `meta`): `NeedBytes` must have a limit |
| Re-readable `ByteSource` | real fallback between decoders, retry in software | a temporary file or buffer when there is no disk cache | memory for large non-file sources |
| Fall back only on "unsupported", never on "corrupt" | faulty platform codecs stop mattering | ImageKodec already separates `UnsupportedImageException` from `ImageDecodeException`; platform decoders do not. Simple rule: one retry with ImageKodec after any platform failure | a corrupt file is decoded twice |
| `Completeness` | no silent half pictures; do not cache them; retry the download | every codec must report it | on Android only `ImageDecoder` reports it, through its partial listener; `BitmapFactory` says nothing |
| `emit(preview)` | progressive JPEG and JPEG XL, embedded thumbnails first | engine and UI must accept several results | flicker; emit only when clearly better, and never after the final image |

### 10.4 One memory budget for all decoders

Weigh each decode by estimated bytes (from `ImageInfo` and the decoder's own estimate) and admit it when it fits into a shared budget, with the number of threads as a second limit. A request larger than the whole budget runs alone. This replaces "4 on Android, 64 elsewhere" and covers animation, SVG and video too.

*Costs:* each decoder needs an honest estimate. *Risks:* a decoder that starts another decode inside its own must reuse its permit, or it deadlocks; large images must not starve behind a stream of small ones, so keep the queue fair; the visible image should be able to go first, which needs priorities from the engine.

### 10.5 Cancellation inside the codec

Check for cancellation between rows or tiles. ImageKodec already takes a `cancellationCheck`. For platform decoders, use the partial listener or stream where that stops them, and otherwise accept it. *Cost:* near zero. *Risk:* checks too often in the inner loop.

### 10.6 Correct pixels on every platform

1. Decode at the smallest size the format offers that is still at least the target.
2. Shrink the rest with an area average or mipmaps; never nearest neighbour. Bilinear alone is good enough only for the last factor below 2.
3. Rotate **after** shrinking. That turns three full-size buffers into two small ones.
4. Round, and never go below 1 px.
5. Treat an undefined side as absent in the sample-size calculation (8.1.1), with a test for each scale mode.
6. Always tag the output with its colour space. Convert to sRGB only when the target cannot show wider colour.
7. Keep the gain map with the image and pass it to platforms that can use it. Android 14+ can; Apple and browsers differ.

*Cost:* items 2 and 6 cost some milliseconds. *Risk:* wide-gamut surfaces are a per-window setting on Android and per-canvas on the web, so "keep" must fall back to sRGB safely.

### 10.7 Images that can move, be shared and be released

```kotlin
interface Image { val info: ImageInfo; val byteSize: Long }   // open to third parties

interface RasterImage : Image                       // immutable pixels
interface VectorImage : Image { suspend fun render(size: IntSize, scope: DecodeScope): RasterImage }
interface AnimatedImage : Image {                   // immutable: frames and timing, no position
    val durations: List<Duration>
    val loopCount: Int                              // from the file; 0 is endless
    fun openFrames(size: IntSize): FrameReader      // one per playback, or shared
}

class Playback(val image: AnimatedImage) {          // one per display, or shared to stay in step
    var isPlaying: Boolean; var speed: Float; var repeat: Repeat
    val frame: StateFlow<Int>
    fun seekTo(frame: Int); fun seekTo(time: Duration)
}
```

**Move the position out of the image.** Then the image is immutable, can live in the memory cache, and thirty copies of a reaction share one set of frames.

- Small animations: keep all decoded frames and share them. Large ones: keep the encoded bytes and a window of a few frames per playback.
- Decode ahead on a background thread. **Never decode in `draw`**; if a frame is late, show the previous one. Coil's draft gets this wrong.
- **Never write into a frame that has been drawn** until no recorded layer can use it. A tester reports exactly this bug in Coil's draft. Fresh buffers are the simple answer; a pool needs reference counts.
- Tick only when the next frame is due, not on every vsync. Share one clock. Stop when not visible.
- Respect the loop count in the file by default, unlike Coil. It is a visible change for people who switch, so offer `Repeat.Forever`.
- Do pause, seek, speed, "play once" and "first frame only" (reduced motion, low battery) in common code.

*Blocking dependency:* **ImageKodec has no way to ask for the next frame.** `decodeAnimationFrames` pushes all frames through a callback in one non-suspending call (`yuroyami/imagekodec/imagekodec/src/io/github/yuroyami/imagekodec/ImageKodec.kt:2117-2162`), its memory limit counts frames as if all were kept, and the final delays and loop count are only known at the end, as its own documentation says. A bounded window needs a pull reader first: `open(bytes)`, `next(into)`, `rewind()`, `close()`, with the timing read up front. Without it, the only way to pace the decoder is to block its thread inside the callback, and long animations are refused by the memory limit although only a few frames are ever kept.

*Costs:* formats that build on earlier frames make seeking expensive; keep a copy every N frames. *Risks:* memory of full-frame sharing: cap it, and count it honestly in the cache.

**Release.** Off Android, close native pixels when the cache evicts an image and nothing displays it. That needs reference counts held by the display, not by users. *Risk:* use after close, which is a crash instead of a leak. A cheaper alternative is to rely on the collector and only close buffers that never left the decoder.

### 10.8 Transformations and effects in common code

```kotlin
interface PixelTransform {
    val key: String
    fun outputSize(input: IntSize, target: Size): IntSize
    fun apply(input: Pixels, output: Pixels)        // Pixels: common, with stride and colour
}
```

- One output buffer for a chain; run per frame on animations; ship blur, grayscale, crop, colour matrix and palette extraction in common code.
- **Do shapes at draw time**: circle, corners, border and tint need no new pixels, keep hardware bitmaps and work on animations. Coil recommends this in its docs but has no API for it.
- Put every option that changes pixels into the cache key automatically, by type.

*Costs:* on Android `Pixels` means reading a software bitmap back, so hardware bitmaps are off for pixel transforms, as in Coil. *Risks:* per-frame transforms on large animations are slow; the budget must count them.

### 10.9 Size changes and huge images

- When the displayed size grows clearly (say above 1.3 times the decoded size) and stays there, decode again and keep the old picture until the new one is ready.
- Region decode with tiles for zooming. Android has `BitmapRegionDecoder`. I found no region decode in ImageKodec's public API, so elsewhere this needs new codec work.

*Costs:* repeated decodes on window resize: wait until it rests. *Risks:* an endless loop if the layout depends on the image size.

### 10.10 SVG and video

- **SVG** is where Coil is weakest off Android: no text, no `<style>`, no embedded images. Fixing it means a Skiko change or our own renderer. An own one in common Kotlin is a large project; a static subset with `<style>`, `<symbol>`, `<image>` and text covers most icons and illustrations. Render again when the size changes, and count the real memory.
- **Video frames**: the platform decoder on Android, `AVAssetImageGenerator` on Apple, `<video>` on the web. Always ask for a scaled frame, count it in the budget, make it cancellable, and read by range from the network instead of downloading the file. The JVM has no built-in decoder: say so with a clear error.

### 10.11 Order of value

| First | Then | Later |
|---|---|---|
| Decoder choice with fallback, correct scaling and colour, byte budget, honest results | Shared animations with playback control (after the pull reader exists), common transforms, draw-time shapes | Progressive display, tiles, SVG renderer, video on Apple and web |

The faults in 8.1, the kept behaviours in section 9 and the parity tables in section 1 can become the test list for the first step.

## Sources and gaps

**Runs.** Probe programs, test images and logs are in `checks/decode/` (`run1.txt` to `run7.txt`). Published artifacts: `coil-core-jvm` and `coil-svg-jvm` 3.7.0, Skiko 0.156.1, JDK 21, Linux x64.

**Web.** Android supported formats, `ImageDecoder` reference and Ultra HDR guide on developer.android.com; MDN compatibility data for `createImageBitmap`, `OffscreenCanvas` and AVIF; Coil pull requests #3670 and #2594; issues #2883 and #2347; a Kotlin Slack thread that reports a 180 MB jump on iOS for a 1.7 MB file (https://slack-chats.kotlinlang.org/t/18878882/), which fits 8.1.3.

**Not established**

- Everything on a real Android device, Apple device or browser: the Android memory figures, the SVG viewport fault, the unpremultiplied failure and the web worker fault rest on source code.
- The items listed in 2.4 and 8.3.
- How fast ImageKodec is compared with the platform decoders. Another agent measures that; the choice in 10.2 depends on it.

