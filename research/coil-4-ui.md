# Coil 3 study, slice 4: everything that puts an image on the screen

Subject: `coil-kt/coil`, commit a03f872 (3.8.0-SNAPSHOT, a few commits after 3.7.0). Slice: the Compose integration, the Android View integration, transitions, previews, testing.

**Contents.** 1 Parity checklist · 2 The exact life of an image · 3 State and equality rules · 4 Crossfade and other transitions · 5 Views, and other toolkits · 6 Testing · 7 Limits of the design · 8 Bugs, jank and wasted work · 9 What Coil gets right · 10 What a better design would do · Not established

## How to read the evidence

**Nothing was executed.** The rules forbade Gradle and heavy CPU use, so every statement about behaviour comes from reading source. Three labels are used:

- **Code** (or no label): follows directly from the cited lines.
- **Derived**: follows from the cited Coil lines plus the Compose 1.13.0 sources, combined by me. Counts of measures and draws are of this kind.
- **Suspected**: plausible, but a step is missing. It always says which step.

**Paths.** Files are cited by name without `.kt`, then `:line`.

| Files | Folder |
|---|---|
| `AsyncImage`, `AsyncImagePainter`, `SubcomposeAsyncImage`, `CrossfadePainter`, `ImagePainter`, `ConstraintsSizeResolver`, `DrawScopeSizeResolver`, `LocalAsyncImageModelEqualityDelegate`, `LocalAsyncImagePreviewHandler`, `compose/imageRequests` | `coil-compose-core/src/commonMain/kotlin/coil3/compose/` |
| `ContentPainterModifier`, `compose/utils`, `DeferredDispatch`, `ForwardingCoroutineContext` | the `internal/` folder below it |
| `AsyncImagePainter.android`, `ImagePainter.android` and the `.nonAndroid` pair | `coil-compose-core/src/androidMain` and `src/nonAndroidMain`, same package |
| `RealImageLoader`, `EngineInterceptor`, `ImageRequest`, `ImageLoader`, `Extras`, `MemoryCacheService`, `core/imageRequests` (`request/imageRequests.kt`) | `coil-core/src/commonMain/kotlin/coil3/` and its sub-packages |
| `RequestDelegate.android`, `ViewTargetRequestManager`, `RequestService.android`, `RealImageLoader.android`, `GenericViewTarget`, `ImageViewTarget`, `CrossfadeTransition`, `CrossfadeDrawable`, `ScaleDrawable`, `ViewSizeResolver`, `Image.android`, `core/imageRequests.android` | `coil-core/src/androidMain/kotlin/coil3/` and its sub-packages |
| `RequestService.nonAndroid`, `Image.nonAndroid`, `core/utils.nonAndroid`, `SkiaImageDecoder` | `coil-core/src/nonAndroidMain/kotlin/coil3/` and its sub-packages |
| `SkiaImageDecoder.jsCommon`, `WebWorker` | `coil-core/src/jsCommonMain/kotlin/coil3/decode/` |
| `SvgDecoder` | `coil-svg/src/commonMain/kotlin/coil3/svg/` |
| `AnimatedImageDecoder`, `MovieDrawable` | `coil-gif/src/main/java/coil3/gif/` |
| `FakeImageLoaderEngine` | `coil-test/src/commonMain/kotlin/coil3/test/` |
| `README` | `coil-compose/README.md` (the site's compose.md) |
| `CL:n` | `CHANGELOG.md`, line n |
| `AsyncImageTest`, `AsyncImagePainterTest` | `coil-compose-core/src/androidDeviceTest/kotlin/coil3/compose/` |
| `CrossfadePainterTest` | `coil-compose-core/src/androidHostTest/kotlin/coil3/compose/` |
| `ConstraintsSizeResolverTest`, `DeferredDispatchTest` | `coil-compose-core/src/commonTest/kotlin/coil3/compose/` |
| `DisposableTest`, `RealImageLoaderAndroidTest` | `coil-core/src/androidDeviceTest/kotlin/coil3/` |
| `ViewSizeResolverTest`, `CrossfadeTransitionTest`, `CrossfadeDrawableTest`, `LifecyclesTest`, `RequestServiceTest`, `ImageRequestTest` | `coil-core/src/androidHostTest/kotlin/coil3/` |

Compose's own files are cited as `ui/NodeChain:168` and so on. They are the published 1.13.0 source jars, by module (`ui`, `foundation`, `foundation-layout`, `runtime`, `animation`, `jb-ui-skiko`, `drawablepainter`). `dl-ui-ios`, `dl-ui-macos` and `dl-ui-web` are the source jars of the iOS, macOS and web parts. `#n` is an issue or pull request of coil-kt/coil; I had titles and bodies, but not the comments.

**Finding numbers.** `B1`… are bugs (section 8), `L1`… are design limits (section 7), `K1`… are things to keep (section 9), `D1`… are design proposals (section 10). They are used as cross-references throughout.

## Main results

1. **The size of a request is fixed once**, at the first non-zero constraints, and never improved (L1). A smaller cached copy counts as nothing (L2). Growing thumbnails, zoom, window resize, list-to-detail and parents that ask for intrinsic sizes all end in a blurry or blank picture. → D2, D3
2. **A new request that Coil considers "equal" is thrown away**, with its new headers, listener and cache policies; placeholder and error painters are frozen into the state (B2, B3). → D6
3. **Crossfade is where most display bugs sit**: a size or zoom that stays wrong, an image that never appears, lost alignment, a dip in opacity, wall-clock timing (section 4, B4 to B8). → D5, D7
4. **An image in a lazy list can stay blank for good** after scrolling away and back, under conditions that are easy to meet (B1). No report explains it; one open issue shows the same symptom. → D9
5. **The best thing in this slice must be kept**: a memory-cached image is drawn in the very first frame, without recomposition or subcomposition (section 2, K1). Its price today is that user code runs on the main thread inside the measure pass (L11). → D8
6. **The state is too poor.** No progress, no retry on `AsyncImage`, no composable slots without the slow variant (L4 to L6), and passing a placeholder or a callback defeats skipping (L20). → D1, D10
7. **Layout knows nothing until the pixels arrive**: 0 px high, then a jump (L7). → D4
8. **Off Android** nothing animates (L12). Desktop, iOS and macOS shrink images with nearest-neighbour sampling (B9; the web does not). SVGs and transformed images are copied each time their layer is redrawn (B10). Compose's lazy lists do not prefetch on desktop and macOS, so images start late there (2.5). → D11, D12, D15
9. **On the web Coil is ahead of a decoder in Kotlin**: decoding in a worker, high-quality resize, bulk pixel copy (K17). → D15
10. There is nothing for UIKit, SwiftUI, AppKit, Swing or the DOM, and no reaction to reduced motion anywhere (L13, L19). → D16, D7

## 1. Parity checklist

### 1.1 Modules, targets, distribution

| Item | Fact | Source |
|---|---|---|
| `coil-compose-core` | Composables that take an explicit `ImageLoader`, painters, size resolvers, preview and equality locals | `docs/getting_started.md:112` |
| `coil-compose` | The same composables without the `imageLoader` parameter, using the singleton; plus `setSingletonImageLoaderFactory` | `docs/getting_started.md:111` |
| `coil-core` | View targets, transitions, drawables, `ViewSizeResolver`, `CoilUtils` (Android part) | |
| `coil` | Singleton loader and the `ImageView` extensions | `docs/getting_started.md:109` |
| `coil-test` | `FakeImageLoaderEngine` | |
| Compose targets | android, jvm, js, wasmJs, iosArm64, iosSimulatorArm64, macosArm64 | `buildSrc/src/main/kotlin/coil3/multiplatform.kt:16-105` and the klib API dump |
| Extra targets of `coil`, `coil-core`, `coil-test` | linuxX64, linuxArm64, tvosArm64, tvosSimulatorArm64 | same |
| Not supported | iosX64, macosX64 (removed in 3.5.0), watchOS, mingw, androidNative | same |
| Baseline profiles | 225 rules in `coil-compose-core`, 845 in `coil-core`, shipped inside the artifacts | `src/androidMain/generated/baselineProfiles/baseline-prof.txt` in each; CL:469-471 |
| Shrinker rules | shipped with `coil-core` (Android and JVM) | `coil-core/shrinker-rules.pro`, `coil-core/src/jvmMain/resources/META-INF/proguard/` |
| Lint | `coil-lint` is bundled with the Android `coil-core`; one check: Kotlin's `error()` called inside a request builder by a missing import | CL:113; `coil-lint/src/main/kotlin/coil3/lint/ErrorFunctionDetector.kt:116-123` |
| Stability configuration | Coil compiles its own modules with a list of 12 stable types (`ImageLoader`, `ImageRequest`, `Size`, `Transformation`…). Users do not get it | `coil-core/compose_compiler_config.conf`, wired at `build.gradle.kts:149-153` |

### 1.2 `AsyncImage`

Two public overloads in `coil-compose-core`, and the same two without `imageLoader` in `coil-compose`. All are `@Composable @NonRestartableComposable` and return nothing.

| Parameter | Type and default | Overload with painters (`AsyncImage:54-85`) | Overload with a transform (`AsyncImage:111-138`) |
|---|---|---|---|
| `model` | `Any?` | yes | yes |
| `contentDescription` | `String?`, no default | yes | yes |
| `imageLoader` | `ImageLoader` (core module only) | yes | yes |
| `modifier` | `Modifier` | yes | yes |
| `placeholder` | `Painter? = null` | yes | no |
| `error` | `Painter? = null` | yes | no |
| `fallback` | `Painter? = error` | yes | no |
| `onLoading` | `((State.Loading) -> Unit)? = null` | yes | no |
| `onSuccess` | `((State.Success) -> Unit)? = null` | yes | no |
| `onError` | `((State.Error) -> Unit)? = null` | yes | no |
| `transform` | `(State) -> State = DefaultTransform` | no | yes |
| `onState` | `((State) -> Unit)? = null` | no | yes |
| `alignment` | `Alignment.Center` | yes | yes |
| `contentScale` | `ContentScale.Fit` | yes | yes |
| `alpha` | `DefaultAlpha` (1f) | yes | yes |
| `colorFilter` | `ColorFilter? = null` | yes | yes |
| `filterQuality` | `DrawScope.DefaultFilterQuality` (Low) | yes | yes |
| `clipToBounds` | `true` | yes | yes |

### 1.3 `rememberAsyncImagePainter` and `AsyncImagePainter`

| Item | Fact | Source |
|---|---|---|
| Overload 1 | `model, imageLoader, placeholder, error, fallback = error, onLoading, onSuccess, onError, contentScale = Fit, filterQuality` | `AsyncImagePainter:72-91` |
| Overload 2 | `model, imageLoader, transform, onState, contentScale = Fit, filterQuality` | `AsyncImagePainter:110-125` |
| Singleton forms | the same two without `imageLoader` | `coil-compose`, `SingletonAsyncImagePainter` |
| `AsyncImagePainter` | `@Stable` `Painter` and `RememberObserver`; constructor is internal | `AsyncImagePainter:153-156` |
| `input: StateFlow<Input>` | `Input(imageLoader, request, modelEqualityDelegate)`, public constructor | `:195-196`, `:353-374` |
| `state: StateFlow<State>` | starts as `State.Empty` | `:198-199` |
| `restart()` | launches the current input again | `:258-264`, CL:316 |
| `State` | sealed: `Empty`, `Loading(painter?)`, `Success(painter, SuccessResult)`, `Error(painter?, ErrorResult)` | `:379-405` |
| `DefaultTransform` | identity function on the companion | `:407-412` |
| `intrinsicSize` | the child painter's size, or `Unspecified` | `:201-202` |

### 1.4 `SubcomposeAsyncImage`

| Item | Fact | Source |
|---|---|---|
| Overload with slots | `loading`, `success`, `error`: composable slots with receiver `SubcomposeAsyncImageScope` and the state as argument, all default null; plus `transform`, the three callbacks and the drawing parameters. No `placeholder`, no `fallback` | `SubcomposeAsyncImage:62-95` |
| Overload with content | `content: @Composable SubcomposeAsyncImageScope.() -> Unit` (required), `transform`, `onState`, drawing parameters | `:125-154` |
| `SubcomposeAsyncImageScope : BoxScope` | `painter, contentDescription, alignment, contentScale, alpha, colorFilter, clipToBounds` | `:234-258` |
| `SubcomposeAsyncImageContent` | draws the current state; every property of the scope can be overridden, including `painter` | `:266-289` |

### 1.5 Size resolvers

| Item | Fact | Source |
|---|---|---|
| `ConstraintsSizeResolver` | `SizeResolver` and `LayoutModifier`; `setConstraints(Constraints)` is public; waits while constraints are zero | `ConstraintsSizeResolver:31-75` |
| `rememberConstraintsSizeResolver()` | | `:22-25` |
| `DrawScopeSizeResolver`, `rememberDrawScopeSizeResolver()` | experimental; waits for the first draw | `DrawScopeSizeResolver:25-62` |
| `ViewSizeResolver(view, subtractPadding = true)` | Android; interface, can be implemented | `ViewSizeResolver:17-65` |
| `SizeResolver.ORIGINAL`, `SizeResolver(size)` | | `core SizeResolver.kt:24` |
| Default without a resolver | `AsyncImage`: from constraints, or original for `ContentScale.None`. Painter: original. ImageView: the view's size, or original for `CENTER` and `MATRIX` | `compose/utils:88-98`; `AsyncImagePainter:287-290`; `RequestService.android:108-121` |

### 1.6 Composition locals

| Local | Default | Notes | Source |
|---|---|---|---|
| `LocalPlatformContext` | Android: `LocalContext`. Elsewhere: `PlatformContext.INSTANCE` | | `LocalPlatformContext` |
| `LocalAsyncImageModelEqualityDelegate` | `AsyncImageModelEqualityDelegate.Default` | experimental, static local; `AllProperties` is the alternative; `equals(self, other)` and `hashCode(self)` | `LocalAsyncImageModelEqualityDelegate:10-77` |
| `LocalAsyncImagePreviewHandler` | runs the request | experimental, static local; only read when `LocalInspectionMode` is true | `LocalAsyncImagePreviewHandler:18-44`, `compose/utils:225-233` |
| `AsyncImagePreviewHandler { request -> Image }` | helper that returns `Success` | the older variant with a nullable image is deprecated with level ERROR | `:49-72` |

There is no local for the image loader itself. `LocalImageLoader` was deprecated in 2.0 (CL:684) and is not in the 3.x source; a preview or a test must pass a loader or replace the singleton.

### 1.7 Painters and transitions in Compose

| Item | Fact | Source |
|---|---|---|
| `CrossfadePainter` | public since 3.1 (CL:211). `start, end, contentScale = Fit, duration = 200.ms, timeSource = Monotonic, fadeStart = true, preferExactIntrinsicSize = false, preferEndFirstIntrinsicSize = false, maxSize = Unspecified` | `CrossfadePainter:45-56` |
| `ImagePainter(image)` | generic painter for any `Image`; NaN width or height when unknown | `ImagePainter:17-36` |
| `Image.asPainter(context, filterQuality)` | bitmap → `BitmapPainter`; Android drawable → `DrawablePainter` (mutated, `isFilterBitmap` set); anything else → `ImagePainter` | `ImagePainter.android:16-32`, `ImagePainter.nonAndroid:14-23` |
| `crossfade(Boolean)`, `crossfade(ms)` | on request and loader; `true` = 200 ms; default off | `core/imageRequests:19-31` |
| `useExistingImageAsPlaceholder(Boolean)` | experimental, Compose only, default false; on request and loader, but see B12 | `compose/imageRequests:21-39` |
| `preferEndFirstIntrinsicSize(Boolean)` | experimental, Compose only, default false; request and loader | `compose/imageRequests:47-65` |
| Custom Compose transition | not supported (README:151) | `AsyncImagePainter.android:29` |

### 1.8 Request options that decide what is shown

On `ImageRequest.Builder` unless stated; most also exist on `ImageLoader.Builder`.

| Option | Default | Notes |
|---|---|---|
| `data(Any?)` | | null shows `fallback`, then `error` (CL:1303) |
| `target(Target)`, `target(onStart, onError, onSuccess)`, `target(ImageView)` (Android) | none | forbidden in Compose (`validateRequest`, `compose/utils:241-260`) |
| `listener(Listener)`, `listener(onStart, onCancel, onError, onSuccess)` | none | |
| `size(Int)`, `size(Int, Int)`, `size(Dimension, Dimension)`, `size(Size)`, `size(SizeResolver)` | see 1.5 | |
| `scale(FIT or FILL)` | from content scale or ImageView scale type; otherwise FIT | |
| `precision(EXACT or INEXACT)` | EXACT in the engine, INEXACT in Compose and for an ImageView that sizes itself | loader default is ignored, see B13 |
| `placeholder`, `error`, `fallback` | none | common: `Image?` or a factory lambda; Android: `@DrawableRes Int` or `Drawable?` |
| `placeholderMemoryCacheKey(Key or String)` | none | beats `placeholder`; read synchronously (`RealImageLoader:122-123`) |
| `memoryCacheKey`, `memoryCacheKeyExtra(s)`, `diskCacheKey` | derived | |
| `memoryCachePolicy`, `diskCachePolicy`, `networkCachePolicy` | ENABLED | |
| `transformations(...)` | none | adds a key extra, so a change restarts the request (CL:225) |
| `transitionFactory(Transition.Factory)` (Android) | `NONE` | request and loader |
| `lifecycle(Lifecycle or LifecycleOwner)` (Android) | found from the context | request only; forbidden in Compose |
| `bitmapConfig`, `colorSpace`, `premultipliedAlpha`, `allowHardware`, `allowRgb565`, `allowPartialImage` (Android) | hardware or ARGB_8888, none, true, true, false, true | `core/imageRequests.android:142-346` |
| `maxBitmapSize(Size)` | 4096 × 4096 | loader-level value is ignored off Android, see B14 |
| `coroutineContext`, `interceptorCoroutineContext`, `fetcherCoroutineContext`, `decoderCoroutineContext` | empty, IO, IO | `ImageLoader:247-254` |
| gif options (Android): `repeatCount`, `animatedTransformation`, `onAnimationStart`, `onAnimationEnd` | encoded loop count, none | `coil-gif` |

### 1.9 Android Views

| Item | Fact | Source |
|---|---|---|
| `ImageView.load(data, imageLoader = context.imageLoader, builder = {}): Disposable` | inline, Kotlin only (`docs/java_compatibility.md:24-25`) | `coil/src/androidMain/…/singletonImageLoaders.android.kt:35-46` |
| `ImageView.dispose()`, `ImageView.result: ImageResult?` | | `:51-59` |
| `Context.imageLoader` | singleton | `:16-17` |
| `CoilUtils.dispose(view)`, `CoilUtils.result(view)` | the same for any view | `CoilUtils` |
| `Disposable` | `job: Deferred<ImageResult>`, `isDisposed`, `dispose()`; for a view the job is replaced on every restart | `ViewTargetDisposable:17-29` |
| `Target` | `onStart(placeholder)`, `onError(error)`, `onSuccess(result)`, all with empty defaults | `core target/Target` |
| `ViewTarget<T>` | adds `view`; observed for attach, detach and lifecycle | `ViewTarget:13-19` |
| `GenericViewTarget<T>` | abstract; override `drawable`; starts and stops animated drawables with the lifecycle | `GenericViewTarget:20-58` |
| `ImageViewTarget(view)` | open; value equality on the view | `ImageViewTarget:10-18` |
| `Transition`, `Transition.Factory`, `Factory.NONE`, `TransitionTarget` | custom transitions for Views | `Transition:13-32`, `TransitionTarget:10-21` |
| `CrossfadeTransition(target, result, durationMillis = 200, preferExactIntrinsicSize = false)` and its `Factory` | | `CrossfadeTransition:17-66` |
| `CrossfadeDrawable(start, end, scale = FIT, durationMillis = 200, fadeStart = true, preferExactIntrinsicSize = false)` | `Animatable2Compat` with callbacks; forwards tint, state, level, visibility | `CrossfadeDrawable:40-296` |
| `ScaleDrawable(child, scale = FIT)` | makes a drawable without scaling support fill its bounds | `ScaleDrawable:21-133` |
| `SuccessResult(image, request, dataSource, memoryCacheKey, diskCacheKey, isSampled, isPlaceholderCached)`, `ErrorResult(image, request, throwable)` | | `core request/ImageResult` |

### 1.10 Images

| Item | Fact |
|---|---|
| `Image` | `size` in bytes, `width`, `height`, `shareable`, `draw(Canvas)`. `Canvas` is `android.graphics.Canvas` or Skia's |
| `BitmapImage`, `Bitmap.asImage(shareable = true)`, `Image.toBitmap(width, height[, config])` | all platforms |
| `ColorImage(color = 0xFF000000, width = -1, height = -1, size = 0, shareable = true)` | all platforms; made for tests and previews (CL:201-202) |
| `DrawableImage` (with `SizeProvider`), `Drawable.asImage()`, `Image.asDrawable(resources)`, `ImageDrawable` | Android |

### 1.11 Testing

`FakeImageLoaderEngine` (an `Interceptor`): `interceptors`, `defaultInterceptor`, `requestTransformer`, `requests: Flow<RequestValue(request, size)>`, `results: Flow<ResultValue(request, result)>`, `newBuilder()`. Its builder: `intercept(data, image)`, `intercept(predicate, image)`, `intercept(predicate, interceptor)`, `addInterceptor`, `removeInterceptor`, `clearInterceptors`, `default(image)`, `default(interceptor)`, `requestTransformer(...)`, `build()`. Shortcut `FakeImageLoaderEngine(image)`. On Android the same with `Drawable`. `FakeImage` is deprecated in favour of `ColorImage`. (`FakeImageLoaderEngine:16-232`.) `ImageLoader.Builder.mainCoroutineContext { }` replaces the main dispatcher in tests (experimental, `ImageLoader:235-245`, CL:139).

### 1.12 Accepted and rejected models in Compose

`model` may be an `ImageRequest` or any data that a mapper or fetcher accepts. Four wrong types throw at composition with a helpful sentence: `ImageRequest.Builder` ("Did you forget to call build()?"), `ImageBitmap`, `ImageVector`, `Painter` (`compose/utils:241-257`). A request with a `target`, or on Android a `lifecycle`, also throws. Compose resources are loaded with `Res.getUri("drawable/x.jpg")`; `Res.drawable.x` is not supported (README:192-204, #2812, 55 reactions).

### 1.13 Documented recipes a replacement should cover

Palette from an image, a cached smaller image as placeholder, `AnimatedContent`, shared elements for Views, `RemoteViews` target, transforming a placeholder painter (through a gist to copy), adding the size to the URL (`docs/recipes.md:7-226`), preloading into memory or disk (`docs/faq.md:9-33`), preview handler (README:171-190), Paparazzi set-up (`coil-test/README.md:24-77`).

## 2. The exact life of an image

### 2.1 `AsyncImage`, first composition to first pixel

| # | Phase | What happens | Source |
|---|---|---|---|
| 1 | composition | `AsyncImageState` wraps model, loader and equality delegate so that the private worker can be skipped. The request is built and remembered; if it has no size, a `ConstraintsSizeResolver` is remembered and put in (or `ORIGINAL` for `ContentScale.None`) | `AsyncImage:74-85`, `:154-157`; `compose/utils:58-98`, `:153-175` |
| 2 | composition | A single `Layout` with `modifier.then(ContentPainterElement(...))` and a policy that takes the minimum constraints. No child, no state read | `AsyncImage:160-179`; `compose/utils:235-237` |
| 3 | apply | The element creates the `AsyncImagePainter` and its node | `ContentPainterModifier:69-92` |
| 4 | apply | `onAttach` launches the job **undispatched**: it runs at once on the main thread. `State.Loading` is set and `onLoading` fires here. `placeholderMemoryCacheKey` has already been looked up. The coroutine then suspends, waiting for a size | `ContentPainterModifier:169-172`; `AsyncImagePainter:225-241`; `RealImageLoader:121-130` |
| 5 | measure | `setConstraints` resumes the coroutine **inside the measure pass**. On the main thread, before `measure` returns: all custom interceptors, data mapping, the cache key, the memory cache lookup, `EventListener` calls | `ContentPainterModifier:283-293`; `ConstraintsSizeResolver:64-74`; `RealImageLoader:134-144`; `EngineInterceptor:51-72` |
| 6a | measure, memory hit | The result becomes `State.Success`, `onSuccess` fires, and only then is the layout size computed, so the first layout already has the right size | `AsyncImagePainter:237-239`; `ContentPainterModifier:289` |
| 7a | draw | The image is drawn in the first frame | |
| 6b | measure, miss | The engine switches to `fetcherCoroutineContext` (`Dispatchers.IO`), then `decoderCoroutineContext` (IO). The measure pass goes on with no image | `EngineInterceptor:75`, `:129` |
| 7b | main thread, later | The result comes back through the node's scope, that is the composition's dispatcher (on Android the one that runs on the next handler message or frame). It writes one snapshot state, the child painter | `AsyncImagePainter:157`, `:311`; `DeferredDispatch:28-32` |
| 8b | next frame | Draw is invalidated. If the constraints were not both fixed, measure is invalidated too | `ContentPainterModifier:385-392` |

The requested size is `Constraints.maxWidth × maxHeight`; an unbounded side becomes `Undefined`; minimum constraints are ignored (`compose/utils:184-186`).

### 2.2 Cost of one load

Derived from the sources, not measured. "Fixed" means both sides have exact constraints.

| Case | Frames without the image | Compositions | Measures | Draws |
|---|---|---|---|---|
| Memory hit, fixed | 0 | 1 | 1 | 1 |
| Memory hit, not fixed | 0 | 1 | 1, plus one needless measure in the next frame (the painter state is written and read in the same pass) | 1 |
| Disk or network, fixed | time to load, rounded up to a frame, plus up to one frame for the dispatch | 1 | 1 | 2 |
| Disk or network, not fixed | same | 1 | 2, plus a relayout of the parent | 2 |
| Crossfade | same | 1 | same | one more per frame for 200 ms (12 at 60 Hz, 24 at 120 Hz) |

- "No recomposition" is asserted by `AsyncImageTest:561` (`doesNotRecompose`) and `:731` (at most once with unstable parameters).
- Each invalidation redraws everything in the nearest graphics layer, not only the image. Lazy items have a layer of their own, so the damage stays inside the item (`foundation/LazyListMeasuredItem:284-292`).
- At least three `ImageRequest` objects are built per load: one in composition (`compose/utils:79-84`), one in `updateRequest` (`AsyncImagePainter:276-304`), one in the engine (`RequestService.android:72-91`).

### 2.3 What `DeferredDispatch` and `ForwardingCoroutineContext` are for

The aim is to run on the caller's thread for as long as nothing asks for another one, and to come back to the main thread afterwards.

- `Dispatchers.Main.immediate` would do that, but it needs a platform main dispatcher and is not synchronous in Paparazzi or Roborazzi. `Dispatchers.Unconfined` is synchronous, but after IO the rest would run on the IO thread.
- So Coil starts with a dispatcher that behaves like `Unconfined` and changes for good into the real dispatcher when the coroutine's dispatcher changes (`DeferredDispatch:62-91`). Coroutines give no callback for that, so the coroutine context itself is wrapped: `withContext(IO)` must call `plus` on it, and the wrapper sees the new dispatcher there and flips the switch (`ForwardingCoroutineContext:17-25`, `DeferredDispatch:44-55`).
- This removed the main-dispatcher dependency and made screenshot tests synchronous (CL:203-204; fallback for scopes without a dispatcher CL:230).

**Its hole.** The switch only reacts to a change of dispatcher. If a custom interceptor suspends in any other way (`delay`, a `Mutex`, waiting for a token), everything after it runs on whichever thread resumed it: the memory lookup, and on a hit or a short-circuited result also `updateState` and the user's `onSuccess`. Coil's own test records this (`DeferredDispatchTest:37-50`, "after `delay` no dispatch").

### 2.4 What happens when something changes

| Change | Effect | Source |
|---|---|---|
| Model that is different for the equality delegate | New job at once, in the apply phase. State goes to `Loading`; the old picture disappears immediately unless `useExistingImageAsPlaceholder` is set. The size is already known, so a cached image appears in the same frame | `AsyncImagePainter:184-193`, `:278-284` |
| Model that is "equal" but has other headers, listener, policies, extras | Nothing, and the new request is lost (B2) | `:186` |
| Constraints | Nothing. The bitmap is scaled when drawn (L1) | `ConstraintsSizeResolver:36-49` returns once |
| `contentScale` Fit ↔ Crop | Draws with the new scale; does not reload, so a bitmap decoded for Fit is too small for Crop and looks soft (L1); does not remeasure when only the scale changed (same as Compose's own `Image`) | `ContentPainterModifier:101`, `:120-126` |
| `contentScale` None ↔ other | New size resolver, so a new request | `compose/utils:88-98`, CL:214 |
| `placeholder`, `error`, `fallback`, `transform` | Nothing until the next state change (B3) | `AsyncImagePainter:307-311` |
| `filterQuality` | Only the next load | `:323-332` |
| `alignment`, `alpha`, `colorFilter`, `clipToBounds` | Redraw | `ContentPainterModifier:108-129` |
| `imageLoader` or the delegate | New request | `AsyncImagePainter:360-366` |

### 2.5 In a lazy list

- **Before the item is visible.** Compose composes and measures upcoming items in idle time, so their requests start before they are on screen, with their real size (`foundation/LazyLayoutPrefetchState:142-163`). `LazyLayoutCacheWindow(ahead, behind)` widens that window. **Desktop and macOS do not do this in 1.13:** their scheduler ignores every request (`PlatformContext.skiko.kt`, lines 232 and 356 to 360; no desktop or macOS source replaces it). iOS has its own (`IosPrefetchScheduler.ios.kt`), and the web has one if the browser offers `requestIdleCallback` (`ComposeWindowInternal.web.kt`, lines 337 and 338). On desktop and macOS, then, an image starts to load only when its row appears. Coil does not mention any of this.
- **Scrolled out.** Up to seven items per content type stay in a pool (`foundation/LazyLayout:145-173`). `onReset` sets the input to null, which cancels the job; then the node is detached (`ContentPainterModifier:174-183`). The painter keeps a strong reference to its bitmap while it is in the pool.
- **Scrolled in.** Compose first looks for a pooled node of the same item, then for any compatible one (`ui/SubcomposeLayout:885-910`). `onAttach` runs first and does nothing, because the input is null. Then `update` sets the new input, the state becomes `Loading(null)`, the new resolver asks for a measure, and a cached image is found in the same frame. If `update` is not called, nothing loads: that is B1.
- **Zero height.** With an unknown height and no placeholder an image is 0 px high until it is loaded. A lazy column composes items until the viewport is full, so a list of such images composes all of them and starts all requests (`foundation/LazyListMeasure:226-246`).

### 2.6 `rememberAsyncImagePainter`

- The painter is remembered, and scope, transform, callbacks and the input are written to it **during composition** (`AsyncImagePainter:139-146`). A changed model therefore launches the new job in composition, before it is known that the composition will be applied.
- The first job starts in `onRemembered`, in the apply phase, before any layout. Without a resolver the size is `ORIGINAL` (`:287-290`), limited by `maxBitmapSize` to 4096 × 4096, that is up to 64 MiB for one picture.
- `state` is always `Empty` in the first composition, even for a cached image, although the image is drawn in the first frame (README:73).
- With `rememberConstraintsSizeResolver()` and `Modifier.then(sizeResolver)` it behaves like `AsyncImage`. The user must wire the same object in two places.

### 2.7 `SubcomposeAsyncImage`

- It uses `rememberAsyncImagePainter` and, unless the request has a size, wraps everything in `BoxWithConstraints` and calls `setConstraints` before composing the content. That is the only way Coil has to let a composable slot see `Success` in the first frame (`SubcomposeAsyncImage:204-227`).
- Cost per image: a second composition that runs during measure, a `collectAsState` coroutine (`:300`), content composed once on a hit and twice on a miss (asserted by `AsyncImageTest:434-493`). The docs call it slow (README:105-106).
- It throws inside a parent that uses `IntrinsicSize`, because subcomposition cannot answer intrinsic queries (`ui/SubcomposeLayout:937`).
- With an explicit size or `ContentScale.None` it does not subcompose, but then the first composition sees `Empty`, so the `loading` slot arrives one composition late (`:185-203`). The docs do not say this.

## 3. State and equality rules

### 3.1 Stability and skipping

- The public composables are not restartable. The private worker is, and it is skippable because `Any?` and `ImageLoader` are packed into a `@Stable` class whose `equals` uses the delegate (`compose/utils:153-175`). So an inline `ImageRequest.Builder(...).build()` in a parent that recomposes does not recompose the worker.
- This breaks as soon as one of `placeholder`, `error`, `fallback`, `onLoading`, `onSuccess`, `onError` is passed: `transformOf` and `onStateOf` return a **new lambda each time** (`compose/utils:100-143`). The worker then runs on every recomposition of the parent, the element is not equal, `update` runs and always ends in `invalidateDraw()` (`ContentPainterModifier:128-129`). In a real app that is most images.
- Open PR #3722 (16 December 2026) remembers these lambdas and avoids needless redraws. Its author measured on Compose Desktop 13.3% less frame time and 11.7% fewer allocations when scrolling a `LazyColumn` with row recomposition, and 34% fewer allocated bytes for an animated grid. I did not reproduce these numbers.

### 3.2 What counts as "the same model"

| Compared by the default delegate | Not compared |
|---|---|
| `context`, `data`, `memoryCacheKey`, `memoryCacheKeyExtras` (this includes transformations), `diskCacheKey`, `sizeResolver`, `scale`, `precision` | HTTP headers and all other extras, `listener`, cache policies, fetcher and decoder factories, `placeholderMemoryCacheKey`, crossfade, coroutine contexts, `defaults` |

Source: `LocalAsyncImageModelEqualityDelegate:32-63`. For a model that is not an `ImageRequest`, plain `equals` is used (CL:249). `Transformation` is equal when its `cacheKey` is equal (`core transform/Transformation:39-46`). The reason for the short list is that requests are usually rebuilt on each recomposition with fresh lambdas (CL:385-390).

### 3.3 What the painter exposes

- `state` and `input` are `StateFlow`, not snapshot state. Every reader needs `collectAsState`, so a coroutine and one more recomposition (CL:340-341; the stated reason is performance).
- `State` holds the painter **after** `transform`. The untransformed state is not kept, which is the root of B3.
- `State.Loading` has only a painter: no progress, no size, no source.
- `Success.result` gives `dataSource`, both cache keys, `isSampled`, `isPlaceholderCached`; not the source image's dimensions.
- `AsyncImage` does not expose its painter, so `restart()` cannot be called on it.

### 3.4 Size before and after loading

- `intrinsicSize` is the child painter's size: the size of the **decoded bitmap** in pixels, not of the source image (`AsyncImagePainter:201-202`). A small cached placeholder and the full image therefore lay out differently whenever the size is not fixed.
- No child painter: the image takes the minimum constraints, so 0 × 0 when nothing is fixed (`ContentPainterModifier:396-399`; `AsyncImageTest:1035`). Compose's `Image` with a painter of unknown size fills the maximum instead.
- Child painter without a size (a `ColorPainter`): fills the maximum if both sides are bounded, else takes the minimum (`:393-406`). So a grey placeholder in a vertical list with only `fillMaxWidth()` is 0 px high.
- Known size: if one side is fixed and the other bounded, the destination box is the **maximum** constraints; otherwise it is the intrinsic size forced into the constraints. The scaled result becomes the minimum constraint (`:408-434`). The first rule differs from Compose's `Image` (B11).

### 3.5 Drawing, clipping, filter, accessibility

- `draw` computes the scaled size, aligns it with the layout direction (so `TopStart` is right in RTL), clips if `clipToBounds`, and draws (`ContentPainterModifier:436-457`).
- `filterQuality` is baked into the `BitmapPainter` when the result arrives; for Android drawables it only switches `isFilterBitmap` on or off (`ImagePainter.android:20-29`; CL:47).
- Semantics: `contentDescription` and `Role.Image` if the description is not null, otherwise nothing (`ContentPainterModifier:459-465`). Loading, failure and progress are never exposed. No `stateDescription`, no live region, no way to mark an image as decorative.

### 3.6 Previews

- When `LocalInspectionMode` is true, the painter calls the preview handler instead of the loader, with an empty coroutine context so that everything is synchronous (`AsyncImagePainter:229-233`, `:299-302`).
- The default handler runs the real request. Drawables, files and vector drawables work (CL:222); network images always fail, so the preview shows the `error` painter or nothing (README:173).
- A handler gets the loader and the request only. It cannot see the `placeholder` painter, so "show the placeholder in previews" needs a hand-made painter (#3189).

## 4. Crossfade and other transitions

### 4.1 Compose: how it works

1. When a result arrives, `updateState` asks `maybeNewCrossfadePainter(previous, current, contentScale)` (`AsyncImagePainter:311`).
2. On Android this calls the request's `transitionFactory.create(...)` with a fake target, and looks only at whether the answer is a `CrossfadeTransition` (`AsyncImagePainter.android:28-29`). Elsewhere it reads `crossfadeMillis` (`AsyncImagePainter.nonAndroid:34-35`).
3. The start painter is the previous painter, but only if the previous state was `Loading` (`AsyncImagePainter.android:31`, `AsyncImagePainter.nonAndroid:37`). No placeholder means a fade from nothing.
4. `CrossfadePainter` starts its clock at its **first draw**, so an image that is not visible yet does not lose its fade (`CrossfadePainter:99-101`). Each draw computes the alpha, draws start then end, and bumps a snapshot counter to be drawn again (`:106-114`). At the end the start painter is released (`:109-110`).
5. The fade is linear; there is no easing.

### 4.2 When it is skipped

| Case | Compose, Android | Compose, elsewhere | Views |
|---|---|---|---|
| Not requested (default) | skipped | skipped | skipped |
| Memory cache hit | skipped (`CrossfadeTransition:59`) | skipped (`:29`) | skipped |
| Error | skipped (`CrossfadeTransition:54`) | skipped (`:24`) | skipped |
| Model change | fades from the placeholder of the new request, not from the old picture, unless `useExistingImageAsPlaceholder` | same | fades from the drawable set in `onStart` |
| Placeholder that came from the memory cache | fades, but the start stays opaque (`fadeStart = false`) | same | same |
| Target is not a `TransitionTarget` | – | – | skipped (`RealImageLoader.android:55-58`) |
| Lifecycle not started | runs | runs | the end is shown at once (`GenericViewTarget:54-57`, `CrossfadeDrawable:229-236`) |
| View not visible | – | – | **runs**. CL:861 says it is skipped unless `View.isShown`; that check is no longer in the code |

On Android a custom `Transition.Factory` that returns `CrossfadeTransition(target, result)` can switch the fade on for errors and memory hits, in Compose too. This works only on Android and is not documented.

### 4.3 When start and end differ in size

Both painters are scaled with the content scale into the same box and **centred** (`CrossfadePainter:153-183`). The box follows from the painter's intrinsic size, which is computed once in the constructor and kept after the fade (`:91`):

| Start size | End size | Size reported, for good | Effect when the image's size is not fixed |
|---|---|---|---|
| 100 × 100 | 300 × 200 | 300 × 200 | correct |
| 100 × 300 | 300 × 200 | 300 × 300 (the union) | the final image stays in a square box with empty bands (B5) |
| unknown (`ColorPainter`) | 300 × 200 | unknown | height 0, or the maximum (B4) |
| any | any, with `preferEndFirstIntrinsicSize` | the end's size | correct at the end, jumps at the start of the fade |

Keeping the size constant during the fade is deliberate, to avoid a jump at its end (CL:140). The cost is that the wrong size stays.

**A fixed box does not help.** The node first scales the union into the box, and the painter then scales the picture into that result (`ContentPainterModifier:359-379`, `CrossfadePainter:179-183`). If the placeholder is larger than the decoded picture in one direction and has another aspect ratio than the box, the picture keeps a wrong zoom for good. I worked it through with both formulas: a 2000 × 2000 placeholder and a 1080 × 607 picture in a 1080 × 607 box end at 1.78 times the right size with Crop, and at 0.56 times with Fit. This matches #1688 (open): with a larger placeholder the final scale is wrong with Crop and with Fit, and right without crossfade. A small icon as placeholder does no harm, because the union is then the picture's own size.

Views use the same union (`CrossfadeDrawable:278-284`). There the drawable also centres and keeps the aspect ratio, so `scaleType="fitXY"` no longer stretches once crossfade is on (#2661, closed).

### 4.4 The dip in the middle

With `fadeStart = true` the start is drawn with alpha 1−p and the end with alpha p on top of it. What covers the background is 1 − p(1−p), so at the middle a quarter of the background shines through, even when both pictures are opaque (`CrossfadePainter:102-107`, `CrossfadeDrawable:87-103`). Over a white page two dark pictures flash lighter. Coil avoids this only when the placeholder is a cached copy of the image, by not fading the start.

### 4.5 Clock

Compose uses `TimeSource.Monotonic`, Views use `SystemClock.uptimeMillis()`. Neither reads the frame time, `MotionDurationScale`, the system's animation scale or a reduced-motion setting (no hit for any of them in the repository). In a Compose test, advancing the test clock does not advance the fade (B8).

### 4.6 What can be customised

| | Compose | Views |
|---|---|---|
| Duration | yes | yes |
| Easing | no | no |
| Final size rule | `preferEndFirstIntrinsicSize` (experimental); on Android also `preferExactIntrinsicSize` through the factory | `preferExactIntrinsicSize` |
| Another effect | not by an API. One can wrap the painter in `transform` or build a `CrossfadePainter` by hand; the lambda sees only the new state, not the old one. The docs suggest `AnimatedContent`, which costs a composition per state (`docs/recipes.md:54-95`) | yes: `Transition.Factory` gets the view, its current drawable and the result |
| Fade an error in, or a memory hit | Android only, see 4.2 | yes, with an own factory |

`transform` as a route to effects works on every platform and costs no recomposition, because the painter it returns becomes the child painter (`AsyncImagePainter:309-311`). A better library should offer this openly.

## 5. Views, and other toolkits

### 5.1 The life of a request for an `ImageView`

| Step | What happens | Source |
|---|---|---|
| `load` | Builds a request with an `ImageViewTarget` and calls `enqueue`, which starts on `Dispatchers.Main.immediate`, so synchronously on the main thread | `RealImageLoader:65-73` |
| Lifecycle | Taken from the request or found by unwrapping the **view's context** until a `LifecycleOwner` turns up; may be null. `ViewTreeLifecycleOwner` is not used | `RequestService.android:47-70` |
| View not attached | The request registers itself with the view and throws `CancellationException`; it runs again when the view is attached | `RequestDelegate.android:55-60`; `DisposableTest:187-200` |
| Attached | One request per view: the new one cancels the old one through a manager stored in a view tag | `ViewTargetRequestManager:18-34`, `:91-96` |
| Not started | Waits for `STARTED` (only for `enqueue`) | `RealImageLoader:117-119` |
| Start | The target shows the placeholder, or **null**, which clears the old picture | `GenericViewTarget:29`, `:46-51` |
| Size | see 5.4 | |
| Result | Transition, or set directly | `RealImageLoader.android:49-69` |
| Detached | The job is cancelled and the target stops listening to the lifecycle; the picture stays | `ViewTargetRequestManager:108-111` |
| Attached again | The whole request runs again, **always**, also when it had finished | `:98-106`; `RequestDelegate.android:50-53` |
| Destroyed | The request is disposed | `RequestDelegate.android:82-84` |

### 5.2 RecyclerView

- Rebinding calls `load` again; the tag manager cancels the old request. No code is needed in the adapter. This is one of Coil's nicest properties (K13).
- A view is bound before it is attached. So each bind starts a job that is thrown away at once and a second one on attach. Views that RecyclerView prefetches are bound but not attached, so **prefetching gives no head start** for images (`RequestDelegate.android:55-60`; #542 shows users noticing the cancelled jobs).
- Re-attaching runs a finished request again. For a bitmap in the memory cache this is synchronous and invisible (`RealImageLoaderAndroidTest:294`, `cachedValueIsResolvedSynchronously`). For an animated image, which is never memory-cached, the view goes back to its placeholder and decodes again. #3142 (open) asks for a way to stop this.

### 5.3 Animated drawables

- `GenericViewTarget` starts and stops them with the lifecycle (`GenericViewTarget:35-57`).
- If no lifecycle was found, `isStarted` stays false for ever: every animated image is stopped right after it is set, and every crossfade ends immediately (B23).
- Formats: GIF, animated WebP, animated HEIF from API 30, Android only (`coil-gif`, `AnimatedImageDecoder:146-165`). Options: repeat count, a transformation drawn on each frame, start and end callbacks. No pause, seek, speed or first-frame option; #2295 is a user who could not stop a GIF.
- When the box has another aspect ratio than the animation, the animation is drawn in the wrong place (B28).
- Below API 28 `MovieDrawable` invalidates itself on every draw, whatever the GIF's frame rate (`MovieDrawable:69-92`).

### 5.4 Size resolution

| Situation | Size used | Source |
|---|---|---|
| Layout parameter in pixels | that, minus padding | `ViewSizeResolver:91-95` |
| Otherwise, view already laid out | its size, minus padding | `:97-101` |
| Not laid out | waits for the next pre-draw | `:38-64` |
| `WRAP_CONTENT` | `Undefined` on that side; both sides `WRAP_CONTENT` = original size, capped at 4096 | `:86-89` |
| Scale type `CENTER` or `MATRIX` | original | `RequestService.android:110-114` |
| `maxWidth`, `maxHeight`, `adjustViewBounds` | not looked at | – |

Precision is INEXACT when the view that is measured is the view that shows the image, EXACT otherwise (`RequestService.android:133-151`).

### 5.5 RemoteViews, notifications, Glance

Nothing built in. The docs show a `Target` to copy (`docs/recipes.md:109-142`). It sets no size, so it decodes the original up to 4096 × 4096 and passes that bitmap across processes; Android limits the memory of widget bitmaps, so large pictures will probably fail there (**suspected**: the limit is platform knowledge, I did not check it). Open or closed requests: #514, #2821.

### 5.6 What a plain-Views user can and cannot do

| Can | Cannot |
|---|---|
| Load with one line, cancel, read the last result | Call `load` from Java (`docs/java_compatibility.md:24-25`) |
| Write any transition with view and drawables | Start loading before the view is attached |
| Target any view by extending `GenericViewTarget` | Keep a finished image on re-attach without running the request again |
| Use the placeholder from the memory cache | Have a smaller cached copy shown automatically |
| Rely on lifecycle and RecyclerView handling | Get a better bitmap when the view grows |
| | Retry, except by calling `load` again; see progress |
| | Tint or fade a custom `Image`: `ImageDrawable` ignores alpha and colour filter and reports no intrinsic size (`Image.android:142-160`) |

### 5.7 Other toolkits

A search for `UIImageView`, `NSImageView`, `UIViewRepresentable`, `JLabel`, `JComponent`, `HTMLImageElement`, `HTMLCanvasElement` and `SwiftUI` finds only the two Swift files of the sample app, which wrap a `ComposeUIViewController`. A UIKit, SwiftUI, AppKit, Swing or DOM user can call `imageLoader.execute` and gets a Skia `Bitmap`. Turning that into a `CGImage`, `BufferedImage` or `ImageData`, cancelling on reuse, resolving the size and animating are all left to the user.

## 6. Testing

### 6.1 What users get

| Need | What Coil offers | Judgement |
|---|---|---|
| Unit tests of UI | `FakeImageLoaderEngine`: answers by data, by predicate or by interceptor, no network, no decoder. Synchronous from the main thread (`coil-test/README.md:9`) | Good. Small, multiplatform, easy to read |
| A picture without a file | `ColorImage`, with or without a size | Very good. In `coil-core`, so usable in previews too |
| Screenshot tests | Work with Paparazzi, Roborazzi and Compose Preview Screenshot because the first frame is synchronous (CL:203-204, #1910) | The most valuable property here |
| Previews | `LocalAsyncImagePreviewHandler` | Works, but needs a wrapper per state |
| Seeing the requests | `requests` and `results` flows | Weak, see below |
| Real loads in tests | `mainCoroutineContext`, own dispatchers | Experimental |

### 6.2 What is missing or weak

1. **Crossfade is only switched off on Android.** The KDoc promises that the default transformer clears the transition (`FakeImageLoaderEngine:208-214`); the non-Android one does nothing (`FakeImageLoaderEngine.nonAndroid:5-7`). Its results have the source `MEMORY`, not `MEMORY_CACHE` (`internal/utils.kt:14`), so a loader with `crossfade(true)` fades on desktop, iOS and web, and the first frame has alpha 0: the screenshot is empty (B25).
2. **Events get lost.** Both flows are `MutableSharedFlow()` without replay (`:47-48`). A test that starts collecting after the image was composed sees nothing. And a slow collector suspends the load itself, since `emit` is called inside `intercept` (`:60`, `:71`).
3. **No states on demand.** There is no ready way to hold a request in `Loading`, to report progress, or to fail with a given error. All need a hand-written interceptor. The default for an unknown URL is an exception that becomes an `Error` state, not a failed test (`:121-126`).
4. **No idling hook.** Coil has an `ImageLoaderIdlingResource`, but only in its own test sources (`coil-compose-core/src/androidDeviceTest/…/ImageLoaderIdlingResource.kt`).
5. **No clock.** The crossfade cannot be stepped in a test, because it reads the wall clock and the time source is not configurable from a request.
6. **Preview handlers** cannot see the placeholder (3.6), and the default handler tries the network.

### 6.3 How Coil tests itself

- Compose behaviour is tested almost only on Android devices (`AsyncImageTest` with 27 tests, `AsyncImagePainterTest` with 28). In common code there are three test classes: the equality delegate, the constraints resolver and the deferred dispatcher. Off Android, what `AsyncImage` draws is checked by one Roborazzi class on desktop (`RoborazziComposeTestJvm`); iOS and web have nothing.
- Internal modules: `test-paparazzi`, `test-roborazzi` (Android Compose, Views, desktop Compose), `test-compose-screenshot`, `test-compose-ui-multiplatform`, `test-js-es-modules`, `benchmark`.
- **Not covered by any test I could find**: reuse of an item in a lazy list, movable content, crossfade together with a placeholder without a size, `useExistingImageAsPlaceholder`, a placeholder painter that changes while it is shown, alignment during a crossfade. B1, B3, B4, B6 and B20 sit exactly there.
- The benchmark covers only app start-up (`internal/benchmark/benchmark_output.md:1-41`, Pixel 3). There is a scroll benchmark (`ScrollBenchmark.kt:34-57`), but no published numbers.

## 7. Limits of the design

The four open issues with the most reactions in the whole repository are all about what reaches the screen: #37 (placeholder and error cannot be transformed like the picture, 58), #2812 (Compose resources by reference, 55), #27 (a cached picture of another URL as placeholder, 33), #2347 (animated images on iOS, 25).

### 7.1 By situation

| Situation | What happens today | Limits |
|---|---|---|
| Image feed | Works when the app knows each picture's aspect ratio. Without it every item is 0 px high until loaded, so the list composes and requests everything, and the content jumps | L7, L9, B1 |
| Chat | Works for pictures of known size. One avatar in 30 rows is up to 30 downloads on a cold start. When a sent photo changes from its local file to its uploaded URL, the picture goes blank and the row collapses | L23, L7, L6 |
| Zoom gallery | Coil alone never gets a sharper bitmap. Users add Telephoto | L1, L10 |
| Avatar with initials as fallback | A composable fallback needs `SubcomposeAsyncImage`, the slow variant, or an own painter that draws text | L6 |
| Shared element | Possible, with a cache key carried through navigation and hand-made scale animation | L15 |
| Blurred or tinted header | Tint: `colorFilter`. Blur: write a transformation; it costs a second decode | L17 |
| Progress bar | Not possible without an own network client and a side channel | L4 |
| Small picture first, then the full one | Only if the small one is already in the memory cache and its key is known. Otherwise two stacked images | L3 |
| Retry after an error | Not on `AsyncImage`; needs the painter form or `key(attempt) { … }` | L5 |
| Thumbnail that grows to full size | Stays blurry | L1, L2 |
| Animated stickers | Android only. Each copy decodes itself again, there is no pause, and nothing is cached | L12 |
| Very large images | Cut to 4096 px; no region decoding | L10 |
| Right to left | Correct in Compose, except during and after a crossfade (always centred). In Views, `CrossfadeDrawable` and `ScaleDrawable` do not pass the direction on, so a mirrored icon stays unmirrored inside them (derived) | B6 |
| Reduced motion | Ignored everywhere | L13 |
| Dark mode | Correct when Android recreates the activity. Otherwise the old picture and the old error icon stay | L14, B3 |

### 7.2 The limits, one by one

**L1. Size and scale are decided once.**
- *Cause.* The engine asks the resolver a single time (`RealImageLoader:128-131`). `ConstraintsSizeResolver:36-49` answers with the first non-zero constraints; later constraints are stored and used by nobody (`:64-74`). The scale is fixed at launch as well (`AsyncImagePainter:291-294`).
- *Where it hurts.* Any image that grows in place: `animateContentSize`, a resized desktop window, an unfolded phone, a density change (#3196, open), Fit switched to Crop, zoom. An image decoded for 128 px and shown at 1080 px stays that way. Also every parent that asks for an intrinsic size first (B21, #2984).
- *Ways out.* With the painter form one can call `restart()` after the growth, but that goes through `Loading` and blanks the picture. `AsyncImage` has no way at all.
- *How much.* High. It is visible, permanent and silent. No test covers it for `AsyncImage`; `AsyncImagePainterTest:365-404` checks growth only for a painter that had loaded the original.

**L2. A smaller cached copy counts as a miss.**
- *Cause.* `MemoryCacheService:190-199` rejects it. The caller can pass `placeholderMemoryCacheKey`, but must know the key. For transformed images the size is part of the key, so only the exact size matches (`:60-63`, `:111-124`).
- *Where it hurts.* List to detail: the picture the user has just tapped disappears and loads again. Coil's own sample carries the key through its navigation by hand (`samples/compose` `App:242-257`). Up to 0.11 this worked by itself (CL:1057).
- *How much.* High, in nearly every app with a detail screen.

**L3. One source per request.**
- *Cause.* `ImageRequest.data` is one value (`ImageRequest:40`) and a placeholder is an image, not a request.
- *Where it hurts.* The server offers a 40 px and a full version (#27, open since 2019). The user stacks two `AsyncImage`s and has to join two states and two fades.
- *How much.* Medium.

**L4. `Loading` says nothing.**
- *Cause.* `State.Loading` holds a painter only (`AsyncImagePainter:379-405`). There is no progress event in the network layer (no hit in the repository; #1232).
- *Where it hurts.* A 10 MB photo on a slow line: spinner or nothing.
- *How much.* Medium, but it is impossible, not merely awkward.

**L5. `AsyncImage` cannot be told to try again.**
- *Cause.* The painter is private to the node (`ContentPainterModifier:69-92`) and `restart()` is a method of the painter. A changed header or extra does not count as a new model (3.2), and `restart()` sends the old request (B2). Nothing reacts to regained connectivity (#132, open, 17 reactions; #884, 15).
- *Where it hurts.* "Tap to retry", expired tokens, a lift ride.
- *How much.* Medium to high.

**L6. Placeholder and error are painters.**
- *Cause.* Coil looks into the memory cache only in measure, when the size is known. Composition is over by then. So composable slots need `BoxWithConstraints` (`SubcomposeAsyncImage:205-227`), or arrive late (README:73).
- *Where it hurts.* Shimmer, initials, an error with a button, in a list. In Views, transformations do not apply to the placeholder: a round avatar has a square placeholder (#37).
- *How much.* High for design systems.

**L7. Layout knows nothing before the pixels arrive.**
- *Cause.* No picture means minimum constraints (`ContentPainterModifier:396-399`). Afterwards the size is that of the decoded bitmap (`AsyncImagePainter:201-202`), not of the source, which the result does not even report (#1213, open). No parameter takes an aspect ratio, and the header of the file is not used for layout.
- *Where it hurts.* Feeds and articles jump. A lazy list with unknown heights composes all items at once (2.5). When the model changes, the row collapses to 0 and opens again.
- *How much.* High without sizes from the server.

**L8. Crossfade is the only transition in Compose.** `AsyncImagePainter.android:29` ignores every other `Transition`; README:151 says so. By default errors, memory hits and model changes switch hard (#647 asked for a fade on memory hits). *Medium.*

**L9. Preloading is blind.**
- *Cause.* A request without a target gets the original size (`RequestService.android:117-120`), so the documented preload (`docs/faq.md:9-33`) decodes up to 4096 × 4096 into the memory cache. There is no list helper (#665) and no priority (#916).
- *Where it hurts.* Preloading the next five pages of a pager can push everything else out of the cache.
- *How much.* Medium. Compose's own prefetch hides much of it in lazy lists on Android, iOS and most browsers, but not on desktop and macOS, which have none (2.5). RecyclerView's does not help (5.2).

**L10. Very large pictures.**
- *Cause.* A cap of 4096 px per side (CL:306-307), no region decoder, and on desktop and native the image is drawn from the full-size source (`core/utils.nonAndroid:24-73`).
- *Where it hurts.* Maps, comics, panoramas, scans: unreadable when zoomed. The cap itself is right, see K12.
- *How much.* High for those apps, none for others.

**L11. User code runs inside the measure pass, on the main thread.**
- *Cause.* `ConstraintsSizeResolver:64-74` resumes the request in `measure`; interceptors, mappers, keyers and event listeners all run before `measure` returns (2.1, step 5). The file keyer even reads file metadata there when `addLastModifiedToFileCacheKey` is on (`FileUriKeyer:12-19`).
- *Where it hurts.* One interceptor that reads a preference file costs a frame for each image during a fling. Nothing warns.
- *How much.* Medium. It is the price of K1, and avoidable (D8).

**L12. Animation is Android only and has no controls.**
- *Cause.* `coil-gif` is an Android module. Elsewhere a GIF shows its first frame. The drawable is not shareable (`Image.android:77-91`), so it is never cached and is decoded again for each view and each attach. No play, pause, seek or first-frame switch (`AnimatedImageDecoder:123-144`).
- *Where it hurts.* Sticker panels, chat, iOS (#2347; the open pull request #2594 has 24 reactions of its own).
- *How much.* High for chat apps.

**L13. Motion settings are ignored.** No code reads the animator scale, `MotionDurationScale` or a reduced-motion setting, so with animations switched off in the system, fades still run and GIFs still play. *Medium: an accessibility gap.* I found no issue about it.

**L14. Light and dark.**
- *Cause.* The equality rule does not know the theme (3.2). The memory key of an Android resource does contain night mode (`AndroidResourceUriKeyer:10-16`), but nothing asks for it again when only the configuration changes. A painter changed by the theme is not applied either (B3; #3245, open).
- *Where it hurts.* Activities that handle `uiMode` themselves; desktop, iOS and web, where a theme change never restarts the app. There is no way to name a light and a dark picture.
- *How much.* Medium.

**L15. Shared elements need manual work.** Good news first: Compose measures with the target size first, so Coil requests the final size (derived, `animation/SharedContentNode:235-243`). But the bigger size is a miss (L2), so a key must be passed; content scale jumps between Crop and Fit; the docs link to an outside article (`docs/recipes.md:107`). Views need `allowHardware(false)` on both sides (`:101`). *Medium.*

**L16. Accessibility stops at a description.** Loading, failure and progress are not exposed (3.5). *Low to medium.*

**L17. Derived pictures.** Blur and greyscale were removed (CL:573). A palette needs `allowHardware(false)` and a listener (`docs/recipes.md:7-26`). Every variant of a picture is a request of its own with its own decode, cached for one exact size (L2). *Medium.*

**L18. Views.** The list is in 5.6. The two that hurt most: loading cannot start before the view is attached, and re-attaching always runs the request again. *Medium.*

**L19. No other toolkit.** See 5.7. *High for a library that wants to be multiplatform and not only Compose.*

**L20. A placeholder or a callback defeats skipping.** See 3.1. *Medium: it is the common case, and it costs work on every recomposition of the parent.*

**L21. Testing gaps.** See 6.2. *Medium.*

**L22. An image without room waits for ever and says nothing.**
- *Cause.* The resolver suspends while either maximum is 0 (`ConstraintsSizeResolver:36-47`). The state is `Loading`; there is no log line.
- *Where it hurts.* `Modifier.matchParentSize()` in a box whose size comes from the image, or a 0 dp row. #2186, #2462 and #3008 are three users who saw "only onLoading, never a result".
- *How much.* Medium: each case costs a developer hours.

**L23. Two views of one picture are two requests.**
- *Cause.* Running requests are not shared. A strategy that joins downloads exists, but the default is `UNCOORDINATED` (`NetworkFetcher:57`, `:298`); a decode is never shared.
- *Where it hurts.* Avatars in a chat, one icon in a grid (#1461).
- *How much.* Medium.

**L24. One content scale and one alignment for all three pictures.** The 24 dp error icon is cropped and blown up like the photo (#2715). Switching `contentScale` by state looks like the answer and made the request loop in 2.7 (#2494). *Low to medium.*

## 8. Bugs, jank and wasted work

8.1 to 8.4 follow from the code. "Derived" marks findings that also use the Compose or Android sources. None was run. 8.5 holds what I only suspect.

> **Added after this study was finished:** B1, B2, B4, B5 and B16 were run against the published Coil 3.7.0 with Compose 1.13.0 on the desktop JVM. All five are real. The test is `checks/ui/CoilUiCheck.kt` next to this file.
>
> | | Result |
> |---|---|
> | B1 | with `.size(100, 100)`: load cancelled by scrolling, no second start after coming back, 0 of 100 pixels drawn after the network answered. Control without a size: second start, picture there |
> | B2 | only the old token reached the loader |
> | B4 | state `Success`, height 0 dp for a width of 300 dp. Control without a fade: 169 dp |
> | B5 | 300 x 300 dp instead of 300 x 169 |
> | B16 | `Error` without a painter after a failed restart |

### 8.1 The five that matter most

**B1. An item in a lazy list can stay blank for good.** *Derived.*

1. The item scrolls away. `onReset` sets the painter's input to null and trusts that "`ModifierNodeElement.update` will be called with the new input when it's reused" (`ContentPainterModifier:178-183`).
2. The item comes back. Compose hands it its own old node first (`ui/SubcomposeLayout:885-894`).
3. Compose does **not** call `update` when the new modifier element equals the old one: "if modifiers are equals, we REUSE but NOT UPDATE" (`ui/NodeChain:761-775`, `:168-171`).
4. `onAttach` runs, the input is still null, and `launchJob` returns at once (`AsyncImagePainter:226`). Nothing loads until a parameter changes or the node leaves the pool.

| The element is equal, so B1 applies | The element differs, so all is well |
|---|---|
| The request has its own size, or the scale is `ContentScale.None` | A normal `AsyncImage`: its remembered `ConstraintsSizeResolver` is a new object each time |
| and no `placeholder`, `error`, `fallback` or callback parameter | Any of these: a new lambda each time (`compose/utils:100-143`) |
| and the request holds no new listener object | On Android a per-request `.crossfade(...)`: its factory has no `equals` (`CrossfadeTransition:43-65`) |

If the first load had finished, the old picture is still in the painter and shows. Only loads that were **cancelled by scrolling** stay blank, so it hits fast scrolling on slow networks.
*Weight: high, but only for lists that set an explicit size, a common tuning step.* A test: in a `LazyColumn`, load `ImageRequest.Builder(ctx).data("x").size(100, 100).build()` behind a gate, scroll the item out, scroll back, expect a second execution.

**B2. A new request that counts as "equal" is thrown away, twice.** `AsyncImageState.equals` skips the composable (`compose/utils:161-167`), and the setter of `_input` ignores the value (`AsyncImagePainter:184-193`). New headers, cache policies, listener, extras or decoder are never used, not even by `restart()` or after a re-attach: both send the old request. A refreshed token does not help a picture that failed with 401.
*Weight: high for apps with signed image requests.*

**B3. Placeholder and error painters are frozen.** `transform` runs only when the state changes (`AsyncImagePainter:307-311`), while a new `transform` is only stored (`ContentPainterModifier:99`). Theme switch, animated placeholder colour, late string for an error icon: nothing changes on screen (#1908, open; #3245, open; three open pull requests: #3364, #3426, #3510).
*Weight: medium.*

**B4. With crossfade and a `ColorPainter` placeholder the image may never appear.** *Derived.*

1. A `ColorPainter` has no size, so the `CrossfadePainter` has none either, and it never gets one (`CrossfadePainter:91`, `:127-151`).
2. With only `fillMaxWidth()` in a vertical list, the height is unbounded, so the node takes the minimum: 0 px (`ContentPainterModifier:393-399`).
3. Compose draws nothing into an empty size, so the fade's clock, which starts at the first draw, never starts.

After scrolling away and back the image comes from the memory cache, without a fade, and appears. In a bounded box it fills the maximum and is letterboxed instead. Ways out: `preferEndFirstIntrinsicSize(true)`, or on Android `CrossfadeTransition.Factory(preferExactIntrinsicSize = true)`.
*Weight: high when it happens. I found no issue that describes it, so either people give such images a height at once, or they do not find the cause.*

**B5. After a crossfade the size or zoom can stay wrong.** The union of both sizes is kept for good (`CrossfadePainter:139-144`). Without a fixed size the picture keeps the placeholder's proportions (#1505, #2779, both open). In a fixed box it keeps a wrong zoom (4.3; #1688, open; #3058). With `useExistingImageAsPlaceholder` the start is the previous `CrossfadePainter`, so the union only ever grows.
*Weight: high. Any placeholder drawable that is larger than the decoded picture in one direction can do it.*

### 8.2 Display bugs

| | What the user sees | Cause | Weight |
|---|---|---|---|
| B6 | With crossfade the picture is centred, whatever `alignment` says, if the two sizes differ. It stays so after the fade | `CrossfadePainter:165-171`, `CrossfadeDrawable:248-276`; #3234 (open), #2728 | Medium |
| B7 | The background shines through in the middle of a fade | `CrossfadePainter:101-107`, `CrossfadeDrawable:86-103`; see 4.4 | Medium |
| B8 | A frame that comes late makes the fade jump. Tests cannot step it, and the system's animation scale has no effect | wall clock: `CrossfadePainter:100-101`, `CrossfadeDrawable:86`, `:223` | Medium |
| B9 | Grainy, jagged small pictures on desktop, iOS and macOS | The downscale uses `SamplingMode.DEFAULT`, which is nearest neighbour without mipmaps (`core/utils.nonAndroid:57-70`; Skiko's `SamplingMode.kt`, line 17), called from `SkiaImageDecoder:43`. #2883 (open). The web path asks the browser for `resizeQuality: 'high'` (`WebWorker:65-69`) | High on those platforms: every thumbnail |
| B11 | If one side is fixed and the other only limited, `Crop`, `FillBounds` and the fill scale of the open side take the **whole maximum** of that side and push siblings out | `ContentPainterModifier:408-415`. Example (derived): width 300, height at most 1000, picture 600 × 400, Crop: Compose's `Image` is 400 high, Coil 1000; the picture's own proportions would give 200. #3260 (open), pull request #3745. The pull request says Compose's `Image` does the same. Its source (`ui/PainterModifier:269-299`) and the workaround in the issue say it does not | Medium |
| B16 | A reload that fails removes the picture that was there | `Loading(null)`, then `Error(null)`: `AsyncImagePainter:278-284`, `:328-331` | Medium |
| B17 | `useExistingImageAsPlaceholder` with a memory hit switches hard, without a fade | `AsyncImagePainter.nonAndroid:29`, `CrossfadeTransition:58-61`; #3473 (open) | Low |
| B20 | With `useExistingImageAsPlaceholder` in a lazy list, an item can first show **another item's picture** | `onReset` clears the input but not the child painter, and the next load takes it as the placeholder (`ContentPainterModifier:178-183`, `AsyncImagePainter:280-282`) | High if the option is used in a list: a wrong face in a chat |
| B21 | Blurry image under a parent that asks for intrinsic sizes | Every intrinsic query also calls `setConstraints` (`ContentPainterModifier:295-357`), so a query with one unbounded side decides the size. In #2984 (open) the request is 64 dp × undefined, drawn cropped into 64 × 120 dp. Derived | Medium |
| B23 | GIFs do not play and crossfades end at once in a view whose context has no `LifecycleOwner` (application context, overlay window) | `isStarted` stays false (`GenericViewTarget:22`, `:54-57`); the lifecycle is searched in the context only (`RequestService.android:66-70`) | Medium |
| B28 | A GIF in a box of another aspect ratio (`FillBounds`, `fitXY`) is drawn in the wrong place | `ScaleDrawable` puts the centring offset into the child's bounds and then scales the canvas, so the offset is scaled too (`ScaleDrawable:34-40`, `:86-94`). A 480 × 270 GIF in a 1080 × 1080 box with FILL covers x −1680…240 instead of −420…1500. Derived, for Android 12 and newer; older versions ignore the bounds and draw at the top left. #869 (open) | Low |
| B29 | Fit switched to `FillBounds` after a crossfaded load stays fitted | the fade keeps the scale of its creation (`CrossfadePainter:49`, `AsyncImagePainter:311`) | Low |

### 8.3 Options and callbacks that do not do what they say

| | Effect | Cause | Weight |
|---|---|---|---|
| B12 | `ImageLoader.Builder.useExistingImageAsPlaceholder(true)` does nothing | The flag is read from the user's request, which does not know the loader's defaults yet (`AsyncImagePainter:278-284`; `Extras:97-99`; defaults arrive at `RealImageLoader:102`) | Low, experimental option |
| B13 | `ImageLoader.Builder.precision(...)` is ignored by Compose everywhere and by Views | Both set the precision themselves whenever the request does not (`AsyncImagePainter:295-298`; `RequestService.android:86-88`, `:133-151`). The KDoc promises "the default precision for a request" (`ImageLoader:199-207`) | Low |
| B14 | `ImageLoader.Builder.maxBitmapSize(...)` is ignored off Android, as is every other loader option that a fetcher or decoder reads through `Options` | Android merges defaults into the options (`RequestService.android:169`), the other platforms pass only the request's extras (`RequestService.nonAndroid:46`) | Medium: it is a safety limit |
| B18 | A custom `Transition.Factory` that reads `target.view` crashes in Compose | It is called with a fake target that throws (`AsyncImagePainter.android:28`, `:45-48`) | Low |
| B22 | State changes and `onSuccess` can run on a background thread | After a suspension that does not change the dispatcher, the rest runs on the thread that resumed it (`DeferredDispatch:44-55`; recorded by `DeferredDispatchTest:37-50`). An interceptor with a `delay` or a mutex is enough | Medium: hard to find |
| B24 | `BitmapImage.draw(canvas)` off Android ignores the canvas's transform and clip | `writePixels` (`Image.nonAndroid:89-91`) | Low: the painters do not use it |
| B25 | Desktop, iOS and web tests with `crossfade(true)` record an empty first frame. A late collector misses events | `FakeImageLoaderEngine:47-48`, `:208-214`, `FakeImageLoaderEngine.nonAndroid:5-7`; see 6.2 | Medium for library users' tests |
| B26 | `Listener.onSuccess` fires before the picture is set in Compose | The listener is called inside `execute` (`RealImageLoader:186-190`), the state is set after it returns (`AsyncImagePainter:237-239`) | Low |
| B27 | A callback that reads `painter.input` during the synchronous part sees the previous input | `inputFlow` is written after `restart()` (`AsyncImagePainter:186-191`) | Low |

### 8.4 Wasted work

| | What | Where and how much |
|---|---|---|
| B10 | Off Android, the pixels of SVGs and transformed images are copied **each time their layer is drawn again**. Compose makes a Skia image from the bitmap on every draw (`jb-ui-skiko/SkiaBackedCanvas.nonAndroid:283-313`), and Skia shares the pixels only if the bitmap is marked immutable. The SVG decoder does not mark it (`SvgDecoder:123-126`, `Image.nonAndroid:59-64`), nor does the engine after a transformation (`EngineInterceptor:257-261`) | Medium: 4.4 MiB for a 1080 × 1080 picture, at every frame of a crossfade or of anything animated in the same layer. A plain scroll only moves the layer and copies nothing. Derived |
| B15 | Attaching again runs a finished request again, always | Compose `ContentPainterModifier:169-172`, Views `ViewTargetRequestManager:98-106`. Cheap for a cached bitmap; a full decode, with the placeholder in between, for GIFs and for anything not cached. #2959 (open), pull request #3671; #3142 (open) for Views |
| B19 | An animated placeholder stops when the fade starts. An animated picture under a `CrossfadePainter` is not told to stop when the node is detached | `CrossfadePainter` is not a `RememberObserver`, and `onForgotten` looks only at the outer painter (`AsyncImagePainter:243-247`, `:314-317`) |
| – | New lambdas on every recomposition, and a redraw even if nothing visible changed | `compose/utils:100-143`, `ContentPainterModifier:128-129`; pull request #3722, numbers in 3.1 |
| – | One measure too many for a memory hit without fixed size (derived) | 2.2 |
| – | On attach the old child painter is started, then replaced | `AsyncImagePainter:219-223` |
| – | A pooled lazy node keeps its bitmap; seven per content type | 2.5 |
| – | Three `ImageRequest` objects or more per load | 2.2 |
| – | Every RecyclerView bind starts a job that is cancelled in the same call | `RequestDelegate.android:55-60` |
| – | Two views of one picture decode twice | L23 |
| – | `MovieDrawable` redraws at the display's rate, not the GIF's (below API 28) | `MovieDrawable:69-92` |

### 8.5 Suspected, not established

| Suspicion | What is missing |
|---|---|
| B1 is the cause of #3379 (LazyRow, one local file with a different transformation per item, cancelled items stay empty) | Whether those requests set a size. The reproduction project linked in the issue would show it; I did not fetch it |
| Each copy of B10 also costs a texture upload on the GPU | Skia's caching by image identity; not read |
| #2959 (flicker in movable content) also for cached bitmaps | By the code a cached bitmap comes back in the same frame, so I would expect no flicker. The report may concern a miss or an unshareable image |
| #2936 (flicker in a grid since 3.1.0) and #2953 (thumbnails missing after a fast scroll) | I found no line that explains them |
| Switching `contentScale` between `None` and another value by load state restarts the request in a loop, as in #2494 (2.7.0) | 3.x still starts a new request for that change (`compose/utils:88-98`), but I did not trace a full cycle |

### 8.6 Where the documentation and the code disagree

| Document | Says | Code |
|---|---|---|
| README:43 | `AsyncImage` uses `rememberAsyncImagePainter` internally | It has its own node (`AsyncImage:160-179`); only `SubcomposeAsyncImage` does |
| README:112 | The state in `SubcomposeAsyncImage` "is up to date immediately" | Not with an explicit size or `ContentScale.None` (`SubcomposeAsyncImage:185-203`) |
| `FakeImageLoaderEngine:208-214` | The default transformer clears the transition | Only on Android |
| `ImageLoader:199-207` | Sets the default precision | B13 |
| CL:861 | Crossfade runs only if `View.isShown` | The check is gone |

## 9. What Coil gets right, and a rewrite would likely break

Each line was learned from a bug or a measurement. The evidence column doubles as a list of regression tests to write before the first release.

### 9.1 The first frame

| | What Coil does | Evidence | How a rewrite loses it |
|---|---|---|---|
| K1 | A memory hit is drawn in the first frame. No recomposition, no subcomposition, no placeholder in between | Coil broke this in 0.12 by moving the lookup to a background thread, and moved it back in the next release (CL:1054, then CL:1004-1006, #513). `RealImageLoaderAndroidTest:294-311`; `AsyncImageTest:561-576` (one composition), `:607-638` (first state seen is `Success`) | One dispatcher switch before the memory lookup; a mapper or keyer that suspends; state read in composition |
| K2 | The same works where there is no main dispatcher: desktop without `kotlinx-coroutines-swing`, screenshot tests, previews | `Unconfined` until something changes the dispatcher (`DeferredDispatch:17-34`); CL:203-204, CL:230, CL:350; `DeferredDispatchTest:37-113` | Using `Dispatchers.Main.immediate`, which throws or posts there |
| K3 | A request built inline at each recomposition does not restart the load, and all three composables can be skipped | CL:385-386, CL:225 (transformations count, #2693), CL:249; `AsyncImageTest:731-767`, `:770-806`, `:1063-1099` | Comparing by identity restarts always; comparing everything restarts for each lambda. What to do with the ignored parts is B2 |
| K4 | A new listener or target does not restart the load | CL:389 | Plain data-class equality on the request |
| K5 | The load waits until the space is larger than zero, and the wait can be cancelled | CL:699 (#1028), CL:156; `ConstraintsSizeResolverTest:15-76` | Starting in the first measure: animated and lazy layouts often begin with 0 × 0 |
| K10 | Paparazzi, Roborazzi and the preview tool get a finished picture in one pass | CL:203-204, CL:336-338 (#1910), #1754, #2489 | Anything that needs a second frame, a real dispatcher or `onDraw` |

### 9.2 Layout

| | What Coil does | Evidence | How a rewrite loses it |
|---|---|---|---|
| K6 | Sensible sizes for the awkward constraints: scrolling parents, one infinite side, `ContentScale.None`, a painter with one infinite dimension, a parent that uses `IntrinsicSize`, inverted constraints | `AsyncImageTest:642-673` (#1133), `:678-692` (#1217), `:696-728` (#1821), `:810-930` (#2573); CL:46 (#3470), CL:268, CL:437 (#1826), CL:664 (#1134); comment for #3459 in `compose/utils:209-214` | Any new measure policy. These are the cases to port first |
| K7 | With nothing to draw it takes no space, instead of filling the maximum | CL:269; `AsyncImageTest:1035-1059` | Copying Compose's own `Image`, which fills |
| K8 | A scrolled lazy list reuses painter and node. 3.1 made `AsyncImage` 25 to 40 % faster with 35 to 48 % fewer allocations | `ContentPainterModifier:72-73`, `:178-183`; CL:199-200 (#2795, 58 reactions) | One composition-scoped object per item (`remember`, `LaunchedEffect`, `collectAsState`). Keep the reuse, fix B1 |

### 9.3 Transitions

| | What Coil does | Evidence | How a rewrite loses it |
|---|---|---|---|
| K9 | No fade for a memory hit; scrolling back does not flicker | `CrossfadeTransitionTest:35-54` | Fading whenever the painter changes |
| | A placeholder that is a cached copy of the picture stays opaque under the fade | `CrossfadeTransition:34`, `AsyncImagePainter.android:35` | A plain dissolve pulses |
| | The size does not change when the fade ends | CL:140 (#3057); `CrossfadePainterTest:85-104` | Dropping the start painter from the size at the end |
| | The clock starts at the first draw, so an item prefetched off screen still fades in | `CrossfadePainter:99-100` | Starting an animation when the result arrives |
| | Pictures are not stretched when their proportions differ; the start shows even before the fade starts | CL:1405, CL:1325-1326 | Drawing both layers into the full bounds |
| | Fades obey `maxBitmapSize` | CL:11 (#3630); `CrossfadePainterTest:146-167` | Handing a vector painter a huge size to rasterise |

### 9.4 What the screen needs from the cache

| | What Coil does | Evidence | How a rewrite loses it |
|---|---|---|---|
| K11 | A larger cached picture serves a smaller request (with inexact precision, which Compose always sets). One pixel of difference and rounding are forgiven. One open side means "fit" | `MemoryCacheService:111-199`; CL:1219 (#360), CL:862 (#899), CL:607 | Exact sizes in the key: two list cells that differ by a pixel decode twice |
| K12 | No bitmap above 4096 × 4096 unless asked for | CL:306-307, CL:119 (#3259), CL:223; #2909, #3169 ("Canvas: trying to draw too large bitmap" kills the app) | "Original size" taken literally |
| K19 | A picture that is on the screen stays findable through a weak reference, even when the strong cache drops it. Night mode is part of an Android resource's key. Hardware bitmaps only where they can be drawn. No pooling of bitmaps | CL:131-134, CL:1359, CL:1241, CL:831-836 | A strict LRU only: list to detail and back decodes again. Pooling: showing memory that is being reused |

### 9.5 Views

| | What Coil does | Evidence | How a rewrite loses it |
|---|---|---|---|
| K13 | One request per view: a new `load` cancels the old one. Detach cancels, attach restarts, and a view that never gets attached leaks nothing | `DisposableTest:119-144`, `:147-169`, `:187-200`; `LifecyclesTest:32-69`; CL:1011 (#518); `ViewTargetRequestManager:91-96` | Keeping jobs outside the view: recycled rows show the wrong picture |
| K14 | View sizes: padding, `WRAP_CONTENT` = the display's size, `CENTER` and `MATRIX` = original, `GONE` views, at least 1 px, safe against a double resume; inexact only if the view that shows the picture also gave the size | `ViewSizeResolverTest:38-93`; `RequestServiceTest:54-119`; `ImageRequestTest:127-151`; CL:943, CL:954-958 (#587, #562), CL:1107 (#397), CL:1218 (#344), CL:1349, CL:1428 | Reading `width` and `height` once |
| K15 | Drawables: `mutate()` before use, tint, state, level and visibility passed to the children, GIF plays on the second load, `Animatable2Compat` callbacks, exact intrinsic size on request | CL:226, CL:960 (#585), CL:967-968 (#572, #577), CL:1289, CL:1351, CL:1362 | A new drawable wrapper starts without all of it |

### 9.6 Errors, platforms, tooling

| | What Coil does | Evidence | How a rewrite loses it |
|---|---|---|---|
| K16 | `null` data is a defined case: fallback picture, then error picture, then `onError` | CL:1303; `RealImageLoaderAndroidTest:221-256` | Treating `null` as "nothing to do" leaves the old picture |
| K17 | Pixels are ready before they reach the main thread: `prepareToDraw` on Android; immutable bitmaps on Skia, so a draw shares them; on the web the browser decodes and shrinks in a worker, the job can be cancelled, and the pixels move in one bulk copy | CL:228; `SkiaImageDecoder:44`, `WebWorker:166`; `WebWorker:65-69`, `:163`, `:189-193`; CL:106 (#3305, 16 reactions), CL:9 | **This is the largest risk for a decoder written in Kotlin.** On the web it blocks the page unless it runs in a worker, see D15 |
| K18 | Passing a painter, a vector or an unbuilt request as `model` throws with a sentence that names the fix. Lint catches `error()` used as a function by mistake | `compose/utils:241-257`; `AsyncImagePainterTest:554-582`; CL:113 | `model: Any?` accepts everything, silently |
| K20 | Baseline profiles, R8 rules, inspector properties for Layout Inspector | CL:470, CL:49 (#3518), `ContentPainterModifier:132-147` | Forgotten until users report slow starts and release-only failures |

## 10. What a better design would do

Everything here is a proposal. Statements about Compose and ImageKodec were checked in their sources, but nothing was built or run.

### 10.1 The shape

Coil has two display engines, one for Compose (`AsyncImagePainter`) and one for Views (`GenericViewTarget` with its delegates). They differ in sizing, transitions, lifecycle and bugs. I would write **one state machine in common code**, without Compose and without Views, and put thin shells around it.

```kotlin
/** One per place on the screen. Common code, main thread only. */
class ImageSession(shell: Shell) {
    var request: ImageRequest          // each new value is sorted into one of three kinds (D6)
    fun resize(needed: Size)           // called by every layout pass (D3)
    fun start(); fun stop(); fun retry()
    val state: ImageState              // what an app may read (D1)
    val layers: Layers                 // what to draw: from, to, fraction (D7)

    interface Shell {
        fun redraw()
        fun relayout()                 // the source's size is now known (D4)
        suspend fun nextFrame(): Long  // the toolkit's own clock
        val motionScale: Float         // 0 = reduced motion
    }
}

@Composable
fun AsyncImage(
    model: Any?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    state: ImageState? = null,         // pass one to read progress or to retry; null allocates nothing
    placeholder: Painter? = null,
    error: Painter? = null,
    transition: ImageTransition? = null,
    alignment: Alignment = Alignment.Center,
    contentScale: ContentScale = ContentScale.Fit,
    // … the rest as in Coil
    content: (@Composable BoxScope.(ImageState) -> Unit)? = null,   // slots, without subcomposition (D1)
)
```

The situations of 7.1, with this design:

| Situation | Answer | Situation | Answer |
|---|---|---|---|
| Feed | height known early (D4), loads ahead (D12) | Thumbnail that grows | D3 |
| Chat, sent photo gets its URL | same picture under two keys (D2) | Animated stickers | one decode for all copies (D11) |
| Zoom gallery | D3 up to the size cap, tiles need codec work (D13) | Very large images | D13 |
| Avatar with initials | `content` slot (D1) | Right to left | alignment per layer, in one place (D7) |
| Shared element | D2, D3, D4 together | Reduced motion | D7, D11 |
| Blurred or tinted header | D14 | Dark mode | D6, D18 |
| Progress, retry | D1, D6 | Several qualities | D13 |

### 10.2 The proposals

**D1. A state object, and slots without subcomposition.** *Solves L4, L5, L6.*

```kotlin
@Stable
class ImageState {
    val phase: Phase          // Empty, Loading, Shown, Failed; only a change of phase recomposes its readers
    val progress: Float?      // a snapshot state of its own; null = length unknown
    val image: Image?         // on the screen now, also during a reload
    val source: SourceInfo?   // size, format and frames of the file, not of the bitmap
    val error: Throwable?     // set too when a reload failed and the old picture stays (B16)
    fun retry()               // always with the newest request
}
```

In composition, ask the memory cache only one question: is there any picture for this key, of any size? If yes, the phase is `Shown` from the first composition on. If no, it is `Loading`, and that is true, because a miss cannot be loaded before the first frame. So slots are ordinary children and need no constraints. `KiteAsyncImage` in ImageKodec's Coil module already does this lookup (`KiteAsyncImage.kt`, lines 141 and 244 to 258).
- *Cost.* The key is built in composition instead of in measure: the same work on the same thread, earlier. Remember it per request, and look again at the start of the load.
- *Risk.* Compose may compose items that never show, so the lookup must have no side effects and be thread-safe. The entry can be evicted before the draw: hold the picture. Keys that need I/O must be left out (D8).

**D2. Show the best cached copy at once, then the right one.** *Solves L2; helps L1, L15.*

Index the memory cache by the key **without** the size. Under it, keep a short list of variants (size, opaque or not, transformed for which size). Draw the smallest that is big enough, otherwise the largest there is, and load the right one behind it. No placeholder, no `Loading`, no fade. Let a request name a `sameAs` key, so that a server's `?w=200` and `?w=1600`, or a local file and its uploaded URL, count as one picture.
- *Cost.* One more level in the cache. Two copies of a picture in memory during the change; drop the smaller afterwards.
- *Risk.* A blur or rounded corners made for 200 px look wrong at 1000 px. Use a transformed variant only if the transformation declares that it scales.
- Coil had this until 0.11 and lost it when mappers moved to a background thread (CL:1057). D8 keeps them on the caller's thread.

**D3. The size may change while the picture is shown.** *Solves L1, B21.*

```kotlin
sealed interface Resize {
    class Grow(val factor: Float = 1.25f, val settle: Duration = 100.milliseconds, val followZoom: Boolean = false) : Resize
    object Once : Resize        // what Coil does
}
```

1. Every measure reports the size it needs. Decode again if that is more than `factor` times what was decoded, and the source has more to give.
2. The old picture stays, the phase stays `Shown`, there is no fade.
3. While the size is animating, wait until it is still for `settle`. Ask for a step more than needed, so that dragging a window edge does not decode for every pixel.
4. In a lookahead pass, take the target size and ignore the steps between (`isLookingAhead`, `ui/IntrinsicMeasureScope:37`).
5. An intrinsic query never fixes the size. It may **start** a load, or else a parent that asks before it measures gets 0 for ever, which was #2573 (K6).
6. Never decode again to shrink.

*Zoom.* A picture can learn that a parent layer scales it: `registerOnLayoutRectChanged` is public, debounced, and fires when a layer's scale changes (`ui/OnLayoutRectChangedModifier:147`, `ui/NodeCoordinator:620-683`, `ui/RectManager:344-347`). It also fires on every scroll, so register only while the bitmap is smaller than the source. It cannot see a transformation made while drawing. Derived from the sources.
- *Precedent.* `KiteImage` decodes again when its box grows (`KiteImageComposable.kt`, lines 169 and 297), without a factor, a pause or zoom.
- *Cost.* A second decode. For all formats except JPEG, JPEG 2000 and JPEG XR it is a full one (ImageKodec `docs/resizing.md`). The bytes must be at hand again, from the disk cache or a local file. Two bitmaps at the change.
- *Risk.* An endless loop if the result is always smaller than asked (size cap, a transformation that shrinks). Compare with what was **asked**, not with what came.

**D4. Lay out from the file, not from the bitmap.** *Solves L7, L22 and #1213. D2 and D3 need it: otherwise an unsized image jumps when a better copy arrives.*

- The natural size is the source's, after EXIF orientation, whatever was decoded.
- The app can pass what the server knows: `sourceSize(1200, 800)` on the request.
- While the file is still downloading, read its header from the first bytes. ImageKodec's documentation promises `probe` only for whole files, but its tests read the size from files cut at 64 KiB (`WebpDecoderTest.kt`, line 367; `JxlDecoderTest.kt`, line 267).
- Remember size and a colour or thumbhash per key in a small file, so that the second start lays out at once.
- In debug builds, log one line when an image has had no room for a second.
- *Cost.* One extra layout pass when the size becomes known; a small store that must be bounded.
- *Risk.* A JPEG with a big colour profile or EXIF block can state its size after the first 64 KiB. Then the layout waits as it does today.

**D5. One sizing rule.** *Solves B11, and with D7 also B4 and B5.*

| Constraints | Size |
|---|---|
| Both sides fixed | as given |
| One side fixed | the other from the aspect ratio, clamped to its limits, for **every** content scale |
| None fixed | the natural size, shrunk to fit |
| Aspect ratio unknown | the minimum (K7) |

- *Cost.* None at run time.
- *Risk.* It differs from Coil (which takes the maximum) and from Compose's `Image` for `Crop`, `FillBounds` and the fill scales. Someone who ports an app will see it: write it into the migration guide.

**D6. Three kinds of change instead of "equal or not".** *Solves B2, B3, B12 to B14; helps L5, L14.*

| Kind | Fields | What happens |
|---|---|---|
| Identity | data, key extras, transformations, decoder, light or dark variant | a new load |
| Quality | size, scale, bitmap format | a better copy replaces the picture (D3) |
| Policy | headers, cache policies, priority, listener, placeholder, error, transition | adopted silently; used by the next fetch, by `retry()` and after a re-attach |

The node always keeps the newest request. `KiteAsyncImage` does this for listeners (`NewestListener`, line 225). Merge the loader's defaults into the request once, before any code reads it: B12 to B14 all come from reading too early. In debug builds name the field that caused a restart: that answers "why does my image reload".
- *Cost.* One comparison per recomposition of the caller, when the request is built inline.
- *Risk.* An access token inside the URL is identity, so each new token reloads. Offer a stable key next to the URL.

**D7. A transition gets both pictures, the reason and a fraction.** *Solves B4 to B8, B17, B29, L8, L13, L24.*

```kotlin
fun interface ImageTransition {
    fun between(change: ImageChange): TransitionSpec?      // null = switch at once
}
class ImageChange(val reason: Reason, val from: Layer?, val to: Layer)
enum class Reason { FirstLoad, NewModel, BetterCopy, Reload, Error }
class TransitionSpec(val animation: FiniteAnimationSpec<Float>, val draw: TransitionScope.(fraction: Float) -> Unit)
```

- The layout follows `to` from the first moment. Each layer has its own scale and alignment.
- Time comes from the frame clock and is multiplied by `MotionDurationScale`. Compose 1.13 sets it on Android from the system's animation scale (`ui/WindowRecomposer.android:333-343`) and on iOS from Reduce Motion (`FrameChoreographer.ios.kt`, lines 203 to 211). Its desktop, macOS and web sources set nothing, so there the library must ask the system itself.
- The clock starts at the first draw; no transition for memory hits or better copies (K9).
- **No dip:** if `to` is opaque and covers `from`, keep `from` at full opacity. Otherwise draw both into an offscreen layer, `from` with 1 − p, then `to` with p and `BlendMode.Plus`. The sum is exact.
- *Cost.* An offscreen layer for about 200 ms, for transparent or differently shaped pictures only. A larger public API.
- *Risk.* Twenty cells that fade at once on a slow phone. Keep transitions off by default, as Coil does.

**D8. In measure, only the key and the memory lookup.** *Solves L11, B22, B26. Keeps K1 and K2.*

- Mappers and keyers are plain functions. One that needs I/O says so by its type and gives up the first-frame hit for its own data only.
- Two kinds of interceptor: a plain `RequestTransform` before the lookup (such as adding the width to a URL), and a suspending `Interceptor` after a miss, off the main thread.
- Callbacks arrive on the main thread, in order, after layout, when the picture is already set.
- *Cost.* A Coil interceptor that wants to act on memory hits does not port one to one.
- *Risk.* People will still read a file in the plain function. In debug builds, time it and name the class above 1 ms.

**D9. Start from `measure`, and never rely on `update`.** *Solves B1, B15, B20. Keeps K8.*

```kotlin
override fun onReset()  { session.dropPicture() }                          // the picture, not the request
override fun onAttach() { session.mustStart = true; invalidateMeasurement() }
override fun onDetach() { session.stop() }                                 // cancels; a finished picture stays
override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
    session.request = request; session.resize(sizeFor(constraints)); session.start()   // no-op if already right
    …
}
```

`onAttach` of a reused node runs **before** it gets its new modifier (`runtime/Composables:329-335`, `ui/LayoutNode:1456-1484`), and `update` may not run at all. `measure` runs after all changes, with the right constraints. A reused node is not measured by itself if nothing changed, hence `invalidateMeasurement()`. For requests with a fixed size, `sideEffect { }` in `onAttach` does the same without a measure (`ui/Modifier:345-353`).
- *Cost.* One measure of a leaf per reuse.
- *Risk.* The sketch is derived from the Compose sources and needs a test first. A picture kept while detached holds memory. `onReset` releases it when the node goes to the pool, which Coil does not do.

**D10. Compare before allocating and before drawing.** *Solves L20.* Hand painters and callbacks to the node as plain fields, without wrapper lambdas, and call `invalidateDraw` only if something visible changed. Pull request #3722 measured 13 % less frame time for a similar change (its author's numbers). No cost and no risk that I can see.

**D11. Animation in common code.** *Solves L12, B19, B28.*

An animated image is immutable: frames and durations. It can be shared and cached. The position in time lives outside, in a `Playback` with `playing`, `frame`, `iterations` and `seekTo()`. Thirty copies of a sticker share one decode, and one `Playback` keeps them in step. Redraw only when the frame changes, stop when not visible (`ui/OnVisibilityChangedModifier:66`), show the first frame under reduced motion.
- *Needs from the codec.* Pulling one frame at a time. ImageKodec pushes all frames into a callback (`decodeAnimationFrames`), so today one keeps them all or blocks a thread per animation. A 480 × 270 clip with 60 frames is 30 MiB.
- *Risk.* Memory. Keep all frames only if they fit a budget; otherwise decode a few ahead. On the web each new frame is an upload of pixels (D15).

**D12. Priority follows visibility, and equal loads are joined.** *Solves L9, L23.* Load as soon as the list measures an item ahead of the viewport, but with low priority. Compose does the measuring on Android, iOS and most browsers (`foundation/LazyLayoutCacheWindow`). Desktop and macOS have no prefetch (2.5), so offer a small helper that watches a list state and preloads the next models at the size of the visible ones. Raise it when the item is seen (`ui/OnFirstVisibleModifier:79`). A preload without a list must state a size; do not default to the original. Places that want the same picture at once share one download and one decode, which ends when the last of them leaves.
- *Cost.* The engine's queue must be able to change the priority of a running load and to count who waits for it.

**D13. Several sources of one picture.** *Solves L3; prepares L10.*

`ImageRequest { data(full); preview(thumb) }`. A better picture is never replaced by a worse one, and the preview is cancelled when the full one comes first. Three previews cost no second download:
- the thumbnail inside the file (`decodeThumbnail`: HEIC, AVIF, JPEG EXIF);
- the first part of a JPEG. ImageKodec has no streaming, but it decodes a cut JPEG: "softer" for a progressive file, mid-grey blocks for a baseline one (`docs/decoding.md`). So this is useful for progressive files only, and `ImageInfo` does not yet say which kind a file is;
- a colour or thumbhash from the store of D4.

Tiles for maps and scans need a region decode, which ImageKodec does not have. Leave room for it: let an image draw "this part at this scale" rather than hand out one bitmap.
- *Cost.* Two requests for a preview by URL; repeated decodes for a progressive one.

**D14. Shape belongs to the place, effects to the draw.** *Solves L17 and #37, the most wanted open issue.*

- Circle and rounded corners are a property of the view or composable. They clip every layer, the placeholder and the error picture too, and one cached bitmap serves all shapes.
- Blur, tint and scrim are drawn, not baked in, over a small copy (64 px is enough for a blurred header).
- A palette is computed on demand from the same decode and cached with it: `state.palette()`.
- Pixel transformations stay for the rest, and declare whether they scale (D2).
- *Cost.* Android before 12 has no blur at draw time and needs a software one.

**D15. Pixels.** *Solves B9, B10. Keeps K17.*

1. Shrink by averaging. ImageKodec does: an alpha-weighted box filter (`docs/resizing.md`).
2. Mark every Skia bitmap immutable. Make it impossible to build an image without it.
3. **On the web, do not decode on the page's thread.** Either let the browser decode in a worker what it can, as Coil does, and use ImageKodec for the rest; or run ImageKodec in a worker, which means shipping it a second time as a bundle of its own. I would start with the first.
4. **On the web, use Skiko's bulk copy.** KiteCanvas documents 72 ms (JS) and 148 ms (Wasm) for a 1920 × 1080 image on the drawing thread, because `installPixels` copies byte by byte, and says there is no faster way (KiteCanvas `docs/live-image.md`, lines 89 to 97). Coil uses `installPixelsFromArrayBuffer` from the same Skiko version, 0.156.1 (`WebWorker:163`), one bulk copy. It is a suspending function, so it must run before the draw, not in it. In Kotlin/JS an array is a typed array, so it applies directly. In Wasm a copy out of Kotlin's own memory remains. I measured neither.

**D16. Shells for more than Compose.** *Solves L18, L19, B23.*

| Shell | What it should do better |
|---|---|
| Compose | D9 |
| Android Views | start before attach when the size is fixed; keep the picture on re-attach instead of running again; find the lifecycle in the view tree |
| Widgets, notifications, Glance (#514, #2821) | one suspending call that returns a bitmap within the platform's limit |
| UIKit, AppKit, SwiftUI | `UIImageView.load(url)` with the rules of K13; a small Swift package |
| Swing, DOM | an `Icon`, an `<img>` or `<canvas>` |

- *Cost.* Each shell needs its own tests and documentation, for good. I would do Compose and Android Views first, then UIKit and SwiftUI: Coil offers nothing there, and animated images on iOS are among its most wanted features (#2347).

**D17. A test kit.** *Solves L21, B25.*

```kotlin
val images = TestImages {
    "https://a" shows ColorImage(Red, 40, 40)
    "https://b" fails IOException()
    "https://c" waits gate              // stays in Loading until gate.open()
}
images.requests                         // all since the start, also for a late reader
images.awaitIdle()
```

Fades run on Compose's test clock (D7), or are off on every platform by one switch. One preview function shows a composable in every phase side by side. Cheap, and it makes the bugs of section 8 testable.

**D18. Three things that are missing everywhere in Coil.**
- *Accessibility* (L16): `null` description means decorative; optional spoken state for loading and failure.
- *Dark variant* (L14): `dark(data)` next to `data`, chosen by the theme, part of the identity.
- *Debug overlay*: origin, decoded against drawn size, reason of a cache miss, reason of a restart.

### 10.3 Decide these before writing code

They shape public types and are hard to change later.

| Question | My answer | Because of |
|---|---|---|
| Is the size part of the memory key? | No, it is a property of a variant | D2 |
| What may suspend before the memory lookup? | Nothing | K1, D8 |
| Is the size asked for once, or reported again and again? | Reported | D3 |
| What makes two requests equal? | Three kinds of change | D6 |
| Does an image have state? | No. Time, playback and transitions live outside | D11 |
| Does the layout know the source's size? | Yes, as early as possible | D4 |
| Where is the state machine? | In common code, without Compose | D16 |
| Same names as Coil? | Yes where the meaning is the same. A new name where it is not, so that a port fails to compile instead of behaving differently | D5, D8 |

First D1 to D9 and D16's session, because they depend on each other. D10, D15 and D17 are cheap at any time. D11 to D14 and D18 can follow.

### 10.4 What I would not do

- No subcomposition anywhere, and no copy of `SubcomposeAsyncImage`: D1 replaces it.
- No bitmap pool (CL:831-836 lists why Coil dropped it).
- No promise of sharp zoom beyond the size cap before there is a region decode.
- No change to K1 for the sake of a cleaner thread model. Coil tried it once and went back.

## Not established

- **Nothing was run.** B1, B4, B5, B10, B21 and B28 are the findings I would confirm with a test first; B1 and B4 come with a recipe.
- Whether B1 is the cause of #3379. The reproduction project linked there would show it; I did not fetch it.
- The causes of #2936 and #2953, and whether #2959 also flickers for cached bitmaps.
- I had titles and texts of the issues, not the comments. Someone may have explained a cause there.
- Speed. Coil publishes start-up benchmarks only, and the numbers of #3722 are its author's.
- That a zoom can be observed (D3) follows from reading Compose 1.13, not from a test.
- The cost of moving pixels out of Kotlin's memory on Wasm (D15).
