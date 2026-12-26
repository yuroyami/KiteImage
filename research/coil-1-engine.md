# Coil 3 study, slice 1: the engine and the request pipeline

Source: `coil-kt/coil` at a03f872 (3.8.0-SNAPSHOT, the commits after 3.7.0 of 8 December 2026).

## How to read the evidence

**Paths.** `C/` = `coil-core/src/commonMain/kotlin/coil3/`, `A/` = `coil-core/src/androidMain/kotlin/coil3/`, `N/` = `coil-core/src/nonAndroidMain/kotlin/coil3/`, `JC/` = `coil-core/src/jvmCommonMain/kotlin/coil3/`, `S/` = `coil/src/commonMain/kotlin/coil3/`. Tests: `CT/` = `coil-core/src/commonTest/kotlin/coil3/`, `HT/` = `androidHostTest`, `DT/` = `androidDeviceTest`. `CL:n` = line n of `CHANGELOG.md`.

**Labels.**

- **[ran]**: I executed it. The probe is a small Java program against the published `coil-core-jvm` 3.7.0. I diffed its sources against the clone: only `BlackholeDecoder`, `MemoryCache`, `WeakMemoryCache`, `LruCache` and `collections` differ, and none of those changes touches a result below. The loader, engine, request service, registry, `Uri` and `Extras` files are identical. It covers the JVM path only (so the non-Android code). Programs and output: `checks/engine/` (`Probe*.java`, `out*.txt`).
- **No label**: read in the code at the cited line, not executed. Everything about Android views, lifecycles and drawables is in this group, because I had no device. Two exceptions are marked [ran]: for them I replayed Coil's order of calls on the real AndroidX `LifecycleRegistry` 2.10.0 (5.1.4 and 5.2.3).
- **Suspected**: traced by hand with a gap that I name.

Nothing in the clones was modified.

## The pipeline in ten lines

```
enqueue / execute
  requestDelegate (lifecycle, attached?)      before the try block
  updateRequest (merge loader defaults, pick size resolver, scale, precision)
  eventListenerFactory.create
  try: null data? -> start observers -> await STARTED (enqueue only)
       placeholder on target -> onStart events -> resolve size
       withContext(interceptor ctx) { user interceptors ... EngineInterceptor }
           map -> key -> memory lookup -> HIT returns here
           withContext(fetcher ctx) { fetch ; withContext(decoder ctx) { decode } ; transform ; store }
       target.onSuccess / onError -> events
  catch: CancellationException -> onCancel, rethrow ; anything else -> ErrorResult
```

---

# 1. Parity checklist

## 1.1 Artifacts and targets

| Artifact | Contents |
|---|---|
| `coil-core` | Everything in this part except the singleton. The Android variant bundles the lint checks (`docs/getting_started.md:123`) |
| `coil` | Singleton loader and `ImageView` extensions |
| `coil-lint` | One Android lint check |
| `coil-bom`, `coil-version-catalog` | Version alignment |

Targets (`buildSrc/src/main/kotlin/coil3/multiplatform.kt:25-105`): Android (minSdk 24, `gradle.properties`), JVM, JS, WasmJs, iosArm64, iosSimulatorArm64, tvosArm64, tvosSimulatorArm64, macosArm64, linuxX64, linuxArm64. Not supported: iosX64, macosX64, watchOS, Windows native, wasmWasi. tvOS only for the non-Compose artifacts (`CL:7`).

## 1.2 `ImageLoader`

| Member | Behaviour | Where |
|---|---|---|
| `defaults: ImageRequest.Defaults` | Values for unset request fields | `C/ImageLoader.kt:36` |
| `components: ComponentRegistry` | The full registry, built-ins included | `:41` |
| `memoryCache: MemoryCache?`, `diskCache: DiskCache?` | Created lazily on first access | `:46-51`, `C/RealImageLoader.kt:53-54` |
| `enqueue(request): Disposable` | Fire and forget on the main context | `C/ImageLoader.kt:59` |
| `suspend execute(request): ImageResult` | Runs in the caller's coroutine | `C/ImageLoader.kt:68` |
| `shutdown()` | Optional; cancels enqueued work, clears the memory cache, unregisters callbacks | `C/ImageLoader.kt:74`, `C/RealImageLoader.kt:167-172` |
| `newBuilder()` | Shares caches, user components, listener, logger, extras | `C/ImageLoader.kt:80, 106-116` |
| `ImageLoader(context)` | Default loader | `C/imageLoaders.kt:6` |
| `ImageLoader.executeBlocking(request)` | `runBlocking { execute }`; not on JS/Wasm. Java: `ImageLoaders.executeBlocking` | `coil-core/src/nonJsCommonMain/kotlin/coil3/imageLoaders.nonJsCommon.kt:16-19` |

`ImageLoader` is an interface, so apps can implement or wrap it (used for fakes).

## 1.3 `ImageLoader.Builder`

| Option | Default | Notes | `C/ImageLoader.kt` |
|---|---|---|---|
| `components { }`, `components(registry)` | empty | **Replaces** the previous registry, does not append | 121-131 |
| `memoryCache(value or lambda)` | lazy, `maxSizePercent(application)` | `null` disables | 136-147, 352-356 |
| `diskCache(value or lambda)` | lazy `singletonDiskCache()`, one instance shared by all loaders of the process | `null` disables | 158-175, 357-359 |
| `fileSystem` | `FileSystem.SYSTEM`; on JS/Wasm one that throws | | 180 |
| `eventListener`, `eventListenerFactory` | none | One slot; the later call wins | 190-197 |
| `precision` | `EXACT` | No effect on Android or in Compose, see 3.6 | 205 |
| `coroutineContext` | | Sets the next three at once | 213 |
| `interceptorCoroutineContext` | `EmptyCoroutineContext` (so: main for `enqueue`) | | 252 |
| `fetcherCoroutineContext`, `decoderCoroutineContext` | `Dispatchers.IO`; `Dispatchers.Default` on JS/Wasm | | 261, 270 |
| `mainCoroutineContext(value or lambda)` | `Dispatchers.Main.immediate`, lazy | `@ExperimentalCoilApi`, meant for tests | 230-245 |
| `placeholder`, `error`, `fallback` (`Image?` or `(ImageRequest) -> Image?`) | `null` | | 277-308 |
| `memoryCachePolicy`, `diskCachePolicy`, `networkCachePolicy` | `ENABLED` | Disabling network writes has no effect | 313-331 |
| `logger` | `null` | KDoc warns about cost in release builds | 338 |
| `extras: Extras.Builder` | empty | Public; the base of all extension options | 92 |

`ImageRequest.Defaults` also has `scale` (FIT) and `sizeResolver` (ORIGINAL) (`C/request/ImageRequest.kt:227-228`), but the loader builder offers no function for them.

## 1.4 Extension options (stored in `extras`)

Options that exist on the request have a reader `ImageRequest.x`, a public key `Extras.Key.x` and mostly a reader `Options.x` (`crossfadeMillis` only has the request reader, `transitionFactory` has no `Options` reader). Loader-only options have no public reader.

| Option | On request | On loader | Default | Platforms | Where |
|---|---|---|---|---|---|
| `crossfade(Boolean)`, `crossfade(Int millis)` | yes | yes | off; `true` = 200 ms | all (outside Android only the Compose painter reads it) | `C/request/imageRequests.kt:19-31` |
| `transformations(vararg or List)` | yes | no | empty | all | `:39-59` |
| `maxBitmapSize(Size)` | yes | yes | 4096 x 4096; `Size.ORIGINAL` disables | all | `:74-92` |
| `addLastModifiedToFileCacheKey(Boolean)` | yes | yes | `false` | all | `:106-123` |
| `allowConversionToBitmap(Boolean)` | yes | yes | `true` | all | `:134-151` |
| `serviceLoaderEnabled(Boolean)` | no | yes | `true` | all | `C/imageLoaders.kt:23` |
| `target(ImageView)` | yes | no | | Android | `A/request/imageRequests.android.kt:24` |
| `placeholder`, `error`, `fallback` (`@DrawableRes Int` or `Drawable?`) | yes | no | | Android | `:27-43` |
| `transitionFactory(Transition.Factory)` | yes | yes | `NONE` | Android | `:101-115` |
| `bitmapConfig(Bitmap.Config)` | yes | yes | `HARDWARE` on API 26+, else `ARGB_8888` | Android | `:125-142` |
| `colorSpace(ColorSpace)` | yes | yes | `null` (decoder decides) | Android 26+ | `:153-171` |
| `premultipliedAlpha(Boolean)` | yes | yes | `true` | Android | `:183-200` |
| `lifecycle(LifecycleOwner?)`, `lifecycle(Lifecycle?)` | yes | no | `null` (found from the context) | Android | `:214-229` |
| `allowPartialImage(Boolean)` | yes | yes | `true` | Android | `:268-285` |
| `allowHardware(Boolean)` | yes | yes | `true` | Android | `:299-316` |
| `allowRgb565(Boolean)` | yes | yes | `false` | Android | `:329-346` |
| `bitmapFactoryMaxParallelism(Int > 0)` | no | yes | 4 | Android | `A/imageLoaders.android.kt:21` |
| `bitmapFactoryExifOrientationStrategy` | no | yes | `RESPECT_PERFORMANCE` (also `RESPECT_ALL`, `IGNORE`) | Android | `:38` |
| `imageDecoderEnabled(Boolean)` | no | yes | `true` | Android | `:54` |
| `memoryCacheMaxSizePercentWhileInBackground(0.0..1.0)` | no | yes | 1.0 (no restriction) | Android | `:76` |

Same mechanism, other artifacts (other slices): `useExistingImageAsPlaceholder`, `preferEndFirstIntrinsicSize` (Compose, both levels, experimental); `repeatCount` (both levels), `animatedTransformation`, `onAnimationStart`, `onAnimationEnd` (gif); `httpMethod`, `httpHeaders`, `httpBody` (network); `css` (svg, Android only); `videoFrameIndex/Millis/Micros/Percent/Option`, `preferVideoFrameEmbeddedThumbnailKey` (video).

## 1.5 `ImageRequest.Builder`

| Function | If unset | Notes | `C/request/ImageRequest.kt` |
|---|---|---|---|
| `Builder(context)`, `Builder(request, context)`, `request.newBuilder(context)` | | Copies only values that were set by the user, so defaults are applied again | 342-397, 131 |
| `data(Any?)` | `NullRequestData`, leads to `fallback` | | 402 |
| `target(Target?)`, `target(onStart, onError, onSuccess)` | none | One target | 409-424 |
| `listener(Listener?)`, `listener(onStart, onCancel, onError, onSuccess)` | none | One listener; the later call replaces the earlier | 483-500 |
| `memoryCacheKey(MemoryCache.Key?)` | computed | Also replaces the key extras | 431 |
| `memoryCacheKey(String?)` | computed | Keeps the key extras | 441 |
| `memoryCacheKeyExtras(Map)`, `memoryCacheKeyExtra(key, value?)` | empty | `null` removes | 448, 456 |
| `diskCacheKey(String?)` | the url | | 469 |
| `placeholderMemoryCacheKey(String? or Key?)` | none | Falls back to `placeholder` if absent from the cache | 636-646 |
| `placeholder`, `error`, `fallback` (`Image?` or factory) | loader default | `null` also means "loader default" | 651-682, 116-128 |
| `fileSystem` | loader | | 476 |
| `coroutineContext`, `interceptor…`, `fetcher…`, `decoderCoroutineContext` | loader | `coroutineContext` sets the other three | 505-530 |
| `size(Int)`, `size(Int, Int)`, `size(Dimension, Dimension)`, `size(Size)`, `size(SizeResolver)` | see 3.5 | | 535-557 |
| `scale(Scale)`, `precision(Precision)` | see 3.5, 3.6 | | 563, 575 |
| `fetcherFactory(factory[, type])`, `decoderFactory(factory)` | registry | Tried **first**; if it returns null the registry follows | 585-606 |
| `memoryCachePolicy`, `diskCachePolicy`, `networkCachePolicy` | loader | | 611-629 |
| `defaults(Defaults)` | `Defaults.DEFAULT` | Overwritten by the loader at execution | 687 |
| `extras: Extras.Builder` | empty | | 335 |

`ImageRequest` exposes every value, plus `defined` (only what was set) and `defaults`. `placeholderFactory`, `errorFactory` and `fallbackFactory` are properties; the functions `placeholder()`, `error()` and `fallback()` run them (`C/request/ImageRequest.kt:88-94, 116-128`). It has structural `equals`/`hashCode` over all fields including lambdas, so two requests with separately created placeholder lambdas are never equal.

## 1.6 Value types

| Type | Values and rules | Where |
|---|---|---|
| `CachePolicy` | `ENABLED`, `READ_ONLY`, `WRITE_ONLY`, `DISABLED`; `readEnabled`, `writeEnabled` | `C/request/CachePolicy.kt:10-18` |
| `Precision` | `EXACT`: output matches size and scale exactly, upscales if needed. `INEXACT`: never upscales, accepts a larger cached image | `C/size/Precision.kt:10-29` |
| `Scale` | `FILL` (both sides at least the target), `FIT` (at most) | `C/size/Scale.kt:14-29` |
| `Dimension` | `Pixels(px > 0)` or `Undefined`; `Dimension(px)`, `pxOrElse { }` | `C/size/Dimension.kt` |
| `Size` | `Size(Int or Dimension, Int or Dimension)`, `Size.ORIGINAL`, `isOriginal` | `C/size/Size.kt` |
| `SizeResolver` | `suspend size(): Size`, called on main; `SizeResolver(size)`, `SizeResolver.ORIGINAL` | `C/size/SizeResolver.kt` |
| `ViewSizeResolver(view, subtractPadding = true)` | Android | `A/size/ViewSizeResolver.kt:18-32` |
| `DataSource` | `MEMORY_CACHE`, `MEMORY`, `DISK`, `NETWORK` | `C/decode/DataSource.kt` |

## 1.7 Results, handles, errors

| Type | Content | Where |
|---|---|---|
| `SuccessResult` | `image`, `request`, `dataSource` (default MEMORY), `memoryCacheKey` (null if not stored), `diskCacheKey`, `isSampled`, `isPlaceholderCached` (the placeholder key was found in the memory cache) | `C/request/ImageResult.kt:24-61` |
| `ErrorResult` | `image: Image?`, `request`, `throwable` | `:86-101` |
| `Disposable` | `job: Deferred<ImageResult>` (can change on restart), `isDisposed`, `dispose()` | `C/request/Disposable.kt:9-26` |
| `NullRequestData`, `NullRequestDataException` | Marker for null data | `C/request/` |
| `Options` | What components see: `context`, `size`, `scale`, `precision`, `diskCacheKey`, `fileSystem`, three policies, `extras`. **No access to the request, listener or target.** Public constructor, `copy` | `C/request/Options.kt:20-99` |

## 1.8 `Extras`

Typed map with keys compared by **identity** (`C/Extras.kt:38-43`): `get`, `asMap`, `newBuilder`, `Builder()`, `Builder(map)`, `Builder(extras)`, `set(key, value?)` (null removes), `setAll`, `EMPTY`, `plus`, `getOrDefault`, `orEmpty`. `ImageRequest.getExtra(key)` = request value, else loader value, else key default (`:97-99`). `Options.getExtra(key)` = value in `options.extras`, else key default (`:101-103`). Documented limitation: extras do not take part in the memory cache key; the author of the option must call `memoryCacheKeyExtra` (`docs/upgrading_to_coil3.md:58`).

## 1.9 Extension points

| Interface | Signature | Null means | Runs on (`enqueue`, default settings) |
|---|---|---|---|
| `Interceptor` | `suspend intercept(chain): ImageResult`; chain: `request`, `size`, `withRequest`, `withSize`, `proceed()` | | main |
| `Mapper<T, V>` | `map(data, options): V?` | not applicable, data stays as it is | main |
| `Keyer<T>` | `key(data, options): String?` | not applicable, next keyer | main |
| `Fetcher.Factory<T>` | `create(data, options, imageLoader): Fetcher?` | next factory | IO (fetcher context) |
| `Fetcher` | `suspend fetch(): FetchResult?` | next factory | IO |
| `Decoder.Factory` | `create(result, options, imageLoader): Decoder?`; must not consume the source | next factory | IO (decoder context) |
| `Decoder` | `suspend decode(): DecodeResult?` | next factory | IO |
| `Transformation` | `cacheKey`, `suspend transform(bitmap, size)`; equal if `cacheKey` is equal, even across classes (`C/transform/Transformation.kt:39-42`) | | IO (fetcher context) |
| `SizeResolver`, `Target`, `ViewTarget`, `TransitionTarget`, `Transition.Factory`, `EventListener.Factory` | | | main |

With `execute` everything marked main runs in the caller's context instead (2.3).

`FetchResult` is either `SourceFetchResult(source, mimeType, dataSource)` or `ImageFetchResult(image, isSampled, dataSource)`, which skips decoding. The source is an `ImageSource` (`C/decode/ImageSource.kt:23-97`), made from a `Path` or from a `BufferedSource`, with `source()`, `sourceOrNull()`, `file()` (writes a temporary file if there is only a stream), `fileOrNull()`, `fileSystem`, `metadata` and `close()`.

The built-in transformations, `CircleCropTransformation` and `RoundedCornersTransformation`, exist **only on Android** (`A/transform/`).

`ComponentRegistry` is public and usable from inside components. It has the five lists (`interceptors`, `mappers`, `keyers`, `fetcherFactories`, `decoderFactories`) and `map`, `key`, `newFetcher(data, options, loader, startIndex)`, `newDecoder(result, options, loader, startIndex)` (`C/ComponentRegistry.kt:46-116`). The docs show a fetcher that resolves an address and then delegates to the built-in network fetcher this way (`docs/image_pipeline.md:164-221`). `Builder`: `add(interceptor)`, `add(mapper[, type])`, `add(keyer[, type])`, `add(fetcherFactory[, type])`, `add(decoderFactory)`, `addFetcherFactories { }`, `addDecoderFactories { }` (lazy). There is no remove, replace or insert.

## 1.10 Built-in components in lookup order

Order for every kind: user components, service loader, Android, JVM, Apple, common (`C/RealImageLoader.kt:55-62`).

| Kind | Components, in order |
|---|---|
| Interceptors | user ones, then `EngineInterceptor` |
| Mappers | `AndroidUriMapper`, `ResourceIntMapper` (Android); `FileMapper` (Android, JVM); `NSURLMapper` (Apple); `StringMapper`, `PathMapper` (all) |
| Keyers | `AndroidResourceUriKeyer` (Android); `FileUriKeyer`, `UriKeyer` (all) |
| Fetchers | service loader ones by priority; `AssetUriFetcher`, `ContentUriFetcher`, `ResourceUriFetcher`, `DrawableFetcher` (Android); `JarFileFetcher`, `ByteBufferFetcher` (Android, JVM); `FileUriFetcher`, `ByteArrayFetcher`, `DataUriFetcher`, `BitmapFetcher` (all) |
| Decoders | service loader ones; `StaticImageDecoder` (API 29+, if `imageDecoderEnabled` and the EXIF strategy is `RESPECT_PERFORMANCE`), `BitmapFactoryDecoder` (Android); `SkiaImageDecoder` (all others) |

Sources: `C/RealImageLoader.kt:293-306`, `A/RealImageLoader.android.kt:71-108`, `N/RealImageLoader.nonAndroid.kt`, `JC/RealImageLoader.jvmCommon.kt`.

Service loader entries and priorities (higher first): OkHttp 2, Ktor 3 1, Ktor 2 0, HttpEngine -1 (returns a null factory where `HttpEngine` is missing), SVG 0, GIF 0 (`AnimatedImageDecoder` on API 28+, else `GifDecoder`), video 0, blob fetcher 0 (JS/Wasm, inside `coil-core`).

`BlackholeDecoder(imageFactory)` is public but not registered; it skips decoding for disk preloads (`docs/faq.md:22-33`).

## 1.11 Data types that load

| Type | Platforms | Result `dataSource` | In memory cache? |
|---|---|---|---|
| `String` | all | by scheme | yes |
| `coil3.Uri` | all | by scheme | yes |
| `okio.Path` | all | DISK | yes |
| `ByteArray` | all | MEMORY | **no** (no keyer) |
| `coil3.Bitmap` (Android `Bitmap`, Skia `Bitmap`) | all | MEMORY | no |
| `java.io.File` | Android, JVM | DISK | yes |
| `java.nio.ByteBuffer` | Android, JVM | MEMORY | no |
| `android.net.Uri` | Android | by scheme | yes |
| `@DrawableRes Int` | Android | DISK | yes, except non-vector XML drawables; `0` is unsupported data |
| `Drawable` | Android | MEMORY | no |
| `NSURL` | Apple | by scheme | yes |
| any other type | | | fails with "Unable to create a fetcher that supports" (`C/intercept/EngineInterceptor.kt:163`) |

Types without a keyer can be cached if the request sets `memoryCacheKey`. If a type has no keyer, each request logs a warning (`C/util/utils.kt:68-74`).

## 1.12 URI schemes

| Scheme | Platforms | Notes | Where |
|---|---|---|---|
| none, `file` | all (JS has no file system) | Unix, Windows drive and UNC paths | `C/fetch/FileUriFetcher.kt`, `C/util/utils.kt:102-105` |
| `http`, `https` | with a network artifact | | `coil-network-core/.../NetworkFetcher.kt:335-337` |
| `data` | all | Only with `;base64,` **[ran]**, see 5.1.11 and 5.1.15 | `C/fetch/DataUriFetcher.kt:19-41` |
| `jar:file:` | Android, JVM | `jar:file:/a.jar!/path`; used by Compose resources on desktop | `JC/fetch/JarFileFetcher.kt` |
| `file:///android_asset/...` | Android | Nested folders too | `A/fetch/AssetUriFetcher.kt:20-32` |
| `content` | Android | Special handling for contact display photos and, on API 29+, album thumbnails with a size hint | `A/fetch/ContentUriFetcher.kt:30-89` |
| `android.resource://package/id` | Android | Numeric id only, other packages allowed. XML becomes a drawable; vectors are drawn to a bitmap and marked as sampled. The name form was removed on purpose (`docs/upgrading_to_coil3.md:55`) | `A/fetch/ResourceUriFetcher.kt:31-83` |
| `blob:` | JS, Wasm | Object URLs, since 3.6.0 (`CL:44`) | `coil-core/src/jsCommonMain/kotlin/coil3/fetch/BlobUriFetcher.kt` |

## 1.13 `Uri`

`String.toUri(separator)` never throws. Properties: `scheme`, `authority`, `path`, `query`, `fragment` (percent-decoded), `separator`; `pathSegments`, `filePath` (native separators), `newBuilder()`, `Uri(...)` factory without parsing, `toString()` = the original string, equality on that string (`C/Uri.kt:11-32, 92-200`). Android: `Uri.toAndroidUri()`, `android.net.Uri.toCoilUri()`.

## 1.14 Callbacks

`ImageRequest.Listener`: `onStart`, `onCancel`, `onError`, `onSuccess` (`C/request/ImageRequest.kt:138-159`).

`EventListener` (per loader, one factory, one instance per request) adds: `resolveSizeStart/End`, `mapStart/End`, `keyStart/End`, `fetchStart/End(result?)`, `decodeStart/End(result?)`, `transformStart/End(bitmap)`, and on Android `transitionStart/End`. `EventListener.NONE`, `Factory.NONE`. There are no events for byte progress, cache lookups, queueing or retries.

`Target`: `onStart(placeholder?)`, `onError(error?)`, `onSuccess(result)`.

## 1.15 Android view layer in `coil-core`

| API | Behaviour | Where |
|---|---|---|
| `ViewTarget<T>` | `view`; optional `LifecycleObserver`, registered with the request | `A/target/ViewTarget.kt` |
| `GenericViewTarget<T>` | Sets the drawable, starts and stops animations with the lifecycle; `updateImage`, `updateAnimation` protected | `A/target/GenericViewTarget.kt:20-58` |
| `ImageViewTarget` (open) | For `ImageView` | `A/target/ImageViewTarget.kt` |
| `Transition`, `Transition.Factory`, `TransitionTarget`, `CrossfadeTransition(target, result, durationMillis = 200, preferExactIntrinsicSize = false)` | Crossfade only for success and never for `MEMORY_CACHE` | `A/transition/CrossfadeTransition.kt:43-65` |
| `CrossfadeDrawable(start, end, scale = FIT, durationMillis, fadeStart = true, preferExactIntrinsicSize = false)` | `Animatable2Compat`, passes tint, alpha, state on | `A/transition/CrossfadeDrawable.kt` |
| `ScaleDrawable(child, scale)` | | `A/size/ScaleDrawable.kt` |
| `CoilUtils.dispose(view)`, `CoilUtils.result(view)` | Works for any `View` | `A/util/CoilUtils.kt` |
| `Drawable.asImage([shareable])`, `Image.asDrawable(resources)`, `Bitmap.asImage([shareable])`, `Image.toBitmap([w, h, config])`, `DrawableImage`, `DrawableImage.SizeProvider`, `ImageDrawable` | Conversions | `A/Image.android.kt` |
| Source metadata: `AssetMetadata(filePath)`, `ContentMetadata(uri, assetFileDescriptor)`, `ResourceMetadata(packageName, resId, density)`; on all JVMs `ByteBufferMetadata(byteBuffer)` | Lets decoders open the original | `A/decode/ImageSource.kt`, `JC/decode/ImageSource.kt` |

## 1.16 Singleton (`coil`)

| API | Behaviour | Where |
|---|---|---|
| `SingletonImageLoader.get(context)` | Creates on first use. Order: factory that was set, `Application` implementing `Factory` (Android), default | `S/SingletonImageLoader.kt:19-21, 86-105` |
| `setSafe(factory)` | No-op if a custom loader exists; **throws** if the default one exists already; before the first `get`, the last call wins | `:36-51` |
| `setUnsafe(loader or factory)`, `reset()` | `@DelicateCoilApi`; the previous loader is not shut down | `:58-81` |
| `SingletonImageLoader.Factory` | `newImageLoader(context)` | `:117` |
| `Context.imageLoader`, `ImageView.load(data, imageLoader, builder)`, `ImageView.dispose()`, `ImageView.result` | Android | `coil/src/androidMain/kotlin/coil3/singletonImageLoaders.android.kt` |

The factory receives the application context (`CL:116`).

## 1.17 Logging, annotations, tooling

- `Logger { minLevel; log(tag, level, message, throwable) }`, levels Verbose, Debug, Info, Warn, Error; `DebugLogger(minLevel = Debug)`; inline helpers `Logger.log(tag, level) { }`. Debug logs explain why a cached image was not reused (`C/memory/MemoryCacheService.kt:92-197`, `CL:1207`).
- `@ExperimentalCoilApi` (warning), `@DelicateCoilApi` (warning), `@InternalCoilApi` (error).
- `Image` interface: `size` (bytes), `width`, `height` (-1 if there is none), `shareable`, `draw(canvas)`. Implementations: `BitmapImage`, `ColorImage(color, width, height, size, shareable)`, on Android `DrawableImage` (`C/Image.kt:8-51`, `C/ColorImage.kt`, `A/Image.android.kt:105`).
- All platforms: `Bitmap.asImage(shareable = true)`, `Image.toBitmap(width, height)`. Outside Android `Bitmap` and `Canvas` are the Skia types, and `toBitmap` also takes a colour type, alpha type and colour space (`N/Image.nonAndroid.kt:11-65`).
- Helpers: `IntPair`, `DecodeUtils` (`calculateInSampleSize`, `computeSizeMultiplier`, `computeDstSize`).
- Lint: one check, `CoilErrorFunction` (warning): Kotlin's own `error()` called inside a request lambda, which throws instead of setting the error image (`coil-lint/.../ErrorFunctionDetector.kt:114-149`). A builder function that shares a name with a stdlib function created the need for this check; a different name avoids it.
- R8: `GenericViewTarget` subclasses are kept because of an R8 9 bug (`CL:49`); the JVM artifact carries its own ProGuard rules; service loader code is written so that R8 can remove the lookup (`JC/util/ServiceLoaderComponentRegistry.kt:8-9`).
- Java: `@JvmStatic`, `@JvmOverloads`, `@JvmField`; interceptors, fetchers and decoders are documented as Kotlin only.

## 1.18 Documented behaviours to keep

| Behaviour | Documented in |
|---|---|
| Null data shows `fallback`, else `error` | KDoc `C/request/ImageRequest.kt:672-674`, `CL:849`; code `C/util/utils.kt:112-116` |
| A request without a target preloads into both caches | `docs/faq.md:9-20` |
| Requests on a view are cancelled when it is detached and restart when it is attached | Only in the KDoc of an internal class (`A/request/ViewTargetDisposable.kt:8-16`); the user docs do not mention it, although every `ImageView` app depends on it |
| An image already in memory can be the placeholder of a larger request | `docs/recipes.md:28-52` |
| Images are limited to 4096 x 4096 unless configured | `docs/upgrading_to_coil3.md:57` |
| First-party fetchers and decoders register themselves | `docs/upgrading_to_coil3.md:54` |
| A file's timestamp is not in the key by default, to avoid disk reads on main | `docs/upgrading_to_coil3.md:56` |
| Custom options through `Extras` on request, loader and `Options` | `docs/image_pipeline.md:103-162` |
| Libraries should use `coil-core` and pass a loader, not set the singleton | `docs/getting_started.md:77-78` |
| Shared element transitions need `allowHardware(false)` on both images, plus the start image's key as placeholder | `docs/recipes.md:97-107` |
| A target for `RemoteViews` (widgets, notifications) is not included; the docs show how to write one | `docs/recipes.md:109-142` |
| Writing the view size into the address of a request, with an interceptor (see 5.1.10 for what goes wrong) | `docs/recipes.md:176-226` |

---

# 2. The exact life of a request

## 2.1 `enqueue` on Android, `ImageView` target, called on the main thread

| # | Step | Thread | Suspends? | Code |
|---|---|---|---|---|
| 1 | `scope.async(Dispatchers.Main.immediate)`. On main it starts at once, inside the `enqueue` call. If the caller is itself inside a coroutine that runs on `Main.immediate` or `Unconfined`, the start is queued until that coroutine suspends (kotlinx.coroutines event loop rule). So `lifecycleScope.launch { imageView.load(url) }` is not synchronous, but still runs before the next frame | main | no | `C/RealImageLoader.kt:67-69` |
| 2 | Build the request delegate: lifecycle from the request, else from the view's context by walking `ContextWrapper`s | main | no | `:95-99`, `A/request/RequestService.android.kt:47-70`, `A/util/contexts.kt:99-108` |
| 3 | `assertActive()`: a detached view stores the request on the view and throws `CancellationException`. Nothing is called back | main | no | `A/request/RequestDelegate.android.kt:55-60` |
| 4 | `updateRequest`: second `Builder` and second `ImageRequest`, loader defaults, `ViewSizeResolver`, scale from `scaleType`, precision | main | no | `A/request/RequestService.android.kt:72-91` |
| 5 | `eventListenerFactory.create(request)` | main | no | `C/RealImageLoader.kt:105` |
| 6 | Null data check (throws into the `try`) | main | no | `:109-111` |
| 7 | `start()`: add the lifecycle observer, remove and add the target as observer, `setRequest(this)`, which **cancels the previous request of that view** | main | no | `A/request/RequestDelegate.android.kt:62-68` |
| 8 | `awaitStarted()` | main | until STARTED | `C/RealImageLoader.kt:117-119`, `A/util/lifecycles.kt:14-33` |
| 9 | Placeholder: look up `placeholderMemoryCacheKey`, else run the `placeholder` factory, then `target.onStart(...)`. This happens **before** the real image is looked up | main | no | `C/RealImageLoader.kt:122-123` |
| 10 | `eventListener.onStart`, `listener.onStart` | main | no | `:124-125` |
| 11 | Size. Fixed or already measured view: no suspension. Otherwise wait for `onPreDraw` | main | maybe | `:128-131`, `A/size/ViewSizeResolver.kt:34-65` |
| 12 | `withContext(interceptorCoroutineContext)`; empty by default, so no dispatch. User interceptors run here | main | no | `C/RealImageLoader.kt:134-144` |
| 13 | `EngineInterceptor`: `Options`, map, key, memory lookup | main | no | `C/intercept/EngineInterceptor.kt:51-67` |
| 14a | **Hit**: `SuccessResult` returned | main | no | `:70-72` |
| 14b | **Miss**: `withContext(fetcherCoroutineContext)` | main to IO | yes | `:75` |
| 15 | `updateOptions` (hardware bitmap limits), then per-request factories (rebuilds the registry), then the fetcher loop | IO | by fetcher | `:115-125` |
| 16 | `withContext(decoderCoroutineContext)`; same dispatcher by default, so no thread change; decoder loop. On Android the platform decoders wait for a semaphore of 4 | IO | maybe | `:129-131` |
| 17 | Close the source, whatever happened | IO | no | `:141-144` |
| 18 | Transformations, `prepareToDraw()`, in the **fetcher** context | IO | by transformation | `:147-148` |
| 19 | First time only: register memory pressure callbacks | IO | no | `:80` |
| 20 | Store in the memory cache | IO | no | `:83` |
| 21 | Back to main. The coroutine was suspended, so this is a post to the main looper | IO to main | | return of `withContext` |
| 22 | `target.onSuccess(image)`, through a transition if one is set and the source is not `MEMORY_CACHE` | main | no | `C/RealImageLoader.kt:147-150, 186-188` |
| 23 | `eventListener.onSuccess`, `listener.onSuccess` | main | no | `:189-190` |
| 24 | `finally { requestDelegate.complete() }`. For a view target this does nothing: observer and request stay attached so that the request can restart | main | no | `:162-164`, `A/request/RequestDelegate.android.kt:41-85` |
| 25 | `getDisposable(request, job)` runs after step 1 returned, so on a hit it runs after everything else | main | no | `C/RealImageLoader.kt:72` |

**On a hit with a measured, attached view and a started lifecycle there is no suspension at all**: steps 1 to 24 finish before `enqueue` returns. The Android test `cachedValueIsResolvedSynchronously` checks it (`DT/RealImageLoaderAndroidTest.kt:294-311`), and the same holds for the JVM code **[ran]** (`job.isCompleted` is true when `enqueue` returns).

## 2.2 Variations of `enqueue`

| Situation | Difference |
|---|---|
| Called off the main thread | Step 1 posts to main; nothing is synchronous |
| Android, target that is not a `ViewTarget`, or no target | `LifecycleRequestDelegate` if a lifecycle is given or found from `request.context`; one-shot, observer removed at the end (`A/request/RequestDelegate.android.kt:16-38`). Size falls back to ORIGINAL (`A/request/RequestService.android.kt:117-120`) |
| Android, application context as `request.context` | No lifecycle, no waiting for STARTED |
| iOS, desktop, web, Linux | `BaseRequestDelegate`: no lifecycle, no attach checks (`N/request/RequestService.nonAndroid.kt:21-27`). Same main context |
| JVM without a Main dispatcher (server, command line) | `enqueue` **throws** `IllegalStateException` ("Module with the Main dispatcher is missing") **[ran]**. `execute` works **[ran]**. Linux native has no Main dispatcher either, so I expect the same there (not run) |

## 2.3 `execute`

`needsExecuteOnMainDispatcher` decides (`C/RealImageLoader.kt:75-91`):

- **Outside Android: always false** (`N/RealImageLoader.nonAndroid.kt:11-13`). The private `execute` runs directly in the caller's coroutine. No `async`, no disposable, no dispatch. Target, listener, size resolver, interceptors, mapping, keys and lookup all run on the caller's thread.
- **Android: true** if the target is a `ViewTarget`, the size resolver is a `ViewSizeResolver`, or a lifecycle was set explicitly (`A/RealImageLoader.android.kt:29-36`). Then `async(Dispatchers.Main.immediate)` inside `coroutineScope`, and `await`.
- **Android otherwise** (this is what Compose uses): runs in the caller's coroutine.

Differences to `enqueue`: it never waits for STARTED (`C/RealImageLoader.kt:117-119`), and without a view target it does not search the context for a lifecycle (`A/request/RequestService.android.kt:58`).

A hit completes `execute` without suspending. I called it 7000 times with a continuation that throws when resumed; every call returned the result directly **[ran]**. So a non-suspending lookup is already possible in this design; Coil just has no API for it.

`executeBlocking` is `runBlocking { execute(request) }`.

## 2.4 Order of callbacks

Captured on the JVM **[ran]**:

```
MISS  target.onStart(placeholder) > event.onStart > listener.onStart > sizeStart > sizeEnd > mapStart > mapEnd
      > keyStart > keyEnd > fetchStart > fetchEnd > [decodeStart > decodeEnd > transformStart > transformEnd]
      > target.onSuccess > event.onSuccess > listener.onSuccess(NETWORK)
HIT   target.onStart(placeholder) > event.onStart > listener.onStart > sizeStart > sizeEnd > mapStart > mapEnd
      > keyStart > keyEnd > target.onSuccess > event.onSuccess > listener.onSuccess(MEMORY_CACHE)
```

(The bracketed part is from the code; my probe fetched ready images.) With an explicit `memoryCacheKey` the key events are skipped (`C/memory/MemoryCacheService.kt:47-49`). Android brackets `target.onSuccess` with `transitionStart/End` if a transition runs. Null data produces only `onError` events, without `onStart` (`DT/RealImageLoaderAndroidTest.kt:221-256`).

`EventListener` methods are called on whatever thread that stage runs on, so one listener instance sees calls from main and from IO threads.

## 2.5 What a hit costs, measured

JVM code path, `coil-core` 3.7.0, C1 only (no escape analysis, so closer to ART than C2 would be), counted per thread, average over 2000 calls after warm-up. Fetch count stayed 0 and every result came from `MEMORY_CACHE` **[ran]**. The bytes are reproducible; the times are only an indication, taken on a shared server CPU at lowest priority.

| Operation | Bytes allocated | Best batch |
|---|---|---|
| Build the `ImageRequest` | 376 | 0.24 µs |
| Build + `execute`, hit | 1720 | 2.0 µs |
| Build + `enqueue`, hit | 2088 | 5.4 µs |
| `memoryCache[key]` alone | 88 | 0.08 µs |
| `String.toUri()` alone | 360 | 0.60 µs |

So the lookup itself is about 5 % of the bytes of a hit. The rest is: a second `Builder`, `ImageRequest` and `Defined` for the merge; one `RealInterceptorChain` per interceptor level (`C/intercept/RealInterceptorChain.kt:30`); `withContext` scope; `Options`; parsing the string to a `Uri` again for every request (up to five substrings and a `ByteArray` as long as the longest part, `C/Uri.kt:273-329`); key and its map; `Value` copy with a map copy; `SuccessResult`; and for `enqueue` the `Deferred` and disposable.

Android adds, not measured: the delegate, two observer registrations plus one removal, a `ViewSizeResolver`, two boxed `Dimension`s and a `Size`, about three more maps in `resolveExtras` (`A/request/RequestService.android.kt:169-176`), and **two** `setImageDrawable` calls, one for the placeholder and one for the image.

## 2.6 Hit compared with miss

| | Hit | Miss |
|---|---|---|
| Thread changes | 0 | 2 (main to IO, IO to main) |
| Earliest time on screen | same frame | at least the next pass of the main looper after the work |
| Placeholder created and shown | yes, then replaced in the same call | yes |
| Contention | memory cache lock | IO pool (64 threads), Android semaphore (4) for platform decoders, memory cache lock |
| Extra work | none | `Options` may be rebuilt; the registry is rebuilt if the request has its own fetcher or decoder factory |

---

# 3. Semantics that are easy to get wrong

## 3.1 Cancellation

**What cancels a request.** `Disposable.dispose()`; a new request on the same view; the view being detached; the lifecycle reaching DESTROYED; the caller's scope (for `execute`); `shutdown()`, but only for `enqueue`d requests, because `execute` never joins the loader's scope (`C/RealImageLoader.kt:65-91, 167-172`).

**What is called back.** `onCancel` on the event listener and the request listener (`:153-155, 209-218`). The target hears nothing, so the placeholder stays. If the request ends before the `try` block (detached view, failing event listener factory), nobody hears anything (`:95-105`).

**What stops.** Cancellation is cooperative:

- Both Android decoders wait for the semaphore cancellably. Then `BitmapFactoryDecoder` decodes in `runInterruptible` (`A/decode/BitmapFactoryDecoder.kt:39-41`); `StaticImageDecoder` and the Skia decoder are one blocking call (`A/decode/StaticImageDecoder.kt:42-45`).
- Between transformations there is an `ensureActive()` (`C/intercept/EngineInterceptor.kt:258`).
- A decode that is already running when the request is cancelled runs to its end, and **its finished image is thrown away** **[ran]**: 0 entries in the memory cache afterwards. If the fetcher returns a ready image instead, the image is cached even though the request was cancelled **[ran]**. The difference comes from the extra `withContext` around decoding (`:129`), not from a decision.

**Any `CancellationException` counts as cancellation.** Neither `catch` checks whether the request's own job is cancelled (`C/RealImageLoader.kt:153`, `C/intercept/EngineInterceptor.kt:97`). A `withTimeout` inside an interceptor or fetcher, or a cancelled shared job, ends the request as "cancelled": `onCancel`, no error image, and `execute` throws to a caller that nobody cancelled **[ran]**. This includes the timeout interceptor from Coil's own docs, see 5.1.

**Disposable after completion.** For one-shot requests `isDisposed` is true once the job is complete. For view requests it becomes true only when another request replaces this one or `dispose()` is called, because the disposable represents "the view's image", not one job (`A/request/ViewTargetDisposable.kt:17-29`). On a detached view `isDisposed` is false while `job.isCancelled` is true (`DT/request/DisposableTest.kt:187-200`).

## 3.2 Lifecycle (Android only)

- `enqueue` waits for STARTED; `execute` does not (`C/RealImageLoader.kt:117-119`).
- Where the lifecycle comes from: `lifecycle(...)`, else the view's context, else (enqueue only) the request's context, by unwrapping `ContextWrapper` until a `LifecycleOwner` appears (`A/util/contexts.kt:99-108`). It does not use the view tree owner. For a view in a fragment the result is the **activity's** lifecycle, not the fragment view's.
- Once started, going to STOPPED does not pause or cancel anything. Only DESTROYED cancels.
- A lifecycle that is already DESTROYED: AndroidX delivers no event to an observer that is added then (**[ran]** on `LifecycleRegistry` 2.10.0), so the request neither starts nor ends. See 5.2.
- On every other platform there is no lifecycle, no attach or detach, and no memory pressure handling (`N/request/RequestService.nonAndroid.kt:21-27`, `N/util/SystemCallbacks.kt`).

## 3.3 View reuse and restart (Android only)

One `ViewTargetRequestManager` per view, stored as a view tag and registered as attach listener (`A/request/ViewTargetRequestManager.kt:18-34`).

- New request on a view: `setRequest` disposes the old one (`:93-96`).
- `load()` before the view is attached, which is the normal case in `onCreate` and `onBindViewHolder`: the first run stores itself on the view and throws `CancellationException`; attaching the view starts it again. So the first job of nearly every such request is a cancelled one, and a caller that awaits `disposable.job` right after `load()` gets a `CancellationException`.
- Detach cancels the job but keeps the request. Attach runs `imageLoader.enqueue(initialRequest)` again, with the original request, so loader defaults and scale type are evaluated again (`A/request/RequestDelegate.android.kt:51-53`).
- The same `Disposable` survives the restart; its `job` is replaced (`A/request/ViewTargetRequestManager.kt:59-66`, `DT/request/DisposableTest.kt:119-144`).
- The restart also happens when the request had completed successfully, see 5.2.
- `dispose()` can be called from any thread; the view is cleared by a coroutine in `GlobalScope` on main, which a later request cancels (`A/request/ViewTargetRequestManager.kt:68-83`).

## 3.4 Two identical requests at the same time

Nothing is shared. Eight identical concurrent requests produced eight fetches **[ran]**. Each one fetches, decodes, transforms and stores; the last store wins. The network artifact has an optional, experimental `DeDupeConcurrentRequestStrategy` that lets the others wait for the first download; the default is `UNCOORDINATED` (`coil-network-core/src/commonMain/kotlin/coil3/network/NetworkFetcher.kt:298`). Even with it, every request decodes for itself, and if the leader fails, the next waiter becomes leader and tries again, so N identical failing requests fail one after the other (`coil-network-core/src/commonMain/kotlin/coil3/network/ConcurrentRequestStrategy.kt:41-79`).

## 3.5 Size

- Resolved once, on main, **before** the interceptors and before any fetch (`C/RealImageLoader.kt:127-131`).
- Default resolver: `ImageView` with `CENTER` or `MATRIX`: ORIGINAL; any other view: `ViewSizeResolver`; no view: ORIGINAL (`A/request/RequestService.android.kt:108-121`).
- `ViewSizeResolver`, per dimension: `WRAP_CONTENT` gives `Undefined`; else layout params minus padding if positive; else measured size minus padding if positive; else not known yet (`A/size/ViewSizeResolver.kt:85-105`). If a dimension is unknown, it suspends until `onPreDraw`. A view that never gets a size keeps the request waiting for as long as it is attached; there is no timeout.
- Padding uses `paddingLeft/Right/Top/Bottom` only. Compound cases (`ScaleType` with `maxWidth`, `adjustViewBounds`) are not considered.
- A later change of the view size does nothing. The request is not run again, and the image is stretched by the view.
- Images are capped by `maxBitmapSize` even for ORIGINAL.

## 3.6 How a request inherits loader defaults

The merge happens inside the engine, not when the request is built. A `null` in `defined` means "unset". The effect differs by platform:

| Loader setting | Android views and `execute` | Other platforms | Compose, all platforms |
|---|---|---|---|
| cache policies, contexts, file system, placeholder, error, fallback | applied | applied | applied |
| `precision` | **ignored** | applied | **ignored** (always INEXACT unless set on the request) |
| `scale` (no builder function) | taken from `scaleType`, else FIT | default FIT | taken from `contentScale` |
| extras read with `ImageRequest.getExtra` | applied | applied | applied |
| extras read with `Options.getExtra` (fetchers, decoders, keyers) | applied | **not applied** **[ran]** | as on the platform |

Code: `A/request/RequestService.android.kt:72-91, 133-151, 169`; `N/request/RequestService.nonAndroid.kt:29-47`; `coil-compose-core/src/commonMain/kotlin/coil3/compose/AsyncImagePainter.kt:286-298`.

Two more rules:

- A request cannot unset a loader default for `placeholder`, `error`, `fallback` or any extra; `null` means "use the loader's" (`C/request/ImageRequest.kt:116-128`, `C/Extras.kt:97-99`) **[ran for extras]**. The workaround for images is a transparent `ColorImage`.
- `request.scale`, `precision` and so on have no meaningful value before execution. An unexecuted request reports `Defaults.DEFAULT`.

**Precision table on Android** (`HT/request/RequestServiceTest.kt:35-128`): `ImageView` with its own size: INEXACT. Explicit `size(...)`: EXACT. `ViewSizeResolver` of the same `ImageView`: INEXACT, of another view: EXACT. No size at all: INEXACT. A `ViewTarget` that is not an `ImageView`: EXACT.

## 3.7 Component order

- Mappers: **one pass**, in order; each mapper sees the output of the previous one (`C/ComponentRegistry.kt:46-54`). User mappers come first, so they see the raw data. A `Mapper<Uri, X>` therefore never runs for a request whose data is a `String`, because `StringMapper` runs after it **[ran]**: 0 calls for a `String`, 1 for a `Uri`.
- Keyers: first non-null key wins. There is no key at all if none applies, and then nothing is cached.
- Fetchers and decoders: first factory that creates an instance; if that instance returns `null` from `fetch()` or `decode()`, the search continues behind it. If it throws, the request fails; there is no fall-through on failure (`C/intercept/EngineInterceptor.kt:152-209`).
- User components always beat the service loader, which beats the built-ins (`C/RealImageLoader.kt:55-62`). So a user decoder that accepts everything disables SVG and GIF.
- `components { }` on the loader builder replaces earlier calls. On `imageLoader.newBuilder().components { }` this silently drops all components that the app registered before (`C/ImageLoader.kt:122-131`).
- A per-request `fetcherFactory` or `decoderFactory` is tried before all others and copies the whole registry for each miss (`C/intercept/EngineInterceptor.kt:117-122`).

## 3.8 Service loader

- Read lazily, on the first fetch or decode, off main. Sorted by `priority()`, higher first (`C/RealImageLoader.kt:255-279`).
- JVM and Android use `java.util.ServiceLoader`. Native and web targets have no such mechanism; there each artifact registers itself with an `@EagerInitialization` top-level property.
- Only Coil's own artifacts can use it: the registry and both target interfaces are `@InternalCoilApi`, which is an error to use (`C/util/ServiceLoaderComponentRegistry.kt:8-30`). A third-party fetcher or decoder must be added by hand in every app.
- `serviceLoaderEnabled(false)` turns it off; then every network, GIF, SVG and video component must be added by hand.
- `newBuilder()` on the loader keeps only the user's part, so service components are not duplicated.

## 3.9 Errors

| Where it is thrown | Outcome |
|---|---|
| Null data | `onError` with `fallback ?: error`, no `onStart` |
| Before the `try`: lifecycle lookup, `updateRequest`, `EventListener.Factory` | `enqueue`: the job is cancelled, no callback, nothing logged **[ran]**. `execute`: thrown to the caller |
| Placeholder factory, `target.onStart`, `onStart` listeners, size resolver | `ErrorResult` |
| User interceptor | Uncaught by the engine interceptor, caught by the loader: `ErrorResult` with the merged request |
| Mapper, keyer, fetcher, decoder, transformation, `EventListener` methods inside the engine | Caught in `EngineInterceptor` as `ErrorResult`, so user interceptors see a normal return value and can retry (`C/intercept/EngineInterceptor.kt:96-102`) |
| `OutOfMemoryError` and other `Error`s | Same as above, they do not crash **[ran]** |
| `CancellationException` from anywhere | Treated as cancellation, see 3.1 |
| `target.onSuccess`, `onSuccess` listeners | `target.onError` and `listener.onError` follow, the result becomes an `ErrorResult`, and the good image is replaced **[ran]** |
| `error` or `fallback` factory | Thrown out of `execute`, because it runs inside the `catch` **[ran]** |
| `target.onError`, `onError` listeners | Called from the `catch`: thrown out of `execute`, or lost in the `enqueue` job |

The error is only visible as `ErrorResult.throwable`. With no logger, an app that sets no listener never learns why an image is missing.

## 3.10 What an interceptor can and cannot do

Can: read and change the request (`withRequest`) and the size (`withSize`); call `proceed()` zero, one or many times; replace the result or its image; suspend.

Cannot:

- change `context`, `target` or `sizeResolver`, or set null data; each is checked on the request and on the result, with an `IllegalStateException` (`C/intercept/RealInterceptorChain.kt:19-50`);
- see mapped data, cache key, `Options`, the source, or the decoded image before it is stored;
- run between memory lookup, fetch and decode; `EngineInterceptor` is one block and always last;
- have its changes to a result cached;
- be added per request; interceptors exist only on the loader;
- wrap the `Chain` in an own implementation without losing the event listener and `isPlaceholderCached`, which are found with a cast (`C/util/utils.kt:92-96`).

Traps:

- It runs on **main** by default, and before the memory lookup, so slow code in an interceptor delays every hit.
- `chain.withRequest(ImageRequest.Builder(context)...)` loses all loader defaults (policies, extras, contexts). `chain.request.newBuilder()` keeps them **[ran]**.
- If it changes the listener, `onStart` goes to the old listener and `onSuccess` to the new one **[ran]**, because start uses the original request and success uses `result.request` (`C/RealImageLoader.kt:125, 190`).

## 3.11 Memory cache key and validity

Key = `(string, Map<String, String>)`:

- string: `memoryCacheKey`, else the first keyer's result for the **mapped** data. Request and loader options are not included. The only exceptions are built into two keyers: the file timestamp if `addLastModifiedToFileCacheKey` is on, and night mode for resources;
- map: `memoryCacheKeyExtras`, plus `coil#transformations`, plus `coil#size` if there are transformations and no explicit key (`C/memory/MemoryCacheService.kt:46-66`).

So size, scale and precision are not in the key. They are checked against the cached value (`:83-201`): a key that contains a size needs the same size; an unsampled image is valid for ORIGINAL or INEXACT; one pixel of difference is allowed; EXACT needs the same size, INEXACT accepts a larger image. On Android a hardware bitmap is refused if the request does not allow it (`A/request/RequestService.android.kt:201-237`).

Only images with `shareable = true` are stored. Animated drawables are not shareable, so GIFs are decoded again each time.

**The builder is order-dependent.** `transformations(...)` writes its key part into `memoryCacheKeyExtras` at build time (`C/request/imageRequests.kt:42-48`). `memoryCacheKey(Key?)` and `memoryCacheKeyExtras(map)` replace that map (`C/request/ImageRequest.kt:431-451`). See 5.1 for the wrong image this produces.

## 3.12 Loader lifetime

- `newBuilder()` shares the memory and disk cache instances (`C/ImageLoader.kt:106-116`). Shutting one loader down clears the memory cache of the other.
- After `shutdown()`: `enqueue` returns a cancelled job without any callback; `execute` keeps working and fills the cache again **[ran]**. Calling `shutdown()` on an unused loader creates the memory cache only to clear it (`C/RealImageLoader.kt:171`).
- Replacing the singleton does not shut the old loader down (`CL:977`), on purpose: requests may still use it.
- The singleton factory runs on whichever thread asks first. The KDoc promise "at most once" does not hold under a race, see 5.2.

---

# 4. Limits of the design

What cannot be expressed, or only awkwardly, because of the shape of the types and the control flow. The severity is my judgement for an app with image lists.

### 4.1 One request gives exactly one image. High

**Cause.** Every type in the chain returns one final value: `Interceptor.intercept(): ImageResult` (`C/intercept/Interceptor.kt:13`), `Fetcher.fetch()` (`C/fetch/Fetcher.kt:27`), `Decoder.decode()` (`C/decode/Decoder.kt:20`), `Target.onSuccess(Image)` (`C/target/Target.kt:23`), `execute(): ImageResult`. In addition the network fetcher reads the whole body to disk or into memory before it returns, and the response is only valid inside the HTTP client's block (`NetworkFetcher.kt:108-134`), so a decoder cannot work while bytes arrive.

**Not possible.** Progressive JPEG or interlaced previews, download progress, a thumbnail followed by the full image, "show the cached image now and the fresh one later".

**Situation.** A 4 MB photo on a slow connection: the user sees a grey box for the whole download, although the first scan of the file could be shown after a small part of it. Workarounds: two requests joined by `placeholderMemoryCacheKey`; progress through a private channel in the HTTP client.

### 4.2 Work is never shared. High

**Cause.** `EngineInterceptor` runs fetch and decode inside the caller's own coroutine, without a table of running work (`C/intercept/EngineInterceptor.kt:75-95`). Eight identical requests: eight fetches **[ran]**.

**Situation.** A chat that opens with 15 messages of one person and a cold cache: 15 downloads and 15 decodes of the same avatar. A detail screen that opens while its list image is still loading starts from zero. The optional network strategy shares the download only (3.4).

### 4.3 There is no order of work. High

**Cause.** A request has no priority (`C/request/ImageRequest.kt:36-113`). Work goes straight onto dispatchers (`C/intercept/EngineInterceptor.kt:75, 129`), and the Android decode semaphore is first come, first served (`A/RealImageLoader.android.kt:88`).

**Situation.** The app preloads 50 images for the next screen and the user scrolls: visible images wait behind the preloads. Nothing can be moved up, slowed down or paused once it has started. Workaround: a second dispatcher with limited parallelism for preloads, chosen when the request is built.

**On iOS, desktop and Linux there is no decode limit at all**: `SkiaImageDecoder` runs directly on `Dispatchers.IO` with its 64 threads (`N/RealImageLoader.nonAndroid.kt:27-33`). For CPU-bound decoding that is far too many, and nothing bounds the memory: each decode may produce up to 64 MiB (4096 x 4096 x 4). For pure Kotlin decoders this matters more than for Coil.

### 4.4 No way to ask "do you have it now?" High for Compose

**Cause.** The only entrances are `enqueue` and the suspending `execute` (`C/ImageLoader.kt:59-68`). A hit never suspends **[ran]**, so the answer is available, but there is no function for it. An app can combine the public `components.map`, `components.key` and `memoryCache[key]`, but the rules that decide whether the cached image fits (size, precision, hardware) are internal (`C/memory/MemoryCacheService.kt:83`).

**Situation.** `rememberAsyncImagePainter` starts in `State.Empty` even if the image is in memory (`docs/recipes.md:93`), so animations keyed on the state must filter this out by hand.

### 4.5 Interceptors cannot reach inside the engine. Medium to high

**Cause.** Mapping, key, lookup, fetch, decode, transform and store are one function in the last interceptor (`C/intercept/EngineInterceptor.kt:51-150`, `C/RealImageLoader.kt:61`).

**Not possible.** Change the bytes between fetch and decode (decryption, watermark removal); compute something from the pixels once and keep it with the cached image; store a changed image; know before `proceed()` whether it will be a hit; add an interceptor for one request.

**Situation.** Palette colours: Coil's recipe computes them in the success listener (`docs/recipes.md:7-26`), so again on every memory hit. Workaround for bytes: a fetcher factory that calls `components.newFetcher(...)` itself and wraps the result, then the same for decoders.

### 4.6 Size is one value and is needed first. Medium; high on desktop and foldables

**Cause.** `SizeResolver.size()` returns one `Size` (`C/size/SizeResolver.kt:17-26`) and is awaited before everything else (`C/RealImageLoader.kt:127-131`).

**Situation.** The user widens a desktop window or unfolds a phone: the image keeps the resolution of the small layout and looks soft until something starts a new request. The other effect, that the download waits for layout, normally costs one frame and matters little.

### 4.7 Correct keys depend on discipline. Medium, but silent

**Cause.** The key holds the data plus whatever somebody added by hand (`C/memory/MemoryCacheService.kt:46-66`). Extras do not affect it; the author of an option must also call `memoryCacheKeyExtra` (`docs/upgrading_to_coil3.md:58`).

**Situation.** Coil misses it for five of its own options (5.2), and the builder can lose it (5.1). The symptom is a wrong image that appears only after a certain order of screens, which is very hard to reproduce.

### 4.8 An error is the end. High

**Cause.** Any throwable becomes one final `ErrorResult(image, request, throwable)` (`C/request/ImageResult.kt:86-101`). An exception in a decoder does not try the next decoder; only `null` does (`C/intercept/EngineInterceptor.kt:195-209`). Connectivity is checked once per fetch (`NetworkFetcher.kt:216`).

**Not possible without own code.** Another source ("CDN A, then CDN B, then the bundled file"), retry with delays, "do not ask for this 404 again for a minute", reload when the network returns, "was this the network, the server, the file or the decoder?"

**Situation.** A deleted product image in a list is requested again on every bind. An app that wants any of this writes its own interceptor and must know the exception classes of its HTTP library to tell a 404 from a lost connection.

**For us.** With platform decoders and pure Kotlin decoders side by side, "the first one failed, try the other" is a normal case. Coil's loop cannot do it.

### 4.9 Cancelled means lost. Medium

**Cause.** The work belongs to the coroutine of the requester. A decode that finishes after the cancellation is dropped **[ran]**, and a download is aborted wherever it is.

**Situation.** Fast scrolling up and down over the same rows. Leaving a screen at 90 % of a download. There is no option to finish what is nearly done.

### 4.10 The result says little. Medium; high for zoom and monitoring

**Cause.** `SuccessResult` has no original size, format, byte count, response headers or durations (`C/request/ImageResult.kt:24-61`). `isSampled` tells that the original was larger, not how large.

**Situation.** A zoom view needs the full dimensions to plan its tiles, and must open the file again. A dashboard of load times must match pairs of `EventListener` calls from several threads.

### 4.11 Animated images are outside the cache. Medium; high for chat

**Cause.** Only shareable images are stored (`C/memory/MemoryCacheService.kt:209-214`), and on Android every drawable that is not a `BitmapDrawable` is not shareable (`A/Image.android.kt:77-83`), because the drawable holds both the pixels and the playback position.

**Situation.** The same sticker 20 times in a chat: 20 reads and 20 decoders. Splitting an animation into shared frames and a per-view player removes the reason.

### 4.12 The engine is Android first. High on iOS

- No reaction to memory warnings outside Android: a no-op with a TODO (`N/util/SystemCallbacks.kt:9-13`). An iOS app keeps its full image cache when the system asks for memory.
- No lifecycle or visibility outside Android.
- `enqueue` needs a Main dispatcher, so a server or command line tool can only use `execute` **[ran]**.
- Every request needs a `PlatformContext`, and every result holds its request and therefore the context (`C/request/ImageResult.kt:33`). Keeping a result in a view model keeps the Activity.

### 4.13 One observer, one target, one request per view. Low to medium

**Cause.** `listener` and `target` are single fields, the loader has a single `EventListener.Factory`, and there is no composite class. A view has one current request (`A/request/ViewTargetRequestManager.kt:36-49`).

**Situation.** Two image parts of one view (background and icon of a button) need two requests with the same `view`; the second cancels the first. A library that wants to observe requests must wrap the app's listener.

### 4.14 Smaller limits. Low

- User mappers do not see the `Uri` made from a `String` **[ran]**; the pass is not repeated (`C/ComponentRegistry.kt:46-54`).
- The registry can only be appended to; a built-in cannot be removed, replaced or moved (`:120-196`).
- Third-party artifacts cannot register themselves the way Coil's own do (3.8).
- A request cannot switch off a loader's placeholder, error image or extra (3.6).
- Rewriting the address by size, the usual way to use an image CDN, turns one picture into unrelated ones. For 400, 300, 200 and 100 px the documented approach gives 4 fetches and 4 cache entries; without rewriting it is 1 and 1, because the 400 px image serves the smaller requests (INEXACT) **[ran]**. The cache only knows the rewritten address.
- `Options` and `DecodeResult` have no region, so tiled display of very large images is outside the library.

**What is not a limit.** For normal addresses the hit path is not slow: about 1.7 KB and a few microseconds (2.5). A library that only makes this faster will not be noticed. Data URIs are the exception (5.1.15).

---

# 5. Bugs, races and wasted work

## 5.1 Verified by running

**1. The documented timeout interceptor never shows an error.** `withTimeout` throws a `CancellationException`; both `catch` blocks treat it as the request's own cancellation. Result: `onCancel`, no error image, `execute` throws **[ran]**. In the docs' own example (`docs/image_pipeline.md:131-155`, `AsyncImage` with `timeout(10.seconds)`) the painter stays in `State.Loading` until the model changes, because `launchJob` has no `catch` (`AsyncImagePainter.kt:228-240`, read). Any library code that lets a `CancellationException` escape has the same effect.

**2. Builder order can put the wrong image on screen.** `transformations(...)` followed by `memoryCacheKey(null as MemoryCache.Key?)` or `memoryCacheKeyExtras(map)` removes the transformation from the key. In my run a request with `blur` got the cached result of a request with `circle` **[ran]**. Cause: `C/request/imageRequests.kt:42-48` writes into a map that `C/request/ImageRequest.kt:431-451` replaces. A helper that always calls `memoryCacheKey(optionalKey)` last is enough.

**3. Loader-level extras never reach fetchers, decoders and keyers outside Android.** `Options` gets `request.extras` only (`N/request/RequestService.nonAndroid.kt:46`), and `Options.getExtra` does not know the loader (`C/Extras.kt:101-103`) **[ran]**. Effects: a loader-wide `maxBitmapSize` is ignored on iOS, desktop and web, so an app that lowers it to save memory gets no protection; `addLastModifiedToFileCacheKey` has no effect; every custom loader-level option is ignored. The Android service merges them (`A/request/RequestService.android.kt:169`), and `CL:352` describes that fix. A second effect, read only: the cache check uses the loader value (`C/memory/MemoryCacheService.kt:134`) and the decoder does not, so EXACT requests larger than the configured maximum never hit.

**4. View targets lose their lifecycle after any restart.** `start()` registers the new target first and then disposes of the old request, whose `dispose()` removes *its* target from the same lifecycle (`A/request/RequestDelegate.android.kt:62-80`, `A/request/ViewTargetRequestManager.kt:93-96`). On a restart it is the same object; on a second `load()` it is an equal one (`ImageViewTarget` is `@Poko`), and the registry's map compares by equality. I replayed this order on the real `LifecycleRegistry` 2.10.0 **[ran; Coil's Android classes themselves were not executed]**:

| Case | Does the target still get `onStop`? |
|---|---|
| First request, view already attached | yes |
| `load()` before attach (`onCreate`, `onBindViewHolder`), then attach | **no** |
| Detach, then attach | **no** |
| Second `load()` on the same `ImageView` | **no** |
| Same as the third, but old request disposed first | yes |

So the promise that animations stop with the lifecycle (`A/target/GenericViewTarget.kt:35-57`) holds only for the first request of a view that is already attached. For the built-in drawables I expect little harm, because an invisible window does not draw (platform knowledge, not checked). A custom `ViewTarget` that releases something in `onStop` or `onDestroy` never does. No test covers it.

**5. A listener that throws destroys a good result.** If `target.onSuccess` or a success listener throws, the target gets `onError` and the image is replaced by the error image (`C/RealImageLoader.kt:147-161`) **[ran]**. A crash in an analytics callback becomes a broken picture.

**6. Failures before the `try` block vanish.** An `EventListener.Factory` that throws produces no callback and no log; the job is just cancelled (`C/RealImageLoader.kt:95-105`) **[ran]**. The scope's `CoroutineExceptionHandler` cannot see it, because `async` keeps exceptions for `await`.

**7. EXACT plus a ready image of another size never hits.** `ImageFetchResult` is stored without scaling (`C/intercept/EngineInterceptor.kt:132-139`), and the check demands the exact size. Ten requests: ten fetches; with INEXACT: none **[ran]**. EXACT is the default outside Android and Compose.

**8. A per-request decoder poisons the cache.** `decoderFactory(BlackholeDecoder.Factory())` without `memoryCachePolicy(DISABLED)` stores an empty image under the normal key, and the next normal request shows it **[ran]**. The FAQ mentions the policy, but not what happens without it (`docs/faq.md:22-33`).

**9. File names are damaged.** `percentDecode` writes each non-ASCII char as one byte when the same component also has an escape, and accepts signs as hex digits (`C/Uri.kt:332-361`): `/files/日本%20語.jpg` and `/files/50%-10 off.jpg` become garbage. A plain `String` path is also cut at `#` and `?`. `File` and `Path` inputs are safe **[ran]**. Network URLs are safe, because the raw string is used.

**10. `Uri.newBuilder().build()` changes the address.** Decoded parts are joined without encoding them again: `a%2Fb%20c?q=1%262` becomes `a/b c?q=1&2` (`C/Uri.kt:115-141`) **[ran]**. The documented recipe that writes the size into the address (`docs/recipes.md:194-196`) is built on this and calls `query(...)`, which also replaces the query that is there. The same calls on `coil3.Uri` **[ran]**:

| Before | After |
|---|---|
| `https://e.com/i.jpg?sig=x%2By` | `https://e.com/i.jpg?width=100&height=50` (signature gone) |
| `https://e.com/track%231.jpg` | `https://e.com/track#1.jpg?width=100&height=50` (so the server is asked for `/track`) |
| `https://e.com/50%25.jpg` | `https://e.com/50%.jpg?width=100&height=50` (invalid escape) |

**11. Only base64 data URIs load.** `data:image/svg+xml,%3Csvg...`, the form that web tools produce for SVG, fails (`C/fetch/DataUriFetcher.kt:20-21`) **[ran]**. `CL:205` announces the encoding as optional.

**12. The placeholder is built for hits.** The factory runs and `target.onStart` is called before the lookup (`C/RealImageLoader.kt:122-123`) **[ran]**. On Android with `placeholder(R.drawable.x)` each bind loads a drawable from resources, sets it and replaces it in the same call.

**13. A finished decode is thrown away** if the request was cancelled meanwhile, while a ready image from a fetcher is kept (3.1) **[ran]**.

**14. A loader keeps working after `shutdown()`.** The KDoc says "Cancel any new and in progress requests"; `execute` still loads and fills the cache **[ran]**.

**15. A memory hit for a data URI costs time in proportion to its length, on main.** The string is parsed, copied and decoded again for each request (`C/Uri.kt:273-329`), and the complete string is the cache key (`C/key/UriKeyer.kt:8-10`). The cache does not count the key in its size. Measured hits **[ran]**, same conditions as 2.5:

| Image inside the data URI | Allocated per hit | Best time per hit | Key length |
|---|---|---|---|
| 4 KB | 12 KB | 0.06 ms | 5,358 chars |
| 100 KB | 268 KB | 0.8 ms | 133,358 chars |
| 1 MB | 2.7 MB | 7.7 ms | 1,333,358 chars |

Apps that receive inline images from a server pay this for each bind.

## 5.2 Verified by reading

**1. `ImageLoader.Builder.precision` does nothing on Android and in Compose.** The Android service overwrites it whenever the request did not set it (`A/request/RequestService.android.kt:86-88, 133-151`), and so does the Compose painter (`AsyncImagePainter.kt:295-298`). That covers nearly all users.

**2. Re-attaching a view runs a finished request again.** `complete()` is a no-op for view targets, so `currentRequest` stays and `onViewAttachedToWindow` enqueues it (`A/request/ViewTargetRequestManager.kt:99-106`). With a hit the image is set twice more. If the entry was evicted, or the image is animated and never cached, the placeholder replaces the visible image and everything is loaded again. Typical trigger: `ViewPager`, tabs, or returning to a fragment.

**3. A request on a DESTROYED lifecycle waits for ever.** `awaitStarted` registers an observer (`A/util/lifecycles.kt:14-33`), and AndroidX delivers nothing to it (**[ran]** for that half). Without a view target nobody cancels the job: no callback comes, and the loader's scope holds the request, its target and the Activity until `shutdown()`. Trigger: a callback that calls `enqueue` after the screen is gone.

**4. Options that change pixels are not in the key.** `colorSpace`, `premultipliedAlpha`, `bitmapConfig`, `allowRgb565` (`A/request/imageRequests.android.kt:125-346`) and per-request decoders. An avatar decoded as RGB_565 for a list is then used for the full-quality view if the size fits.

**5. The resource key contains only night mode** (`A/key/AndroidResourceUriKeyer.kt:10-16`). A vector with theme colours, or a drawable that differs by language, density or layout direction, can come from the cache in the wrong variant if the process survives the change.

**6. The singleton factory can run more than once.** `updateAndGet` retries after a lost race, and the guard is a local variable of each caller (`S/SingletonImageLoader.kt:86-105`). Two threads that call `get` at the same moment can both build a loader. The KDoc guarantees "at most once".

**7. Transformations run in the fetcher context** (`C/intercept/EngineInterceptor.kt:147`), not in the decoder context. An app that sets a CPU-sized decoder dispatcher still runs its blur on the I/O dispatcher.

**8. `execute` on a detached view throws `CancellationException`** into a caller that was not cancelled (`A/request/RequestDelegate.android.kt:55-60`), and the same happens if the view is detached later.

**9. The JAR is opened again for each image** (`JC/fetch/JarFileFetcher.kt:35`). `openZip` reads the archive's directory every time. Compose resources on desktop take this path.

**10. The recommended preload decodes at full size.** Without a target the size is ORIGINAL (`A/request/RequestService.android.kt:117-120`), so `docs/faq.md:13-20` puts bitmaps of up to 4096 x 4096 in memory for images that may be shown as thumbnails.

**11. The crossfade no longer checks whether the view is visible.** `CL:1220` and `CL:861` added the check; there is no `isShown` left in the code, and no entry records the removal.

**12. A descriptor can leak**: `ContentUriFetcher` opens the source and then calls `getType` (`A/fetch/ContentUriFetcher.kt:50-58`). If the provider throws there, nobody closes the descriptor.

**13. Dead code**: `when (map) { booleanFlag -> ... }` compares a map with a Boolean and never matches (`C/request/ImageRequest.kt:309-316, 701-705`). The next branch does the right thing, at the price of one more copy per call.

**14. Two loaders, two semaphores.** The decode limit belongs to a loader (`A/RealImageLoader.android.kt:88`), so a second loader doubles the parallel decodes.

**15. Each `load()` on a view that is not attached yet runs twice and throws once.** The first pass builds a delegate and a job only to throw a `CancellationException` with a stack trace (`A/request/RequestDelegate.android.kt:55-60`); attaching repeats everything. This is the normal path in `onBindViewHolder` and `onCreate`.

## 5.3 Suspected

**A nested `load()` from a synchronous callback during a restart.** `isRestart` is set before `enqueue` and cleared in `getDisposable`, after the request has run (`A/request/ViewTargetRequestManager.kt:59-66, 99-106`). If the restarted request is a hit and its listener calls `load()` on the same view, the inner call should consume the flag and get the old disposable, and the outer one a new disposable for a request that is already replaced. I traced it by hand and did not run it.

## 5.4 Where the docs and the code disagree

| Docs | Code |
|---|---|
| `Options` gives access to loader-level extras (`docs/image_pipeline.md:157-160`) | Only on Android **[ran]** |
| Timeout interceptor recipe (`:131-143`) | Reported as cancellation, no error **[ran]** |
| "each `ImageLoader` has its own memory cache, disk cache" (`docs/image_loaders.md:5`) | The default disk cache is one instance for the process (`C/ImageLoader.kt:357-359`) |
| Data URI: base64 optional (`CL:205`) | Required **[ran]** |
| `shutdown()`: "Cancel any new and in progress requests" | `execute` is unaffected **[ran]** |
| `SingletonImageLoader`: factory invoked at most once | Not under a race |
| `ViewTarget`: observer "unregistered when the request completes" (`A/target/ViewTarget.kt:10-11`) | It is unregistered by a later restart or request, not by completion |
| `precision` on the loader builder | No effect on Android and in Compose |
| Recipe `UrlSizeInterceptor` (`docs/recipes.md:181-212`) | Cannot compile as printed (read, not compiled): it calls `newBuilder()`, which only `coil3.Uri` has (`C/Uri.kt:34`), on a value that it converts to `android.net.Uri` |

---

# 6. What Coil gets right, and how a rewrite would break it

| # | Behaviour | Evidence | How a rewrite breaks it |
|---|---|---|---|
| 1 | A memory hit is on screen before `enqueue` returns | `DT/RealImageLoaderAndroidTest.kt:294-311`. Version 0.12.0 moved the lookup off main (`CL:1054-1056`), a later release moved it back (`CL:1004-1005`) | Any dispatch, flow or background key computation before the lookup: lists flicker while scrolling |
| 2 | `execute` runs in the caller's coroutine and dies with it | `CT/RealImageLoaderTest.kt:44`; no `async` in Compose (`CL:351`) | Launching into an own scope: leaked work, and one extra frame |
| 3 | Detach cancels, attach restarts, the caller's `Disposable` stays valid | `DT/request/DisposableTest.kt:119-144` | New handle per restart: `dispose()` hits the dead job and the image comes back |
| 4 | A new request on a view cancels the old one | `DT/request/DisposableTest.kt:147-169` | A slow old image lands on a recycled row |
| 5 | A detached view does not start work, but the request is remembered without leaking | `:187-200`, `CL:1011` | Fragment views that are never attached keep the request and the Activity |
| 6 | The view size waits for `onPreDraw`, resumes once, and unregisters even when the view tree observer was replaced | `A/size/ViewSizeResolver.kt:42-63, 107-113` | Double resume crash; a listener that stays on every draw |
| 7 | Layout params come before the measured size; padding is subtracted; `WRAP_CONTENT` means undefined | `:85-105`, `HT/size/ViewSizeResolverTest.kt:38-81`; the rule for `WRAP_CONTENT` changed several times (`CL:957`) | A recycled view reports its old size, so the wrong size is decoded |
| 8 | `CENTER` and `MATRIX` load the original size | `HT/request/ImageRequestTest.kt:127`, `CL:954` | Images look zoomed out |
| 9 | INEXACT only if the same `ImageView` defines the size and shows the image | `HT/request/RequestServiceTest.kt:35-128`, `CL:1218` | Custom targets get images of an unexpected size |
| 10 | One pixel of tolerance when a cached image is checked, and a rounding fix | `C/memory/MemoryCacheService.kt:174-177`, `CL:1219`, `CL:862` | Cache misses for ever, because sampling rounds differently from layout |
| 11 | With transformations, the requested size is part of the key, because the output size says nothing about the input | `:60-63`, `CL:1212` | Either permanent misses or a small rounded image stretched to a large view |
| 12 | The size cap is taken into account in the cache check | `:133-145`, `CL:223`, `CL:119` | Images above the cap are decoded on every bind |
| 13 | Hardware bitmaps are refused for software-drawn views, for requests that need pixels, and near the file descriptor limit on API 26 and 27 | `A/request/RequestService.android.kt:201-258`, `A/util/hardwareBitmaps.kt:59-106`, `CL:1409` | Crashes "software rendering doesn't support hardware bitmaps"; crashes on old Android versions |
| 14 | The source is closed on every path, even if an event listener throws | `C/intercept/EngineInterceptor.kt:141-144, 169-175` | Descriptor leaks and disk cache entries that stay locked |
| 15 | Images that cannot be shared are never cached; shared drawables are mutated | `C/memory/MemoryCacheService.kt:211`, `CL:968`, `CL:967`, `CL:899` | One GIF in two views: the second does not play; tint or alpha leaks into other views |
| 16 | A weak layer behind the strong cache finds images that are still on screen after trimming | `CL:133`, `CL:12` | After returning to the app visible images are decoded again |
| 17 | Memory callbacks are registered late, off main, with a weak reference to the loader | `A/util/SystemCallbacks.kt:29-65`, `DT/util/SystemCallbacksTest.kt:31`, `CL:388`, `CL:488` | Slow app start; loaders that are never freed |
| 18 | The background limit is undone only if the app did not change the size meanwhile | `A/util/SystemCallbacks.kt:149-158`, `DT/util/SystemCallbacksTest.kt:109` | The app's own setting is overwritten |
| 19 | Interceptors cannot swap context, target or size resolver, and `proceed()` can be called again | `CT/intercept/RealInterceptorChainTest.kt:22-135` | Images delivered to the wrong view; retry interceptors stop working |
| 20 | Components that the app adds beat those found automatically | `C/RealImageLoader.kt:55-62` | The app cannot override a bundled decoder |
| 21 | The service loader code can be optimised by R8; native and web register at start-up | `JC/util/ServiceLoaderComponentRegistry.kt:8-21` | Slow first image; missing components in release builds only |
| 22 | The placeholder factory does not run without a target | `HT/request/ImageRequestTest.kt:111` | Preloads inflate drawables for nothing |
| 23 | Resources use the request's context (theme), the singleton uses the application context | `CL:1012`, `CL:116` | Wrong colours, or a leaked Activity |
| 24 | Windows, UNC, `jar:file:` and `file:///` with escapes | `CT/UriTest.kt`, `CL:10`, `CL:472`, `CL:490` | Compose resources fail on Windows only |
| 25 | No crossfade for memory hits; the fade starts opaque if the placeholder was the cached image | `HT/transition/CrossfadeTransitionTest.kt:35`, `A/transition/CrossfadeTransition.kt:34, 59` | Flashing while scrolling; a dip in brightness between small and large image |
| 26 | `dispose()` is safe from any thread | `A/request/ViewTargetRequestManager.kt:76-83`, `CL:1316` | Crashes from worker threads |
| 27 | Network on the main thread fails at once instead of blocking | `NetworkFetcher.kt:100-104`, `CL:944` | A frozen app when somebody sets a main dispatcher |
| 28 | Contexts are compared by `ContinuationInterceptor`, not by `CoroutineDispatcher` | `CL:80` | Wrong thread decisions under test schedulers or custom interceptors |
| 29 | The log says why a cached image was not used | `C/memory/MemoryCacheService.kt:92-197`, `CL:1207` | Users cannot find out why they get misses |
| 30 | On the web, decoding runs in a worker | `CL:106` | The page freezes during a decode; a pure Kotlin decoder on JS or Wasm has this problem from day one |

Two choices that look like omissions but are deliberate: `shutdown()` is optional (`CL:1102`), and replacing the singleton does not shut the old loader down (`CL:977`), because requests may still use it.

---

# 7. What a better engine would do

Ranked by how much they improve on Coil and by how hard they are to add later.

| # | Idea | Answers | Cost | When |
|---|---|---|---|---|
| 7.1 | Resolve first, then run; `peek` | 4.4, 5.1.12, 5.2.15 | medium | first version, it shapes everything |
| 7.2 | Options that declare what they affect | 4.7, 5.1.2, 5.1.8, 5.2.4 | low | first version |
| 7.3 | One merge of defaults for all platforms, with three states | 3.6, 5.1.3, 5.2.1 | low | first version |
| 7.4 | Own job decides what is a cancellation; callbacks cannot change results | 5.1.1, 5.1.5, 5.1.6 | low | first version |
| 7.5 | Events instead of one result | 4.1 | types: low; progressive decoding: high | types in the first version |
| 7.6 | Shared jobs in the engine's scope | 4.2, 4.9 | medium to high | first version, at least the structure |
| 7.7 | Errors that can be acted on | 4.8 | medium | error types first, the rest later |
| 7.8 | A scheduler | 4.3 | medium | second step |
| 7.9 | Interceptors at three places | 4.5 | medium | second step |
| 7.10 | View layer: fewer restarts, right order | 5.1.4, 5.2.2, 5.2.3 | low | with the view module |
| 7.11 | Size that may grow | 4.6 | medium | later |
| 7.12 | Results that explain themselves | 4.10 | low | first version |
| 7.13 | Memory and visibility signals on every platform | 4.12 | low to medium | second step |
| 7.14 | Registry editing, repeated mapping, honest paths | 4.14, 5.1.9 to 5.1.11, 5.1.15 | low | first version |

## 7.1 Resolve first, then run

Split the work into a pure step that decides everything, and a step that does it.

```kotlin
/** No I/O, no suspension. The only place where defaults are merged and keys are built. */
internal class Plan(
    val data: Any,              // after mapping
    val source: SourceKey,      // which bytes
    val variant: VariantKey,    // which pixels
    val options: ResolvedOptions,
)

interface ImageLoader {
    /** Memory only. Never suspends, never calls back. */
    fun peek(request: ImageRequest, size: Size): SuccessResult?
    fun load(request: ImageRequest): ImageHandle
    suspend fun execute(request: ImageRequest): ImageResult
    fun events(request: ImageRequest): Flow<ImageEvent>
}
```

```
load:  size known already?  -> plan -> memory hit -> Success. No placeholder, no job, no coroutine.
       otherwise            -> Placeholder -> size -> plan -> memory -> join a shared job (7.6)
```

Coil shows that this works: its hit path never suspends **[ran]**. Only the order of the steps and a missing function are in the way.

*Price.* Code that rewrites requests before the lookup (add the size to a CDN URL) must be synchronous:

```kotlin
fun interface RequestTransformer { fun transform(request: ImageRequest, size: Size): ImageRequest }
```

Suspending interceptors then run only on a miss, and can run off main by default. This solves both halves of Coil's dilemma of 0.12.0 (part 6, row 1): a slow interceptor can no longer delay hits.

Keep the original data as the identity of the picture and treat the rewritten address only as the place to download from. Then a larger cached image still serves a smaller request, which Coil loses here (4.14).

*Risk.* A mapper or keyer that needs I/O (file timestamp) breaks the promise. Let a keyer answer "needs I/O"; such a request is resolved on a worker and can never be a synchronous hit. Say so in its documentation.

## 7.2 Options that declare what they affect

```kotlin
enum class Affects { NOTHING, BYTES, PIXELS }

val colorSpace = ImageOption<ColorSpace?>(name = "colorSpace", default = null, affects = Affects.PIXELS)
```

`resolve` builds both keys from the final, merged options. Builder order, forgotten key extras, transformations and per-request decoders can no longer produce a wrong image, because nobody writes keys by hand any more. A decoder and a transformation take part with their own `cacheKey`.

*Risk.* Too much in the key lowers the hit rate. Some options need "good enough" instead of "equal": a larger image satisfies a smaller request; a software bitmap satisfies a request that allows hardware bitmaps. Give an option an optional `satisfies(cached, wanted)`; the default is equality. Coil already does this for size and hardware bitmaps, by hand.

## 7.3 One merge, three states

- States: *unset*, *explicitly none*, *value*. `placeholder(null)` means none; not calling it means the loader's default.
- Order: request, then loader, then what the target suggests (scale type, view size, content scale), then the library default. Coil puts the target above the loader, which is why `precision` on the loader does nothing.
- The merge lives in common code. A platform only supplies suggestions. Test it once, with the same table on every target.

*Risk.* People who port from Coil expect `null` to mean "use the default". Mention it in the migration guide.

## 7.4 Cancellation and callbacks

```kotlin
catch (e: CancellationException) {
    if (!currentCoroutineContext().job.isActive) throw e      // this request was cancelled
    fail(ImageError.Aborted(e))                               // somebody's timeout or shared job
}
```

I checked the rule on the real libraries: seen from outside all interceptors, the request's own job is still active after an expired `withTimeout` and after a shared job was cancelled by somebody else, and inactive after `dispose()` **[ran]**. The check must sit at the outermost level of the request: inside the `withTimeout` block the current job is the timeout's own and is inactive, so there the exception passes on, which is right.

- Every step that can fail, including the creation of listeners, is inside the guarded part, so there is always exactly one final callback.
- Each user callback runs in its own `try`. A failure goes to the logger and to an `onCallbackError` hook of the loader; it never changes the result.

*Risk.* Swallowed exceptions hide bugs in the app. Log them as errors by default.

## 7.5 Events instead of one result

```kotlin
sealed interface ImageEvent {
    class Placeholder(val image: Image?) : ImageEvent
    class Progress(val bytesRead: Long, val totalBytes: Long?) : ImageEvent
    class Preview(val image: Image) : ImageEvent                       // incomplete pixels
    class Success(val result: SuccessResult, val isFinal: Boolean) : ImageEvent   // false: a fresher one follows
    class Failure(val result: ErrorResult) : ImageEvent
}
```

`execute` returns the final event, so simple users see no difference. Put the types into the first version even if only `Success` and `Failure` are sent; adding them later breaks every `Target` and `Decoder`.

*Price.* The decoder must accept input that is still growing, and the disk cache must allow reading an entry while it is written. Coil's network fetcher and cache allow neither (4.1).

*Risks.*

- Each preview is a full bitmap. Decode previews at display size into one reused buffer, limit their rate, skip them if the final image is near.
- Previews must never reach the memory cache or an `execute` caller.
- For slow receivers keep only the newest event. Do not queue images.
- Use a plain callback inside the engine and offer `Flow` as an adapter; the synchronous hit must not depend on when somebody collects.

## 7.6 Shared jobs in the engine's scope

Two tables of running work: bytes by `SourceKey`, pixels by `VariantKey`. Two sizes of one photo cause one download and two decodes. A request only subscribes and leaves.

- No subscriber is a leader. The job runs in the engine's scope and reports a failure to all. This avoids both defects of Coil's strategy: the hang after a cancelled waiter (`CL:35`) and N failures in a row (3.4).
- When the last subscriber leaves, a policy decides: cancel, finish the download, or finish the decode. Finishing a decode that has started is a good default for platform decoders, which cannot be stopped anyway; Coil throws that image away **[ran]**.
- The priority of a job is the highest of its subscribers and is computed again when one leaves.

*Price.* Dispatchers belong to the loader. A shared job cannot run in the context of one request.

*Risks.*

- Requests that look equal but are not: authorisation headers, method, body and cache policy must be in `SourceKey`.
- Themed Android resources depend on the caller's context. Do not share them, or put the theme into the key.
- One request's timeout must end its subscription, not the job.
- This is the part most likely to have races. Test it with random joins and cancellations before anything is built on top.

## 7.7 Errors that can be acted on

```kotlin
sealed class ImageError : Exception() {
    class Network(val offline: Boolean, override val cause: Throwable) : ImageError()
    class Http(val code: Int) : ImageError()
    class Unsupported(val detected: String?) : ImageError()       // no decoder for this format
    class Corrupt(val attempts: List<Attempt>) : ImageError()     // which decoders tried, and why they failed
    class Aborted(override val cause: Throwable) : ImageError()
}

ImageRequest(url) {
    fallbackData(mirrorUrl, bundledFile)
    retry(RetryPolicy(attempts = 3))              // only offline, 408, 429, 5xx; with jitter
    reloadWhenOnline()
}
```

- A decoder that throws passes on to the next one that supports the format; the error lists all attempts. With platform and pure Kotlin decoders together, this makes each a safety net for the other.
- 404, 410 and undecodable data are remembered in memory for a short time, so a list does not ask again on every bind.

*Risks.* Retries increase the load on a server that is already down: use jitter and a limit per host. A remembered 404 hides an image that has just been uploaded: keep the time short and let a manual refresh ignore it. Trying a second decoder on hostile data doubles the work, so count attempts.

## 7.8 A scheduler

```kotlin
enum class Priority { PRELOAD, LOW, NORMAL, HIGH }
interface ImageHandle : AutoCloseable { var priority: Priority }
```

- Two gates with priority queues: network (total and per host) and decoding.
- The decode gate counts threads **and bytes**: the header gives the size, so `width * height * 4` is reserved before decoding starts. Coil allows 4 parallel decodes on Android because it "improves UI performance" (`CL:842`), and sets no limit elsewhere. For CPU-bound Kotlin decoders the I/O pool of 64 threads is the wrong place; about the number of cores is right.
- A waiting job can change its priority: a row that scrolls in raises it, a row that scrolls out lowers it.

*Risks.* Low priorities can starve: raise them with waiting time. One image larger than the whole byte budget must be let through alone, or it waits for ever.

## 7.9 Interceptors at three places

```kotlin
fun interface RequestTransformer { fun transform(request: ImageRequest, size: Size): ImageRequest }   // before the lookup
fun interface FetchInterceptor { suspend fun intercept(chain: FetchChain): FetchResult }               // around the bytes
interface ImageInterceptor {                                                                           // before the store
    val cacheKey: String
    suspend fun intercept(chain: DecodeChain): DecodedImage
}
```

`DecodedImage` carries typed metadata that is stored with the image. Palette colours are then computed once, and a memory hit has them at once. Decryption is a `FetchInterceptor` of ten lines instead of a wrapped fetcher.

*Price.* Three concepts instead of one. *Risk.* Fetch and image interceptors run inside a shared job, so they must not depend on one request's target or listener; do not pass the request to them, only the plan.

## 7.10 View layer

- Dispose of the old request **before** the new one starts. I replayed this order and the target keeps its lifecycle events **[ran]** (5.1.4, last row).
- On attach, do nothing if the view still shows the result of the finished request; run again only if it was cancelled, failed or was cleared.
- With an exact size from the layout params, use `peek` in `load()` even while the view is detached. That saves the thrown exception and the second pass for each bound row. *Risk:* only an attached view knows whether its window is drawn in software (`A/request/RequestService.android.kt:230-234`), so check a hardware bitmap again on attach.
- A lifecycle that is already DESTROYED ends the request at once, with the final callback.
- Prefer the view tree's lifecycle owner over the activity's. *Risk:* it is only available after the view is attached, and fragment views end earlier than the activity, so more requests will be cancelled than with Coil.
- Allow several slots per view: `view.imageSlot("badge").load(url)`.

## 7.11 Size that may grow

Let a size source report changes. If the target grows beyond the loaded pixels and the image was reduced, load again with the current image as placeholder.

*Risks.* Dragging a window edge or animating a size produces a new value for each frame: wait until it is stable (about 150 ms) and react only to a real loss of quality, for example 1.3 times. Never react to shrinking.

## 7.12 Results that explain themselves

`SuccessResult` should carry: original size, format, byte count, durations (waiting, fetch, decode, transform), and the cache status with a reason: `NotFound`, `TooSmall(cached, wanted)`, `Disabled`, `Incompatible(option)`. Coil computes these reasons already, but only as log text (`C/memory/MemoryCacheService.kt:92-197`). Do not keep the platform context in the result (4.12).

## 7.13 Platform signals

```kotlin
interface PlatformSignals { val memoryPressure: Flow<Pressure>; val visibility: Flow<Visibility>; val online: Flow<Boolean> }
```

Android: component callbacks and process lifecycle, as Coil does. iOS: memory warning and background notifications. Web: page visibility. JVM: nothing, or a check of the free heap. Register late, off main, with a weak reference (part 6, row 17). *Risk:* low; keep it replaceable for tests.

## 7.14 Smaller points

- **Registry**: entries have ids; offer `replace`, `remove`, `insertBefore`; adding on `newBuilder()` appends instead of replacing.
- **Mapping** repeats until no mapper applies, with a limit of about ten steps. The error names the mappers that form a loop.
- **Paths**: a string without a scheme is a literal path, never decoded and never cut at `#` or `?`. With a scheme, decode as UTF-8 when a component is read, and keep the original string. A builder encodes what it is given and has `addQueryParameter`, so that nobody replaces a signed query by accident. Data URIs with and without base64; parse only their header, and use a hash plus the length as key.
- **Names**: do not call a builder function `error`; Coil needs a lint rule because it collides with `kotlin.error` (1.17).

## 7.15 Not worth changing

- **The speed of a hit.** 1.7 KB and a few microseconds. What users see is whether the image is there in the first frame.
- **Starting the download before the size is known.** It wins about one frame and prevents URLs that contain the size.
- **Suspending interceptors before the memory lookup, off main.** Coil tried it and went back.
- **Pooling of finished bitmaps.** Coil removed it because it made it unsafe to hand images out (`CL:835`). Reusing buffers inside a decoder is a different matter.
- **Main thread for targets and listeners.** Keep it.

## 7.16 Tests to write before the engine

1. A hit is delivered inside `load()`; the target sees no placeholder; no job exists.
2. All orders of the same builder calls give equal keys (property test). This finds 5.1.2.
3. The merge table of 3.6 is identical on every platform. This finds 5.1.3 and 5.2.1.
4. Throw an ordinary exception, an `Error` and a foreign `CancellationException` from every hook. Exactly one final callback each time. This finds 5.1.1, 5.1.5, 5.1.6.
5. Random joins, cancellations and failures on shared jobs: no hang, no lost result, no work left at the end.
6. The five lifecycle cases of 5.1.4, detach and attach after success, and a DESTROYED lifecycle.
7. Request twice with every combination of precision, scale, cap and result size: the second one is always a hit. This finds 5.1.7.
8. File names with spaces, `%`, `#`, `?`, emoji and Windows drives, as string, path and URI.

---

# 8. What I could not establish

- **No Android code ran.** Statements about views, lifecycles, drawables and hardware bitmaps come from reading. Exceptions: the observer order in 5.1.4 and the DESTROYED case in 5.2.3 were replayed on the real `LifecycleRegistry` in a JVM program that copies Coil's statement order.
- **Only the JVM variant of the non-Android code ran.** Apple, Linux, JS and Wasm share the loader and engine code, but not the decoders and file systems.
- **The cost of a hit on a phone.** Bytes should be close, plus the Android extras listed in 2.5. Times will differ.
- **Whether 5.1.4 is visible** with Coil's own animated drawables.
- **The nested `load()` case** in 5.3.
- **Why the crossfade visibility check disappeared** (5.2.11). It may have been intended.
- **`enqueue` on Linux native** without a Main dispatcher; I expect the same exception as on the JVM.

