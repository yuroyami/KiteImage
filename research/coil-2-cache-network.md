# Coil 3: memory cache, disk cache and network stack

Subject: `coil-kt/coil`, commit a03f872 (3.8.0-SNAPSHOT).

**Evidence labels.** "Run" = I ran it against the released Coil 3.7.0 JVM jars (method and output in section 10). "Code" = follows from the cited lines, not run. "Suspected" = plausible but not proven; it says what is missing. Library sources that Coil depends on were read at the exact versions Coil uses (OkHttp 4.12.1, Ktor 3.5.4, Okio 3.18.2).

**Paths.** File names are cited short. The short name maps to:

| Short name | Path from the repository root |
|---|---|
| `MemoryCache.kt`, `RealMemoryCache.kt`, `StrongMemoryCache.kt`, `WeakMemoryCache.kt`, `MemoryCacheService.kt` | `coil-core/src/commonMain/kotlin/coil3/memory/` |
| `LruCache.kt`, `mimeTypes.kt` | `coil-core/src/commonMain/kotlin/coil3/util/` |
| `DiskCache.kt`, `RealDiskCache.kt`, `DiskLruCache.kt` | `coil-core/src/commonMain/kotlin/coil3/disk/` |
| `nonJs/disk/utils.kt`, `js/disk/utils.kt` | `coil-core/src/nonJsCommonMain/kotlin/coil3/disk/utils.kt`, `coil-core/src/jsCommonMain/kotlin/coil3/disk/utils.kt` |
| `contexts.<platform>.kt`, `fileSystems.<platform>.kt`, `collections.<platform>.kt` | `coil-core/src/<platform>Main/kotlin/coil3/util/`; `contexts.kt` alone is the Android file |
| `nonAndroid/contexts.kt`, `js/util/fileSystems.kt` | `coil-core/src/nonAndroidMain/kotlin/coil3/util/contexts.kt`, `coil-core/src/jsCommonMain/kotlin/coil3/util/fileSystems.kt` |
| `android/SystemCallbacks.kt`, `nonAndroid/SystemCallbacks.kt` | `coil-core/src/{androidMain,nonAndroidMain}/kotlin/coil3/util/SystemCallbacks.kt` |
| `EngineInterceptor.kt` | `coil-core/src/commonMain/kotlin/coil3/intercept/` |
| `ImageLoader.kt`, `RealImageLoader.kt`, `Uri.kt`, `EventListener.kt` | `coil-core/src/commonMain/kotlin/coil3/` |
| `ImageRequest.kt`, `core/imageRequests.kt` | `coil-core/src/commonMain/kotlin/coil3/request/` |
| `RequestService.android.kt`, `imageRequests.android.kt` | `coil-core/src/androidMain/kotlin/coil3/request/` |
| `RequestService.nonAndroid.kt` | `coil-core/src/nonAndroidMain/kotlin/coil3/request/` |
| `AsyncImagePainter.kt` | `coil-compose-core/src/commonMain/kotlin/coil3/compose/` |
| `NetworkFetcher.kt`, `NetworkClient.kt`, `NetworkHeaders.kt`, `CacheStrategy.kt`, `CacheNetworkResponse.kt`, `ConcurrentRequestStrategy.kt`, `ConnectivityChecker.kt`, `net/imageRequests.kt` | `coil-network-core/src/commonMain/kotlin/coil3/network/` |
| `DefaultCacheStrategy.kt`, `net/internal/utils.kt` | `coil-network-core/src/commonMain/kotlin/coil3/network/internal/` |
| `CacheControlCacheStrategy.kt`, `CacheControl.kt`, `cc/utils.kt` | `coil-network-cache-control/src/commonMain/kotlin/coil3/network/cachecontrol/` (the last two in `internal/`) |
| `CallFactoryNetworkClient.kt`, `calls.kt` | `coil-network-okhttp/src/commonMain/kotlin/coil3/network/okhttp/internal/` |
| `ktor3/utils.kt`, `ktor3/utils.jvmCommon.kt` | `coil-network-ktor3/src/{commonMain,jvmCommonMain}/kotlin/coil3/network/ktor3/internal/` |
| `HttpEngineNetworkClient.kt`, `HttpEngineUrlRequestCallback.kt` | `coil-network-httpengine/src/androidMain/kotlin/coil3/network/httpengine/internal/` |
| `CrossOriginHttpEngineRedirectPolicy.kt`, `HttpEngineNetworkFetcher.kt` | `coil-network-httpengine/src/androidMain/kotlin/coil3/network/httpengine/` |
| `Image.android.kt`, `Image.nonAndroid.kt` | `coil-core/src/{androidMain,nonAndroidMain}/kotlin/coil3/` |
| `mimeTypes.android.kt`, `BitmapFactoryDecoder.kt` | `coil-core/src/androidMain/kotlin/coil3/util/`, `…/coil3/decode/` |
| `<Name>Test.kt` | the matching test source set of the module |
| names with a library and version, such as "Ktor 3.5.4 `HttpCache.kt`" | the sources of that library, not this repository |

---

## 1. Parity checklist

### 1.1 Memory cache API (`MemoryCache.kt`)

| Member | Behaviour | Line |
|---|---|---|
| `size: Long` | strong tier only; weak entries are not counted | 17, `RealMemoryCache.kt:13-16` |
| `var maxSize: Long` | can be changed at run time; lowering it trims at once; 0 is allowed here | 20, `StrongMemoryCache.kt:80-84` |
| `initialMaxSize` | the size given at build | 23 |
| `keys: Set<Key>` | copy of strong plus weak keys; weak keys can include collected images | 26, `RealMemoryCache.kt:31-34`, `WeakMemoryCache.kt:50-51` |
| `get(key)` | strong, then weak; removes the entry if the image is not `shareable` | 29, `RealMemoryCache.kt:36-45` |
| `set(key, value)` | the caller may store any image under any key; negative image size throws | 32, `RealMemoryCache.kt:47-60` |
| `remove(key): Boolean` | both tiers | 39, `RealMemoryCache.kt:62-67` |
| `trimToSize(bytes)` | strong tier only | 42, `RealMemoryCache.kt:69-71` |
| `clear()` | both tiers | 45, `RealMemoryCache.kt:73-76` |
| `Key(key: String, extras: Map<String, String> = {})` | value equality, `copy` | 54-81 |
| `Value(image, extras: Map<String, Any> = {})` | value equality, `copy` | 89-116 |
| `Builder.maxSizeBytes(Long)`, `maxSizeBytes(() -> Long)` | 0 throws at build (`LruCache.kt:28`), although the setter accepts 0. Run: E14 | 126-135 |
| `Builder.maxSizePercent(context, percent = platform default)` | 0.0..1.0 of "available memory" (1.2) | 141-147 |
| `Builder.strongReferencesEnabled(true)`, `weakReferencesEnabled(true)` | either tier can be switched off | 152-164 |

Reserved value extras: `coil#is_sampled` (Boolean) and `coil#disk_cache_key` (String), written at `MemoryCacheService.kt:218-220`. Reserved key extras: `coil#size` (`MemoryCacheService.kt:60-63`), `coil#transformations` (`core/imageRequests.kt:42-48`), `coil#css` (coil-svg, Android), and `coil#videoFrameIndex`, `coil#preferVideoFrameEmbeddedThumbnailKey`, `coil#videoFrameMicros`, `coil#videoFramePercent`, `coil#videoFrameOption` (coil-video).

`ImageLoader.memoryCache` is nullable; `ImageLoader.Builder.memoryCache(null)` switches it off (`ImageLoader.kt:136-147`). `ImageLoader.newBuilder()` shares the cache instances with the new loader (`ImageLoader.kt:106-116`), which is the documented way to share caches (CHANGELOG 920-921).

### 1.2 Memory cache size per platform

| Platform | "Available memory" | Percent | Typical result | Source |
|---|---|---|---|---|
| Android | `memoryClass`, or `largeMemoryClass` with `largeHeap`; 256 MB if the service fails | 20 %, or 15 % if `isLowRamDevice` | 51 MB for a 256 MB class | `contexts.kt:27-50` |
| JVM | `Runtime.maxMemory()`; 8 GB if unlimited | 15 % | 15 % of `-Xmx`, although Skia pixels are not on that heap | `contexts.jvm.kt:5-12`, `nonAndroid/contexts.kt:8-10` |
| iOS, tvOS, macOS | `min(physicalMemory / 4, 1 GB)` | 15 % | at most 153.6 MB | `contexts.apple.kt:6-11` |
| Linux native | constant 512 MB | 15 % | 76.8 MB | `contexts.linux.kt:5-7` |
| js, wasmJs | constant 512 MB | 15 % | 76.8 MB | `contexts.jsCommon.kt:5-7` |

Size of one image: Android `BitmapImage` = `allocationByteCount`; Android `DrawableImage` = `SizeProvider.size` or 4·w·h; other platforms `imageInfo.computeMinByteSize()` or 4·w·h; `ColorImage` = the constructor argument, default 0 (`Image.android.kt:63-64, 110-119`, `Image.nonAndroid.kt:73-81`). Encoded-side and platform overhead is not counted.

### 1.3 Reaction to memory pressure

| Signal | Reaction | Source |
|---|---|---|
| Android `onTrimMemory(level >= BACKGROUND (40))` | `memoryCache.clear()`: strong and weak | `android/SystemCallbacks.kt:115` |
| Android `level >= UI_HIDDEN (20)` | lowers `maxSize` to `percent * initialMaxSize`, only if `memoryCacheMaxSizePercentWhileInBackground` < 1.0 | 116, 123-147 |
| Android `level >= RUNNING_LOW (10)`, so also `RUNNING_CRITICAL (15)` | `trimToSize(size / 2)` | 117 |
| Android `onLowMemory()` | same as `COMPLETE`, so `clear()` | 179 |
| Android process `ON_STOP` | same as `UI_HIDDEN`; covers an app with a foreground service, which gets no `UI_HIDDEN` | 67-88, 172-177 |
| Activity started, or process `ON_START` | restores `maxSize`, unless the app changed it meanwhile | 149-170 |
| Every other platform | nothing: `NoopSystemCallbacks` with a TODO | `nonAndroid/SystemCallbacks.kt:9-13` |

Options: `ImageLoader.Builder.memoryCacheMaxSizePercentWhileInBackground(percent)`, Android only, default 1.0 = off (CHANGELOG 131-134). Callbacks are registered on the first image that did not come from memory, off the main thread (`EngineInterceptor.kt:80`), hold the loader weakly (42), do not create an unused cache (113), and are skipped in previews (58-63).

### 1.4 Request and loader options of this slice

| Option | Where | Default | Notes |
|---|---|---|---|
| `memoryCachePolicy`, `diskCachePolicy`, `networkCachePolicy` | request and loader | `ENABLED` | `ENABLED`, `READ_ONLY`, `WRITE_ONLY`, `DISABLED`; for the network "disabling writes has no effect" (`ImageLoader.kt:310-331`, `ImageRequest.kt:611-629`) |
| `memoryCacheKey(String \| Key)` | request | null | replaces the keyer; the size is then never added (2.1) |
| `memoryCacheKeyExtras`, `memoryCacheKeyExtra(key, value)` | request | empty | null value removes one (`ImageRequest.kt:448-462`) |
| `placeholderMemoryCacheKey(String \| Key)` | request | null | looked up before the pipeline starts; the caller must know the key (`ImageRequest.kt:636-646`, `RealImageLoader.kt:122-123`) |
| `diskCacheKey(String)` | request | null = the URL | also the de-duplication key (`NetworkFetcher.kt:61, 288-289`) |
| `precision(EXACT \| INEXACT)` | request and loader | `EXACT` in `ImageRequest.Defaults` | the loader value is ignored for most requests, see 5.16 |
| `maxBitmapSize(Size)` | request and loader | 4096 x 4096 | `core/imageRequests.kt:74-92`; not in the key, but respected in the hit test |
| `addLastModifiedToFileCacheKey(Boolean)` | request and loader | false | reads file metadata synchronously when on (`core/imageRequests.kt:106-123`) |
| `httpMethod`, `httpHeaders`, `httpBody` | request | GET, empty, null | `net/imageRequests.kt`; as loader defaults only through `extras[Extras.Key.httpHeaders]`; a request value replaces the default, no merge |
| `ImageLoader.Builder.fileSystem` | loader | `FileSystem.SYSTEM`; on web a file system that throws | `ImageLoader.kt:180-182` |
| `fetcherCoroutineContext` | request and loader | `Dispatchers.IO` | runs all disk cache and network work (`ImageLoader.kt:256-263`) |

### 1.5 Disk cache API (`DiskCache.kt`)

`DiskCache`: `size`, `maxSize` (read only, unlike the memory cache), `directory: Path`, `fileSystem: FileSystem`, `openSnapshot(key): Snapshot?`, `openEditor(key): Editor?`, `remove(key): Boolean`, `clear()`, `shutdown()` (14-61). `Snapshot`: `metadata: Path`, `data: Path`, `close()`, `closeAndOpenEditor()` (69-82). `Editor`: `metadata`, `data`, `commit()`, `commitAndOpenSnapshot()`, `abort()` (93-109). No function is `suspend`, and nothing says that they block.

| Builder option | Default | Line |
|---|---|---|
| `directory(Path)` (JVM and Android also `File`) | required | 127, `coil-core/src/jvmCommonMain/kotlin/coil3/disk/diskCache.kt:12` |
| `fileSystem(FileSystem)` | platform default | 134 |
| `maxSizePercent(Double)` | 0.02 of the free space | 115, 141 |
| `minimumMaxSizeBytes(Long)` | 10 MB | 116, 151 |
| `maximumMaxSizeBytes(Long)` | 250 MB | 117, 160 |
| `maxSizeBytes(Long)` | unset; overrides the three above | 168 |
| `cleanupCoroutineContext(CoroutineContext)` | empty, so the IO dispatcher | 177 (`cleanupDispatcher` is deprecated, 185) |

If the free space cannot be read, the size is the minimum (193-199).

### 1.6 Disk cache per platform

| Platform | Default instance | Directory | Free space used for sizing |
|---|---|---|---|
| Android | one per process, shared by all loaders | `java.io.tmpdir` + `/coil3_disk_cache` (the app's cache directory) | `StatFs.availableBytes` after `mkdir()` of one level (`fileSystems.android.kt:7-10`) |
| JVM desktop and server | one per process | `java.io.tmpdir` + `/coil3_disk_cache`, for example `/tmp/coil3_disk_cache` | `File.freeSpace`, no `mkdir`: 0 when the directory is missing, so 10 MB (`fileSystems.jvm.kt:6-8`) |
| iOS, tvOS, macOS, Linux native | one per process | `$TMPDIR` or `/tmp`, + `/coil3_disk_cache` | constant 4 GB, so 85.9 MB (`fileSystems.nonJvmCommon.kt:6-9`, TODO) |
| js, wasmJs | none: `null` | — | — (`js/disk/utils.kt:5-6`); the default file system throws and names `NodeJsFileSystem` for Node (`js/util/fileSystems.kt:10-73`) |

Source of the shared instance: `nonJs/disk/utils.kt:12-18`. Temp directory: Okio `FileSystem.kt:162` (JVM), `UnixPosixVariant.kt:60-66` (native).

### 1.7 Network core API

| Type | Members | Extension point? |
|---|---|---|
| `NetworkFetcher.Factory(networkClient: () -> NetworkClient, cacheStrategy: () -> CacheStrategy = DEFAULT, connectivityChecker: (PlatformContext) -> ConnectivityChecker = ::ConnectivityChecker, concurrentRequestStrategy: () -> ConcurrentRequestStrategy = UNCOORDINATED)` | all lazily created once; accepts scheme `http`/`https` in lower case (`NetworkFetcher.kt:294-337`). The constructor of `NetworkFetcher` itself is public too and takes the same parts as `Lazy`, plus the disk cache | yes |
| `NetworkClient` | `suspend fun <T> executeRequest(request, block: suspend (NetworkResponse) -> T): T` | yes: any HTTP client |
| `NetworkRequest(url, method = "GET", headers, body, extras)` | `copy` | — |
| `NetworkRequestBody` | `suspend writeTo(BufferedSink)`; factory from `ByteString` | yes |
| `NetworkResponse(code, requestMillis, responseMillis, headers, body, delegate)` | `delegate` = the client's own response object | — |
| `NetworkResponseBody` | `suspend writeTo(BufferedSink)`, `suspend writeTo(FileSystem, Path)`, `close()`; factory from `BufferedSource` | yes |
| `NetworkHeaders` | `get` (last value), `getAll`, `asMap`, `newBuilder`, `EMPTY`; builder `set`, `add`; names in lower case | — |
| `CacheStrategy` | `suspend read(cacheResponse, networkRequest, options): ReadResult(request \| response)`, `suspend write(cacheResponse?, networkRequest, networkResponse, options): WriteResult(response) \| DISABLED`; `DEFAULT` | yes, experimental |
| `ConcurrentRequestStrategy` | `suspend apply(key, block): FetchResult`; `UNCOORDINATED`; `DeDupeConcurrentRequestStrategy()` | yes, experimental |
| `ConnectivityChecker` | `isOnline(): Boolean`; `ONLINE`; platform factory function | yes, experimental |
| `HttpException(response)` | thrown for any status outside 200..299 and 304 | — |
| `CacheNetworkResponse` | `readFrom`, `writeTo`: the metadata format | internal opt-in |

### 1.8 Client modules

| | okhttp | ktor3 | ktor2 | httpengine |
|---|---|---|---|---|
| Targets | Android, JVM | all: Android, JVM, iOS, tvOS, macOS, Linux, js, wasmJs | the same without wasmJs | Android API 34+, or S extension 7+ |
| Library | OkHttp 4.12.1 | Ktor 3.5.4, engine chosen by the app | Ktor 2.3.13 | platform |
| Factory functions | `OkHttpNetworkFetcherFactory()`, `(Call.Factory)`, `(() -> Call.Factory)`, `(callFactory, cacheStrategy, connectivityChecker, concurrentRequestStrategy)` | `KtorNetworkFetcherFactory()`, `(HttpClient, concurrentRequestStrategy)`, `(() -> HttpClient)`, the full form | same as ktor3 | `HttpEngineNetworkFetcherFactory(executor, clock, redirectPolicy, …)`, the same with a `HttpEngine` first |
| Adapter | `Call.Factory.asNetworkClient()` | `HttpClient.asNetworkClient()` | same | `HttpEngine.asNetworkClient(executor, clock, redirectPolicy)` |
| Extra API | — | — | — | `CoilUtils.isHttpEngineAvailable()`, `HttpEngineRedirectPolicy` (interface, with `DEFAULT`), `CrossOriginHttpEngineRedirectPolicy(allowedHeaders)`. The factory functions return `Fetcher.Factory<Uri>`, not `NetworkFetcher.Factory` |
| Found by the service loader, priority | 2 | 1 | 0 | -1, and only when available |

Adding the artifact is enough (Ktor also needs an engine artifact for each platform). `ImageLoader.Builder.serviceLoaderEnabled(false)` switches discovery off. Without configuration each module creates its own client on first use, so connection pool, cookies and interceptors of the app's client are not shared unless it is passed in.

### 1.9 Cache-Control module

`CacheControlCacheStrategy(now: () -> Instant = Clock.System::now)`. Opt-in per loader through the `cacheStrategy` parameter. Needs `kotlinx-datetime`, and core library desugaring on Android API 25 and below (`coil-network-core/README.md:78-79`). Coverage against RFC 9111 is in 4.2.

### 1.10 What a caller can observe

- `SuccessResult`: `dataSource` (`MEMORY_CACHE`, `MEMORY`, `DISK`, `NETWORK`), `memoryCacheKey` (null if not stored), `diskCacheKey` (null unless a file source), `isSampled`, `isPlaceholderCached`.
- `EventListener`: `onStart`, `resolveSizeStart/End`, `mapStart/End`, `keyStart/End`, `fetchStart/End`, `decodeStart/End`, `transformStart/End`, `onCancel`, `onError`, `onSuccess` (`EventListener.kt:29-146`). There is no event for a cache hit or miss, bytes received, eviction, revalidation or a disk error.
- Debug log lines that say why a cached image was rejected (`MemoryCacheService.kt:92-95, 117-121, 183-187, 193-197`; CHANGELOG 1207).
- `HttpException.response` with status, headers and `delegate`.

### 1.11 Documented recipes that must keep working

| Recipe | Where |
|---|---|
| Preload to memory by `enqueue` without a target; preload to disk only with `BlackholeDecoder` and memory policy `DISABLED` | `docs/faq.md:9-33` |
| Use the previous request's memory key as the placeholder of the next (list to detail) | `docs/recipes.md:28-52` |
| Read and write both caches by hand; an entry written by hand with empty metadata is always served | `docs/image_loaders.md:77-94`, `NetworkFetcher.kt:71-79` |
| Custom cache layer as an `Interceptor`; custom `Keyer` | `docs/image_pipeline.md:23-43, 82-95` |
| Per-request headers; custom HTTP client; respect `Cache-Control` | `coil-network-core/README.md` |
| Force refresh by policy `WRITE_ONLY` | follows from `NetworkFetcher.kt:164-170, 221-222` |

### 1.12 Where docs and code disagree

| Document says | Code does |
|---|---|
| `docs/image_loaders.md:5`: each loader has its own memory cache and disk cache | the default disk cache is one per process (`nonJs/disk/utils.kt:12-18`) and null on web |
| `coil-network-core/README.md:81-95`: the example of a per-request header is `Cache-Control: no-cache` | with the default strategy this header has no effect on an image that is on disk: `DefaultCacheStrategy.kt:12-19` never looks at the request |
| `ImageLoader.Builder.precision`: "the default precision for a request" (`ImageLoader.kt:199-207`) | ignored for all requests on Android and for Compose painters on every platform (5.16) |
| `ConnectivityChecker.kt:19-21`: when offline "reading from the network will automatically be disabled" and the request fails with 504 | only a header is sent; what happens depends on the client (4.4) |
| `DiskLruCache.kt:44`: keys match `{1,64}` | the check is `{1,120}` (673, 866) |
| `cc/utils.kt:72-94`: the date format accepts RFC 850 full day names, asctime, `HH-mm-ss` | the format at 95-148 has abbreviated day names, day before month, and `:` only |
| `DiskCache.kt:139`: percentage of "free disk space" on every platform | constant 4 GB on Apple and Linux native |

---

## 2. How the memory cache works

### 2.1 The key

`MemoryCacheService.newCacheKey` (`MemoryCacheService.kt:35-67`):

1. Policy `DISABLED`: no key, so nothing is read or stored (42-44).
2. The request has `memoryCacheKey`: `Key(memoryCacheKey, memoryCacheKeyExtras)` (47-49). No size is added, even with transformations (6.1, item 20).
3. Otherwise the first `Keyer` that answers for the mapped data. No keyer, or a null answer, means "not cached", with a warning in the log (53-57).
4. If there are transformations, `coil#size = options.size.toString()` is added (60-63), beside `coil#transformations` which the request builder already put in the extras.

Built-in keyers: `UriKeyer` (`data.toString()`, so with query and fragment), `FileUriKeyer` (adds the last-modified time if `addLastModifiedToFileCacheKey`), `AndroidResourceUriKeyer` (adds night mode). `ByteArray`, `ByteBuffer`, `Bitmap` and `Drawable` have no keyer, so images from them are never cached.

| In the key | Not in the key |
|---|---|
| URL or other string of the keyer | requested size, scale, precision (tested against the stored image instead, 2.2) |
| `Transformation.cacheKey` of each transformation, and then also the exact requested size | `bitmapConfig`, `colorSpace`, `premultipliedAlpha`, `allowRgb565`, `allowPartialImage`, `maxBitmapSize` |
| `memoryCacheKeyExtras` that the caller adds | decoder factory, fetcher factory, HTTP method, headers, body |
| video and SVG options | `diskCacheKey` |

`docs/upgrading_to_coil3.md:58` states that extras no longer affect the key and leaves it to the caller. Coil 1 compared the bitmap config of a cached image (CHANGELOG 1254) and put request parameters in the key by default (CHANGELOG 1193); neither protection exists now.

### 2.2 When a cached image is accepted

One lookup, one candidate (`MemoryCacheService.kt:77-78`), then in this order:

1. **Hardware bitmap (Android):** reject a `HARDWARE` bitmap if the request has `allowHardware(false)` or the target view is attached to a window that is not hardware accelerated (91-97, `RequestService.android.kt:201-237`).
2. **Size in the key** (transformations): accept only if the strings are equal (112-124).
3. **Not sampled** (the image was decoded at full size) and the request wants the original size or is `INEXACT`: accept (127-129). A missing `is_sampled` extra counts as "not sampled" (242-243), which is what makes hand-stored images usable.
4. **Compare sizes.** Target = the smaller of requested size and `maxBitmapSize` (the latter only for `BitmapImage`, 133-145). If one dimension is undefined the scale is treated as `FIT` (151-157). `FIT` compares the dimension with the smaller ratio, `FILL` the one with the larger ratio (158-172).
5. Difference of at most one pixel: accept (175-177).
6. `EXACT`: accept only if the ratio is 1.0. `INEXACT`: accept if the cached image is at least as large (179-200). There is **no upper limit**: a 4096 px image is returned for a 48 px avatar.

A rejected image stays in the cache; the following store under the same key replaces it.

### 2.3 Where the precision comes from

`EXACT` is the default in `ImageRequest.Defaults` (`ImageRequest.kt:216-231`), but the platform usually overrides it when the request itself has no precision: on Android `INEXACT` for `ImageView` targets that resolve their own size, and for requests without size resolver; otherwise `EXACT` (`RequestService.android.kt:86-88, 133-151`). Compose uses `INEXACT` (`AsyncImagePainter.kt:295-298`). So in normal UI use the `INEXACT` rule applies; `EXACT` applies to `execute()` with an explicit size, notifications, widgets, and all direct non-Android requests.

### 2.4 The two tiers

- **Strong:** `LruCache` with a byte limit; insertion and lookup move the entry to the end; eviction from the front (`LruCache.kt:36-74`).
- **Weak:** `LinkedHashMap<Key, ArrayList<WeakReference + extras + size>>`, sorted by size, largest first (`WeakMemoryCache.kt:47, 65-97`). It is filled by *every* removal from the strong tier: eviction, replacement, explicit removal (`StrongMemoryCache.kt:70-74`).
- **Lookup:** strong, else weak; the weak tier returns the first live image, so the largest (`WeakMemoryCache.kt:53-63`).
- **No promotion:** an image found in the weak tier is not put back into the strong tier (`RealMemoryCache.kt:36-45`). Run M7: an evicted image was read six times and still lost once its last user was gone.
- **Too large for the cache:** stored only as weak reference, so it does not empty the cache (`StrongMemoryCache.kt:99-107`).
- **Not shareable** (animated images and most drawables): never stored by the engine (`MemoryCacheService.kt:209-214`); if the caller stored one, it is removed by the first read (`RealMemoryCache.kt:39-42`).
- **Cleanup** of collected weak entries: full scan after `max(10, number of keys)` operations, so the cost per operation stays constant (`WeakMemoryCache.kt:108-140`).

### 2.5 Locks, threads and cost

One lock (`SynchronizedObject`) around every operation of both tiers (`RealMemoryCache.kt:11`). No work outside memory happens under it. The engine reads it on the caller's thread before it switches dispatcher (`EngineInterceptor.kt:66-75`), so with the immediate main dispatcher a hit can be delivered in the same frame. This is the property to protect (CHANGELOG 1004-1007).

A hit costs: one `Options`, mapping, keyer string, `Key` (hash of the whole URL string plus the extras map), a lock, one or two hash lookups, a new `Value` object (`StrongMemoryCache.kt:89-91`), and on JVM and Android a copy of the two-entry extras map, because `toImmutableMap` always copies there (`collections.jvmCommon.kt:10-14`). On native and web the LRU map does a remove and an insert for each hit (`collections.nonJvmCommon.kt:8-33`). None of these is large; I did not measure them.

---

## 3. How the disk cache works

### 3.1 What is stored

Two files for each entry, plus one journal for all (`RealDiskCache.kt:18-25, 49, 70-73`):

```
<directory>/journal
<directory>/<sha256(diskCacheKey) in hex>.0    metadata, text
<directory>/<sha256(diskCacheKey) in hex>.1    the response body, unchanged
<directory>/<sha256 …>.0.tmp, .1.tmp           while an editor is open
```

Metadata (`CacheNetworkResponse.kt:14-46`): status code, request time, response time, number of headers, then `name:value` lines. **The URL is not stored** in the metadata or the journal, only its hash. **Only network bytes are stored**: no decoded, resized or transformed result, no dimensions, no format, no thumbnail. File, content, asset and `data:` sources never use the disk cache.

### 3.2 Journal

Text file inherited from OkHttp and DiskLruCache: five header lines (magic, `1`, app version `3`, value count `2`, blank), then `DIRTY key`, `CLEAN key len0 len1`, `READ key`, `REMOVE key`. Each line is appended and flushed at once, also for each read (`DiskLruCache.kt:367-388`). The journal is rewritten after 2000 operations (515) through `journal.tmp` and `journal.bkp` (323-361).

At first use (`initialize`, 167-206): delete `journal.tmp`; if only the backup exists, use it; read all lines; delete the files of entries that end in `DIRTY`; add up the lengths written in `CLEAN` lines. Files are not checked against the journal. A truncated last line leads to a rewrite. Any other parse error deletes the whole directory.

### 3.3 Rules for editors and snapshots

| Situation | Result | Line |
|---|---|---|
| any number of snapshots of one key | allowed | 851-852 |
| `openEditor` while a snapshot of the key is open | null | 402-404 |
| `openEditor` while another editor of the key is open | null | 398-400 |
| `openSnapshot` while an editor of the key is open | null, although the old files still exist | 838 |
| `remove`, `clear` or eviction while a snapshot is open | the entry becomes a "zombie"; files are deleted when the last snapshot closes | 536-573, 687-697 |
| `remove` or `clear` while an editor is open | the commit discards the new files | 451, 483-486 |
| `closeAndOpenEditor`, `commitAndOpenSnapshot` | atomic under the lock | 699-704, 748-753 |
| commit with only the metadata written | keeps the old body file (used for a 304) | 461-474 |

The fourth row has a visible cost: while one request refreshes or revalidates-and-replaces an image, every other request for it treats it as absent and downloads the whole body again, although a complete older copy is on disk (run M3).

### 3.4 Eviction and size

Size is the sum of both files' lengths; journal, file-system blocks and directory entries are not counted. After a commit that takes the size above the maximum, a cleanup job on a single-thread view of the IO dispatcher deletes the least recently used entries until the size fits (507-509, 607-623, 650-669). The size can exceed the maximum until then. An entry that is larger than the whole cache is accepted, and the trim then deletes *everything*, oldest first, including the new entry (run E2: ten entries gone).

### 3.5 Locks and threads

One lock for the index and for all file operations that the cache does itself: `exists` checks, creating files, renames, deletes, journal writes. Only the reading and writing of the two files of an entry happens outside it, by the caller. `size`, `clear()` and `remove()` are plain blocking functions; `clear()` deletes every file and flushes the journal once per entry on the calling thread (638-645).

Cost, counted with an instrumented file system (run E17, one small image):

| Path | File system operations | Other |
|---|---|---|
| hit | 6: three `stat` (both files exist, metadata is not empty), one journal append with flush, open metadata, open body | SHA-256 of the key, regex check of the key, metadata parse, one connectivity check |
| miss, then store | 23: twelve `stat`, four opens for writing (each file is first created empty, then opened again), two renames, three journal appends with flush, two opens for reading | the metadata just written is read back and parsed (`NetworkFetcher.kt:115`), and the decoder reads the body back from the file |

Index in memory (run E12, JDK 21): **1.14 KB of heap per entry**, because each entry holds four `Path` objects of about 70 characters (`DiskLruCache.kt:800-811`). A full 250 MB cache of 20 KB thumbnails has 12,500 entries: 14 MB of heap, which is a lot beside a typical limit of 256 MB on Android.

### 3.6 Crash safety and corruption

- A process killed during a first download: the `DIRTY` entry is removed at the next start. Correct.
- A process killed while an **existing** entry is rewritten: the old, complete copy is deleted too, because the last journal line for it is `DIRTY` (308-314). Run M4.
- No `fsync` for body, metadata or journal, and no checksum. After power loss a `CLEAN` line may refer to a file that is empty or incomplete. `snapshot()` checks only that the files exist (840-850), not their length, although the length is in the journal. Whether this occurs in practice on a given file system was not tested.
- Journal missing while the files are there: a new journal is written and the files stay, unknown to the cache and never deleted (204). Run M6: size 0, 5 KB still on disk.
- Corrupt journal: everything is deleted. The entries read before the bad line stay in the index: run E13 shows `size` going to -5100, and a key that was `DIRTY` can no longer be written until restart.
- A failing journal append is hidden (`FaultHidingSink`), after which `openEditor` returns null (425-427). The flag is cleared only by a journal rewrite, which this branch does not start; it needs 2000 operations or a restart. So one short "disk full" moment makes the cache read-only for a long time (run J1).

### 3.7 Two instances or two processes on one directory

Documented as an error (`DiskCache.kt:124-125`, `DiskLruCache.kt:48-50`), but neither prevented nor detected: there is no lock file, and no registry of open directories.

- *One process, two loaders, default configuration:* safe, because the default instance is shared.
- *Two processes, default configuration:* both use the same directory. This is the normal case for an Android app that loads images in two processes (`android:process`), and for **every** Coil desktop application of one user, because the default path has no application name (`nonJs/disk/utils.kt:12-18`).

Run M5, two instances as two processes would have them: B does not see what A stored; both can edit the same key and the published entry had **the metadata of B with the body of A**; after B rewrote the journal, A's entry was unknown at the next start while its file stayed on disk.

### 3.8 js and wasmJs

`singletonDiskCache()` returns null (`js/disk/utils.kt:5-6`), so on web there is no disk cache and no metadata. The types explain it: `DiskCache` needs a synchronous `FileSystem` and `Path`, and browsers offer only asynchronous storage. What remains is the memory cache and the browser's own HTTP cache, because the Ktor js engine passes no `cache` option to `fetch` (Ktor 3.5.4 `JsUtils.js.kt:35-41`).

### 3.9 What could be cached and is not

Results of transformations and expensive decodes; the thumbnail-size decode of a large photo; the image size and format, which would allow layout before decoding; frames of videos; images from `content:` or slow file providers; failed lookups with a time limit (today they are stored without one, 4.2).

---

## 4. How a network load works

### 4.1 The steps

`NetworkFetcher.fetch()` runs on the fetcher dispatcher, after the memory lookup failed.

1. **Coordination.** `concurrentRequestStrategy.apply(diskCacheKey, ::doFetch)` (60-62). Default: no coordination.
2. **Disk lookup.** If the disk policy allows reading, open a snapshot for `diskCacheKey ?: url` (65, 164-170). This line is outside the `try`: an `IOException` here fails the image load.
3. **Hand-written entry.** If the metadata file is empty, return the body as it is, `DataSource.DISK` (71-79).
4. **Strategy decides.** Parse the metadata, build a request, call `cacheStrategy.read` (82-84). It answers either "use this response" or "send this request".
5. **Disk hit.** For "use this response": throw `HttpException` if the stored status is a failure (89), otherwise return the file (91-95).
6. **Thread guard.** `NetworkOnMainThreadException` on Android if this is the main thread and the network policy allows reading (102-104).
7. **Send.** `networkClient.executeRequest(request) { response -> … }` (107-108). Everything below happens inside that block, because the client closes the response when it ends.
8. **Write first, then check the status** (110-112). `writeToDiskCache` asks `cacheStrategy.write` for the response to store, opens the editor (atomically from the snapshot if there is one), writes the metadata, writes the body, commits and opens a new snapshot (172-211). A failure while writing is thrown, so it fails the image load (205-210).
9. **Return the file.** Parse the metadata file again, return the body file, `DataSource.NETWORK` (114-121).
10. **Not stored** (policy, `no-store`, or no editor available): read the whole body into a buffer and return it (123-131).
11. **Empty body:** send a second, unconditional request and return its body, with no status check and no caching (136-146). This serves the case "304, but the entry can no longer be used".

Decoding starts only after `fetch()` returned, that is after the last byte was written (`EngineInterceptor.kt:125-131`).

### 4.2 The strategies against RFC 9111

Two exist. **`CacheStrategy.DEFAULT` is the default for every client module** (`NetworkFetcher.kt:296` and each factory); `CacheControlCacheStrategy` is a separate artifact.

- `DEFAULT.read` returns the stored response, always (`DefaultCacheStrategy.kt:12-19`).
- `DEFAULT.write` stores every 2xx, plus 300, 301, 404, 405, 410, 414 and 501, without looking at any header or at the request method (34-48).

So with the defaults a URL is downloaded once and then served from disk until eviction, whatever the server says. This applies to failures too: run E6, a 404 sent with `Cache-Control: no-store` is thrown again without a network call after the server has recovered.

| RFC 9111 topic | `DEFAULT` | `CacheControlCacheStrategy` | Evidence |
|---|---|---|---|
| `max-age` in the response | ignored | honoured | H5 |
| `Expires` | ignored | honoured as `Expires - Date`; the value `0` is handled; **any other invalid value throws on every read** although §5.3 requires "already expired" | `CacheControlCacheStrategy.kt:102-107, 232-245`; E5 |
| `Age`, age calculation | ignored | honoured | 251-269; H12 |
| `no-store` in response or request | ignored | honoured, but only in the first `Cache-Control` line | 283-289; `CacheControl.kt:72-73`; E19 |
| `no-cache` in the response | ignored | revalidates | 180; H10 |
| `must-revalidate` | ignored | blocks the request's `max-stale`; expired entries are revalidated in any case | 176; H9, H11 |
| `s-maxage`, `private`, `public`, `no-transform` | ignored | parsed, unused; right for a private cache | H15 |
| `immutable` (RFC 8246) | ignored | parsed, unused; only matters for a forced refresh | `CacheControl.kt:156-158` |
| `stale-while-revalidate` (RFC 5861) | ignored | ignored | H4 |
| `stale-if-error` (RFC 5861) | ignored | ignored; a stored copy is not used on 5xx, timeout or connection failure | `NetworkFetcher.kt:107-134` |
| Heuristic freshness (§4.2.2, optional) | n/a | not implemented: without `max-age` and `Expires` the lifetime is 0, so **every disk read goes to the network** | 244; H1, H2, H3 |
| `Vary` (§4.1, a MUST) | ignored | ignored, also `Vary: *` | E18, H13 |
| `ETag` / `If-None-Match` | never sent | sent for expired entries | 197-200 |
| `Last-Modified` / `If-Modified-Since` | never sent | sent if there is no ETag; `Date` as substitute | 201-208 |
| 304: update stored headers (§3.2, §4.3.4) | the merge code is there but is not reached: a stored response is always returned first | headers of the 304 replace stored ones, including `Content-Length` and `Content-Type`; **the stored status becomes 304** | `DefaultCacheStrategy.kt:27-32` |
| Request `no-cache` | no effect on a stored image | full download, no validator sent | 159-161; H6 |
| Request `max-age=0` | no effect | conditional request: the cheap refresh | 166-168; H7 |
| Request `max-stale`, `min-fresh` | no effect | honoured | 170-178 |
| Request `only-if-cached` | no effect | not evaluated; passed to the client | 4.4 |
| Methods: only GET is cacheable in practice | any method is stored under the URL | same | `DefaultCacheStrategy.kt:34-40` |
| 206 responses | stored as if complete | same | same |
| Authorization, private data | not considered | not considered | E18 |

Two consequences for a design. First, users who need freshness must choose between "never" and a strategy that contacts the server on each disk read for all servers that send only an `ETag` or nothing. Second, there is no time limit that the app can set ("treat as fresh for one day") except by writing a `CacheStrategy`.

### 4.3 Concurrent requests for one URL

| Case | Behaviour | Evidence |
|---|---|---|
| Default (`UNCOORDINATED`) | N requests give N downloads and N decodes | M2: 8 loads, 8 calls, 8 decodes |
| Second writer | gets no editor; keeps its body in memory; works | `NetworkFetcher.kt:191-196, 123-131`; CHANGELOG 1013 |
| `DeDupeConcurrentRequestStrategy`, disk cache present | one download, the others read the file; still N decodes | M2: 1 call, 8 decodes |
| DeDupe without a disk cache (web, `no-store`, disk read disabled) | the first downloads, then all others download in parallel: more latency, no saving | E8: 6 calls, 506 ms instead of about 250 ms |
| DeDupe, failing host | the waiters retry one after the other: the last waits N times the timeout | E8: 6 calls in sequence, 1505 ms |
| DeDupe, leader cancelled | one waiter takes over | `ConcurrentRequestStrategy.kt:36-39, 66-76` |

The reason is the type: `block` returns a `FetchResult` that owns one source which can be read and closed once, so the strategy cannot give it to several callers and must run `block` again.

### 4.4 Offline and "network disabled"

Neither state stops the fetcher. `newRequest()` only writes a request header (213-230):

| Disk read | Network read (policy and online) | Header |
|---|---|---|
| on | off | `Cache-Control: only-if-cached, max-stale=2147483647` |
| off | on | `no-cache`, or `no-cache, no-store` if disk writing is off |
| off | off | `no-cache, only-if-cached` |
| on | on | none; the caller's header is kept |

The header replaces a `Cache-Control` set by the caller. The rest depends on the client:

- **OkHttp** answers `only-if-cached` itself with 504, even without a cache (OkHttp 4.12.1 `CacheInterceptor.kt:60-75`; run J4).
- **Ktor**: only its optional `HttpCache` plugin reads the directive (Ktor 3.5.4 `HttpCache.kt:176`). Without the plugin the engine decides. The CIO engine sends the request: run K1, one request at the server, and the image was downloaded although the policy was `DISABLED`. Ktor's OkHttp engine gives 504 like OkHttp itself (run K1). The Darwin engine tells the system to ignore its cache (`NSURLRequestReloadIgnoringCacheData`, Ktor 3.5.4 `DarwinRequestUtils.kt:28`), and the js engine passes the header to `fetch` and nothing else; for these two I read the source only.
- A custom `NetworkClient` must know this convention. Run E9: the client is called, and the image is downloaded and stored.

The connectivity check itself exists only on Android (`ConnectivityChecker.kt`, androidMain, 12-39). It needs the permission `ACCESS_NETWORK_STATE`; the library's manifest does not add it and the docs do not mention it, and without it the answer is always "online". On every other platform the answer is always "online". It runs also for disk hits, because the request object is built before the strategy is asked (84, 216): run E17 counts one check for each hit; on Android that is two calls to the system service.

### 4.5 Body handling

- The body goes to the file (or a memory buffer) completely before the decoder sees it. The clients stream into the file; no client passes bytes on as they arrive.
- No progress callback, no limit on the size, no comparison of the length with `Content-Length` (left to the HTTP library), no check that the bytes are an image before they are published in the cache.
- Request bodies are buffered in memory (`CallFactoryNetworkClient.kt:37-41`, `ktor3/utils.kt:48-52`).

### 4.6 Retries, timeouts, priorities, redirects

| Topic | Coil | From the HTTP library |
|---|---|---|
| Retry | none, except the second request for an empty body | OkHttp: connection failures, 408, 503 with `Retry-After: 0` |
| Timeout | none (`docs/image_pipeline.md:103-162` shows how to add one through extras) | OkHttp: 10 s for connect, read, write, no total. Ktor CIO: **15 s for the whole request**, 5 s for connect: a body that kept arriving for 20 s failed after 15.0 s (run K4) |
| Priority | none | OkHttp: first come, first served |
| Parallelism | none | OkHttp: 5 per host, but only until the headers arrive, because `await()` returns the response before the body is read: run N2. Ktor CIO: 100 per host (run K3: 12 bodies at once) |
| Connections | none | OkHttp reuses them. **Ktor CIO opens a new one for each image** unless the app turns on pipelining (Ktor 3.5.4 `Endpoint.kt:66-67, 111-116`): run K5, six loads one after the other used six connections; with Ktor's OkHttp engine it was one. With HTTPS that is one TLS handshake per image |
| Redirects | none | OkHttp: up to 20, removes `Authorization` when the host changes. Ktor: GET and HEAD, no HTTPS to HTTP, credentials removed on another authority |
| Redirects, httpengine | own policy: cross-origin redirects only if the request has no body and only harmless headers (`CrossOriginHttpEngineRedirectPolicy.kt:63-70`), else an `IOException` | — |
| `Range`, resume | none | — |

### 4.7 Headers, method, body

- Set per request with `httpHeaders`, `httpMethod`, `httpBody`. As a default for all requests only through `ImageLoader.Builder.extras`; a value on the request replaces it completely.
- Names are stored in lower case; several values per name are possible; `get` returns the last (`NetworkHeaders.kt:14-20`).
- Non-ASCII values are accepted (CHANGELOG 491).
- Method, headers and body are in **neither cache key** nor in the de-duplication key. Run E18: user B gets the image of user A.

### 4.8 Failures

- Any status outside 2xx and 304 gives `HttpException(response)`. The response body is closed by then, so an error page or JSON message cannot be read.
- The exception becomes `ErrorResult.throwable`. All other errors are the exceptions of the HTTP library, different for each client; there is no common type for "offline", "timeout", "cancelled by server", "not an image".

### 4.9 MIME type

`getMimeType` (247-253): the `Content-Type` header without parameters. If it is missing or starts with `text/plain`, the extension of the URL is looked up in a table of 134 extensions (`mimeTypes.kt:35-173`), then Android's `MimeTypeMap` (`mimeTypes.android.kt:5-7`; other platforms: null). No look at the bytes here; the decoders do that for GIF, WebP, HEIF and SVG on their own. The table has no entry for JPEG XL or JPEG 2000 still images.

### 4.10 The client modules compared

| | OkHttp | Ktor 3 / Ktor 2 | HttpEngine |
|---|---|---|---|
| Body to file | blocking `readAll` on the fetcher thread (`NetworkClient.kt:149-157`) | suspending channel; on JVM and Android copied straight into the file (`ktor3/utils.jvmCommon.kt:14-19`) | suspending reads with one 64 KB buffer, straight into the file |
| Cancel while waiting for headers | cancels the call | cancels | cancels |
| Cancel while the body arrives | **no effect until the body is complete**: run N1 | stops the transfer within about 30 ms: run K2 | cancels |
| Body can be read twice | second read gives 0 bytes | second read gives 0 bytes | second read throws (`HttpEngineUrlRequestCallback.kt:142-145`) |
| Request with `Authorization` redirected to another host (API to CDN) | follows, without the header | follows, without the header | **fails** with an `IOException` (`CrossOriginHttpEngineRedirectPolicy.kt:34-40`) |
| Timestamps for the age calculation | from OkHttp | from Ktor | own clock, without the time for the body |
| Cookies, proxy, TLS | from the client the app passes in | same | platform |

---

## 5. Limits of the design

Each limit: the code that causes it, where an app feels it, how much.

### 5.1 Freshness is "never" or "ask the server on each read"
**Cause.** `DefaultCacheStrategy.kt:12-19` always serves the file. The alternative has a lifetime of 0 without `max-age` or `Expires` (`CacheControlCacheStrategy.kt:244`). `ReadResult` is either a response *or* a request (`CacheStrategy.kt:28-64`), so "show the old image now and refresh it" cannot be expressed. No option sets a lifetime.
**Where.** A user replaces a profile photo behind a fixed URL: everybody else keeps the old one until eviction. A photo that gave 404 while the server was still processing the upload stays broken on that phone (run E6). After a switch to the other strategy, a server that sends only an `ETag` costs a round trip for each image that comes from disk (H1).
**How much.** High. This is the limit that shows *wrong* images, not slow ones.

### 5.2 One image for each key
**Cause.** The strong tier maps a key to one value (`StrongMemoryCache.kt:64, 99-100`), the size is not in the key, and the engine tests one candidate and gives up (`MemoryCacheService.kt:77-78`). It does not look into the weak tier when the strong candidate is rejected.
**Where.** `EXACT` requests at two sizes push each other out: run M1, ten alternating loads gave ten decodes although all results were still referenced and the cache was almost empty. With `INEXACT` (Compose, `ImageView`) the larger image wins after two decodes, and the list then draws the detail-size bitmap in each small cell, with no upper limit on the difference.
**How much.** High for `EXACT`, medium for UI use. The slower the decoder, the more it costs.

### 5.3 The identity of an image omits how it was decoded and for whom
**Cause.** Memory key: `MemoryCacheService.kt:46-67`. Disk key and de-duplication key: the URL (`NetworkFetcher.kt:61, 288-289`). None of the Android decode options adds a key extra (`imageRequests.android.kt:125-331`).
**Where.** (a) Two accounts on one device, `/me/avatar` with an `Authorization` header: the second user sees the first user's photo, with either strategy, although the response says `Vary: Authorization` and `private` (run E18). (b) Image endpoints that take a POST body: the first body wins. (c) A request with `premultipliedAlpha(false)`, `RGB_565` or a wide-gamut colour space gets the format that was cached first.
**How much.** Rare in most apps, but the result is a privacy fault or a wrong picture. Workaround today: set `memoryCacheKeyExtra` and `diskCacheKey` by hand on each request.

### 5.4 No single place to normalise a URL
**Cause.** A `Keyer` changes the memory key only; the disk key can be set only on the request (`NetworkFetcher.kt:288-289`). The whole URL is the key, with query and fragment (`UriKeyer`).
**Where.** Signed URLs (`?X-Amz-Signature=…&Expires=…`) are new on each API answer: the same image is downloaded again each time and fills the disk cache with copies. The app needs an interceptor that sets both keys.
**How much.** High for apps with signed URLs, else none.

### 5.5 A smaller copy in memory is not used as a preview
**Cause.** The placeholder lookup uses only the key that the caller passes (`RealImageLoader.kt:122-123`); a cached image that is too small is dropped without further use (`MemoryCacheService.kt:78`). It existed once and was removed in favour of the manual key (CHANGELOG 1057-1058).
**Where.** Grid to photo screen: the grid's bitmap is in memory, but the photo screen starts empty unless the developer carries the key through the navigation (`docs/recipes.md:28-52`).
**How much.** Medium, and very visible.

### 5.6 Nothing can be shown or measured before the last byte
**Cause.** Four types together. `NetworkClient.executeRequest` closes the response when the block returns (`NetworkClient.kt:17-22`). `Fetcher.fetch()` returns one finished `FetchResult`. The network fetcher returns after the commit (`NetworkFetcher.kt:108-121`). `ImageLoader.execute` returns one `ImageResult`.
**Where.** A 5 MB photo on a slow line: no progress, no preview, no partial JPEG, and a drop at 95 % starts again from zero. A URL that delivers 500 MB is written to disk completely, then deletes the rest of the cache (3.4).
**How much.** High for photo, chat and map apps.

### 5.7 Identical running loads are not shared
**Cause.** `EngineInterceptor.kt:66-83` looks at the memory cache once, then fetches and decodes; it knows nothing about work in progress and does not look again after the fetch. `ConcurrentRequestStrategy` works on `FetchResult` only (4.3) and is off by default.
**Where.** A chat with the same avatar in 15 visible rows on a cold start: 15 downloads and 15 decodes. With `DeDupe` still 15 decodes (run M2, with eight).
**How much.** High on a cold start.

### 5.8 Only network bytes are kept on disk
**Cause.** `NetworkFetcher` is the only user of `DiskCache`; the engine writes results to memory only (`EngineInterceptor.kt:83`).
**Where.** Blurred or cropped large photos, gallery thumbnails of 12 MP camera files, video frames and SVGs are computed again after each process start.
**How much.** Low with a fast platform decoder; medium to high with a decoder in pure Kotlin.

### 5.9 The disk cache is a black box
**Cause.** File names are hashes and the URL is stored nowhere (3.1); `DiskCache` has no listing; `maxSize` is a `val` (`DiskCache.kt:14-61`); all functions block without saying so.
**Where.** "Delete the images of this account", "delete what is older than 30 days", "how much does each host use" are not possible. `clear()` from a settings screen on the main thread deletes up to 25,000 files there.
**How much.** Low to medium.

### 5.10 No cache of its own on the web
**Cause.** `js/disk/utils.kt:5-6`; `DiskCache` is built on a synchronous `FileSystem`.
**Where.** In the browser the policies, strategies and de-duplication that common code configures do nothing or something else; the browser's HTTP cache decides. No images offline.
**How much.** Low for a normal site, high for an app that must work offline.

### 5.11 No control over the traffic
**Cause.** `NetworkRequest` has no priority, timeout or retry (`NetworkClient.kt:33-76`); the fetcher adds none.
**Where.** A fast scroll through a list: the visible images compete with downloads for rows that are gone, which with OkHttp are not even stopped (run N1). OkHttp's limit of 5 requests per host does not hold them back either (run N2: 12 at once). A single 503 shows the error image until the view is created again.
**How much.** High on slow networks.

### 5.12 "Network off" depends on the client
**Cause.** 4.4.
**Where.** A data-saver mode built with `networkCachePolicy(DISABLED)` works on Android with OkHttp and loads over the mobile network on iOS with Ktor's Darwin engine (4.4). On iOS and desktop the loader never knows that the device is offline, so with the Cache-Control strategy an expired image on disk is not shown offline.
**How much.** Medium.

### 5.13 Memory pressure
**Cause.** `nonAndroid/SystemCallbacks.kt:9-13`; `android/SystemCallbacks.kt:106-120`.
**Where.** iOS: up to 153.6 MB stay in place through a memory warning. Android: since API 34 the system does not deliver the `RUNNING_*` levels, so an app in the foreground gets no signal. From API 38 `RUNNING_LOW` and `RUNNING_CRITICAL` return with a new meaning for the app itself; `CRITICAL` means the limit is reached and the process may be killed, and the documentation asks to release as much as possible at once. Coil halves the cache for both. (Android reference for `ComponentCallbacks2`, read on 25 Dec 2026.)
**How much.** High on iOS, medium on Android.

### 5.14 The size of the memory cache does not follow the need
**Cause.** `contexts.*.kt` (1.2): a share of the heap or of physical memory.
**Where.** On the JVM 15 % of `-Xmx`, while the pixels are outside that heap: `-Xmx8g` allows 1.2 GB of bitmaps *in addition*. On Android 8 and later pixels are not on the Java heap either. `docs/image_loaders.md:77-81` itself recommends a fixed size for apps that show few images.
**How much.** Medium.

### 5.15 A problem with the disk cache is a failed image
**Cause.** `NetworkFetcher.kt:65` is outside the `try`; a write error is thrown (205-210); an unreadable or unwritable journal leads to `delete()`, whose error is thrown on purpose (`DiskLruCache.kt:194-202`).
**Where.** Disk full, a sandboxed or read-only environment, or a **second user account on a Linux machine**: `/tmp/coil3_disk_cache` belongs to the first user, so for the second user each network image of each Coil application fails, before any request is sent (runs E4 and U).
**How much.** Rare, but then nothing loads.

### 5.16 `ImageLoader.Builder.precision` has no effect on most requests
**Cause.** Android fills in the precision whenever the *request* has none, without looking at the loader's default (`RequestService.android.kt:86-88, 133-151`). The Compose painter does the same on every platform (`AsyncImagePainter.kt:295-298`). Only direct requests on non-Android platforms use the loader's value (`RequestService.nonAndroid.kt:29-33`).
**Where.** An app sets `INEXACT` for the whole loader to get more memory hits, and `execute()` with an explicit size still uses `EXACT` on Android.
**How much.** Low. It matters for parity: decide which behaviour is meant.

### 5.17 Little can be observed
**Cause.** 1.10: no event for hits, misses with their reason, bytes, revalidation, eviction or cache errors.
**Where.** "Why is this image loaded again?" can only be answered with the debug log.
**How much.** Low to medium.

---

## 6. Bugs, races, wasted work

### 6.1 Verified

"Run" = reproduced (section 10). "Code" = follows from the cited lines.

| # | What happens | Evidence | When it bites |
|---|---|---|---|
| 1 | **Failures and pages that are not images are kept without limit.** The default strategy stores 404, 405, 410, 414, 501, 300, 301 and any 2xx body; the body is stored before the status is checked; a decode failure does not remove the entry | Run E6, E7. `DefaultCacheStrategy.kt:34-48`, `NetworkFetcher.kt:89, 110-112`, `EngineInterceptor.kt:128-144` | Hotel Wi-Fi login page answers an image URL with 200 and HTML: the image is broken until eviction, also at home |
| 2 | **An empty body is published for good.** Entry removed (or its file deleted by the system) while a conditional request runs, then 304: only metadata is written, and commit creates an empty body file. Each later load gets 304 again and returns 0 bytes | Run E3. `DiskLruCache.kt:461-469`; the test `aggressiveClearingHandlesEdit` (`DiskLruCacheTest.kt:1027-1034`) expects that a missing file becomes an empty one | Cache-Control strategy and "clear cache" during loads |
| 3 | **An invalid date makes a URL unloadable.** `Expires: -1` without `max-age`, or any `Date` that does not match the one accepted format, throws on each read, before any request | Run E5, M9. `CacheControlCacheStrategy.kt:82-107`; format in `cc/utils.kt:95-148`. RFC 9110 §5.6.7 requires three formats, two of them throw | `Expires: -1` is a common way to say "do not cache" |
| 4 | An unterminated quote in `Cache-Control` throws `StringIndexOutOfBoundsException` on the first load | Run H14. `CacheControl.kt:107-113` | rare |
| 5 | Only the first `Cache-Control` line is read, so `no-store` or `no-cache` in a second line is ignored | Run E19, H16. `CacheControl.kt:72-73` | a proxy or CDN that adds its own line |
| 6 | **Offline or "network off" is only a header**; other clients than OkHttp send the request | Run K1 (Ktor CIO: request sent, image loaded), E9 (custom client), J4 (OkHttp: 504, no request) | Ktor with CIO, Darwin or js |
| 7 | **One entry larger than the cache empties the cache** | Run E2. `DiskLruCache.kt:507-509, 607-623`. The memory tier guards against this (`StrongMemoryCache.kt:99-107`), the disk tier does not | a 12 MB photo with the 10 MB limit of item 8 |
| 8 | **On the JVM the first launch gets a 10 MB disk cache**, because `File.freeSpace` of a missing directory is 0 | Run E1. `fileSystems.jvm.kt:6-8`. The same fault was fixed for Android in 2.3.0 (CHANGELOG 473) | each first start, and after each cleaning of `/tmp` |
| 9 | **A disk cache that cannot be opened or written fails every network image** | Run E4, U. `NetworkFetcher.kt:65, 205-210`, `DiskLruCache.kt:194-202` | 5.15 |
| 10 | **One failed journal write turns storing off** until 2000 further operations or a restart | Run J1: 0 of 500 stored, works again after 2000 hits. `DiskLruCache.kt:425-427, 359, 515` | short "disk full" |
| 11 | **Cancelled OkHttp downloads continue**: cancellation is connected only until the headers arrive, then the thread is blocked in `readAll` | Run N1: cancelled after 326 ms and 1.5 MB, the server still sent all 10 MB. `calls.kt:28-51`, `NetworkClient.kt:149-157` | fast scrolling on a slow network. One good side: the image is in the cache afterwards |
| 12 | Two requests that revalidate the same expired image: one of them downloads the full body, because the editor is refused while the other holds a snapshot. The same with `READ_ONLY` disk policy | Run J2, E11. `DiskLruCache.kt:402-404`, `NetworkFetcher.kt:179-182, 136-146` | several views with one image |
| 13 | `clear()` or `remove()` during a download: the commit yields nothing, the used-up body is read again (0 bytes), and a second full download follows. With a body that can be read once, as in httpengine, the load fails with `IllegalStateException` | Run E10 (the read-once body was imitated). `NetworkFetcher.kt:203-204, 124, 136-146`, `HttpEngineUrlRequestCallback.kt:142-145` | "clear cache" during loads |
| 14 | A corrupt journal leaves phantom entries: `size` becomes negative, so the cache may grow above its limit, and entries that were `DIRTY` cannot be written until restart | Run E13. `DiskLruCache.kt:184-205`: `lruEntries` is not cleared | rare |
| 15 | Metadata with a wrong number or header line throws instead of counting as a miss, on each load | Run E15. `NetworkFetcher.kt:255-264` catches `IOException` only; `NumberFormatException` and `IllegalArgumentException` pass (`CacheNetworkResponse.kt:20-35`, `net/internal/utils.kt:9-13`) | after 3.7 or power loss |
| 16 | A crash while an existing entry is rewritten deletes the old good copy | Run M4. `DiskLruCache.kt:308-314` | app killed during a refresh |
| 17 | Files without a journal are never deleted and not counted | Run M6. `DiskLruCache.kt:204` | the system or a cleaner deletes single files |
| 18 | A cached 404 that is confirmed with 304 is stored as status 304 and then passes as a success; the decoder gets the error page | Run E16. `DefaultCacheStrategy.kt:27-32`, `NetworkFetcher.kt:155-162` | Cache-Control strategy, rare |
| 19 | `shutdown()` of one loader empties the memory cache of a loader that shares it, and creates the cache if it was never used | Run J3. `RealImageLoader.kt:167-172`, `ImageLoader.kt:106-116` | temporary loaders made with `newBuilder()` |
| 20 | An explicit `memoryCacheKey` with a transformation that makes the image smaller than requested never hits. The generated key was repaired for this case by adding the size (CHANGELOG 1212) | Code. `MemoryCacheService.kt:46-49, 60-63` | crop with a custom key |
| 21 | `HTTPS://…` is refused ("Unable to create a fetcher"); schemes are case-insensitive (RFC 3986 §3.1). `#fragment` is part of both keys | Run M8. `Uri.kt:289, 324`, `NetworkFetcher.kt:335-337` | rare |
| 22 | `catch (e: Exception)` misses `OutOfMemoryError`: editor and snapshot stay open, and the key is locked until restart | Code. `NetworkFetcher.kt:149, 205` | very large bodies in memory |
| 23 | If the rename of the second file fails, new metadata stays with the old body and is marked `CLEAN` | Code. `DiskLruCache.kt:461-505` | very rare |
| 24 | Eviction of an entry that is being read frees nothing, does not lower `size`, and the loop goes on to the next entries, so more is deleted than needed | Code. `DiskLruCache.kt:549-552, 607-623` | small caches |

### 6.2 Wasted work

| Work | Evidence |
|---|---|
| A journal write and flush for each disk **read** | E17, `DiskLruCache.kt:374-381` |
| The decoder reads from disk what was in memory a moment ago; the metadata is written, then opened and parsed again | E17, `NetworkFetcher.kt:110-121` |
| Request object, header copy and connectivity check for each disk hit, although the default strategy ignores them | E17, `NetworkFetcher.kt:84`, `DefaultCacheStrategy.kt:12-19` |
| All file operations of all requests wait for one lock | 3.5 |
| N identical loads: N downloads and N decodes; with DeDupe still N decodes | M2 |
| A load that waited behind other work does not look into the memory cache again before it decodes | `EngineInterceptor.kt:75-83` |
| `TRIM_MEMORY_BACKGROUND` clears the weak tier too. This frees no pixels, since the images live as long as their users, but the images on screen and on the back stack must be decoded again | `android/SystemCallbacks.kt:115`, `RealMemoryCache.kt:73-76`; run E14 |
| An image found in the weak tier is not moved back into the strong tier | M7 |
| Weak tier: two images of equal size are both kept, since only the identical object is replaced; collected ones stay until the next cleaning | `WeakMemoryCache.kt:79-90` |
| Results of size-dependent transformations are stored per exact size, so each step of a window resize adds an entry | `MemoryCacheService.kt:60-63, 112-124` |

### 6.3 Suspected, not verified

- **Power loss.** No `fsync`, no length check at read time (`DiskLruCache.kt:840-850`). An entry marked `CLEAN` could be short or empty. Needs a test on a real device.
- **iOS and the temp directory.** The default cache is in `NSTemporaryDirectory`-style `$TMPDIR`, which the system may empty more eagerly than `Library/Caches`. I did not check Apple's rules or the behaviour.
- **Old bytes behind new ones.** On JVM and Android the Ktor module opens the target with `RandomAccessFile(…, "rw")`, which does not truncate (`ktor3/utils.jvmCommon.kt:14-19`). A longer `.1.tmp` left by a crash *and* a lost journal would leave a tail of old bytes. Most decoders ignore trailing bytes.
- **Cost on Android** of two connectivity calls and one flush per disk hit. Counted, not timed.
- **Memory pressure on iOS**: that keeping up to 153.6 MB leads to kills is plausible, not measured.
- **Web with a changed disk policy.** `diskCachePolicy(DISABLED)` or `WRITE_ONLY` adds a `Cache-Control` request header (`NetworkFetcher.kt:221-225`). It is not on the CORS safelist, so an image from another origin then needs a preflight, which many image servers do not answer. This follows from the Fetch standard; I did not run it in a browser.

---

## 7. What Coil gets right, and a rewrite could break

| Trap | How Coil handles it | Shown by |
|---|---|---|
| **A memory hit must be delivered at once on the main thread**, or lists flicker | lookup before any dispatcher change | `EngineInterceptor.kt:65-72`; it was lost in 0.12.0 and restored in 0.13.0 (CHANGELOG 1054, 1004-1007) |
| Rounding when scaling down | one pixel of tolerance in the size test | `MemoryCacheService.kt:174-177`; CHANGELOG 1219, 862; `MemoryCacheServiceTest` |
| `maxBitmapSize` | the size test uses the limited size, otherwise very large requests never hit | `MemoryCacheService.kt:133-145`; CHANGELOG 223 |
| A transformation changes the size | the requested size is part of the key | CHANGELOG 1212 |
| One undefined dimension | treated as `FIT` | `MemoryCacheService.kt:151-157` |
| An image larger than the memory cache | goes to the weak tier, does not empty the cache | `StrongMemoryCache.kt:99-107`, `StrongMemoryCacheTest` |
| `remove` must clear both tiers | no short circuit | `RealMemoryCache.kt:62-67`, "There is a regression test for this" |
| Smaller weak images of the same key must survive | list sorted by size | CHANGELOG 12, `WeakMemoryCacheTest` |
| Mass eviction must not make weak cleaning quadratic | next scan after `cache.size` operations | `WeakMemoryCache.kt:137-139` |
| Mutable or animated images must not be shared | `shareable`; removed on get | CHANGELOG 284 |
| Hardware bitmaps for a software canvas; view not attached yet | acceptance test per request | `RequestService.android.kt:201-237`; CHANGELOG 1279, 1241 |
| Night mode and resources | part of the key | CHANGELOG 1359 |
| No bitmap pool | dropped on purpose: error-prone, has its own overhead, prevents immutable bitmaps, and helps less on newer Android versions | CHANGELOG 831-836 |
| Trim callbacks | weak reference to the loader; registered off the main thread after full initialisation; an unused cache is not created; survives a race with shutdown | `android/SystemCallbacks.kt:42, 113`; CHANGELOG 488, 600; `SystemCallbacksTest` |
| App with a foreground service gets no `UI_HIDDEN` | also observes the process lifecycle | `android/SystemCallbacks.kt:67-88` |
| The app changed `maxSize` while in the background | the old value is not restored | `android/SystemCallbacks.kt:149-163`, `SystemCallbacksTest` |
| Creating caches and HTTP clients is slow | all lazy, never on the main thread at build time | `OkHttpAndroidTest`, `NetworkFetcher.kt:313-316` |
| Network on the main thread | refused at once instead of blocking for ever | CHANGELOG 944-945 |
| Two cache instances on one directory | one shared default instance per process | `nonJs/disk/utils.kt:12-18`, `ImageLoader.kt:150-171` |
| A reader has the file open while it is evicted, removed or replaced | deletion waits for the last reader (needed on Windows, where open files cannot be deleted) | `DiskLruCache.kt:536-552, 687-697`; zombie tests `DiskLruCacheTest.kt:1501-1625` |
| Between closing the reader and opening the writer, and between commit and read | atomic pairs | `DiskLruCache.kt:699-704, 748-753` |
| The process dies during a write | `DIRTY` line is flushed before files are created | `DiskLruCache.kt:416-423` |
| Truncated journal, crash during a journal rewrite | rewrite; backup file | `DiskLruCache.kt:173-181, 243-245`; `DiskLruCacheTest.kt:400-424, 893-910` |
| Files or the directory are deleted from outside | treated as a miss, removed from the index, directory is created again | `DiskLruCache.kt:159-165, 840-850`; CHANGELOG 236; `DiskLruCacheTest.kt:948-1046` |
| Trim loop with entries that cannot be deleted | ends when only zombies are left (was an endless loop) | `DiskLruCache.kt:614-623`; `DiskLruCacheTest.kt:1054` |
| Trimming or rewriting fails | no new entries until it works, then recovery | `DiskLruCache.kt:406-414, 650-669`; `DiskLruCacheTest.kt:1250-1435` |
| Reserved space on Android | uses available, not free, bytes | CHANGELOG 14; `DiskCacheAndroidTest` |
| OkHttp's own cache breaks when a thread is interrupted while writing | own disk cache | CHANGELOG 619-621 |
| Entries that the app wrote by hand | empty metadata means "always valid" | `NetworkFetcher.kt:71-79`; `CacheControlCacheStrategyTest.kt:49` |
| Non-ASCII header values, also after a 304 | written and read as UTF-8 without validation | CHANGELOG 491, 438 |
| 304 | stored headers are updated, not replaced | CHANGELOG 593 |
| Expired cached 404 | the strategy decides before the failure is thrown | `NetworkFetcher.kt:86-89`; CHANGELOG 67 |
| Second request for the same URL while the first writes | keeps working from memory | CHANGELOG 1013 |
| Chunked response, unknown length | no second request | CHANGELOG 323 |
| Coroutine cancelled between "response arrived" and "resumed" | the response is closed | `calls.kt:44-46`; CHANGELOG 118 |
| Waiter of a shared request is cancelled | the others go on | CHANGELOG 35, `ConcurrentRequestStrategyTest` |
| Truncated body | an error, not a short image (httpengine test) | `HttpEngineNetworkClientTest.kt:216-243` |
| Redirect to another host | credentials are not sent there | `CrossOriginHttpEngineRedirectPolicy.kt:63-70` |
| `Content-Type: text/plain` from simple file servers; parameters after `;` | guess from the extension; cut | `NetworkFetcher.kt:241-253`; CHANGELOG 1077 |
| `Expires: 0`; clock difference in the age; parsing of headers that are not needed | handled | CHANGELOG 213, 243, 160 |
| ProGuard/R8 and AtomicFU | shrinker rule shipped with the library | CHANGELOG 15 |
| Why was the cached image not used? | log line for each reason | `MemoryCacheService.kt:92-95, 117-121, 183-187, 193-197` |

---

## 8. What a better design would do

Names are placeholders. Numbers marked "start value" are my proposals; they are not derived from a measurement and need tuning.

### 8.1 One immutable byte array for each source; the disk write follows behind

```kotlin
class EncodedImage(
    val bytes: ByteArray,        // never changed after creation
    val format: ImageFormat,     // from the first bytes, not from Content-Type
    val meta: SourceMeta,        // URL, partition, status, validators, times
    val origin: DataSource,
)
```

Order of work: headers arrive, allocate from `Content-Length`; receive with progress; check length and first bytes; give the array to every waiter; start decoding; write to disk in the loader's scope, not in the request's scope.

- **Why it fits here.** ImageKodec takes the complete file as a `ByteArray` (`yuroyami/imagekodec/README.md:198`), so the array must exist anyway. Coil's order would write the file and then read it back into an array. The array is immutable, so it can be shared, which `FetchResult` cannot (4.3).
- **Removes** 6.1 item 1 (check before storing) and item 13 (the bytes are still there when the store refuses them), and the read-back of 6.2.
- **The length check becomes essential.** ImageKodec decodes a truncated JPEG without an error; the missing blocks are gray or soft (`docs/decoding.md:32-36` there). A decode failure therefore does not reveal a broken download or a damaged file. Check `Content-Length` when there is no `Content-Encoding`; without a length, check the end marker of the format.
- **Cost.** The encoded bytes are on the heap during the download, not only during the decode. Needs a byte budget for all running downloads, and a temporary file above a size limit (start value 8 MB).
- **Can go wrong.** A false or missing `Content-Length` (grow the buffer, enforce the maximum); many large files at once (that is what the budget is for).

### 8.2 Shared running work ("flights") for bytes and for pixels

```kotlin
internal class Flights<K : Any, V : Any>(private val loaderScope: CoroutineScope) {
    suspend fun join(key: K, waiter: Waiter, start: suspend FlightScope.() -> V): V
}
class Waiter(val priority: StateFlow<Priority>, val onProgress: ((Progress) -> Unit)?)
```

Two instances: `SourceKey -> EncodedImage` and `VariantKey -> Image`. Rules:

1. The work runs in the loader's scope, never in the first caller's scope.
2. The result is given to all waiters. An error too; a caller that comes later starts again. That avoids Coil's serial retries (E8).
3. When the last waiter leaves, cancel after a short delay (start value 300 ms), or finish if most bytes are there.
4. The priority is the highest among the waiters and can change while the work is queued.
5. A flight looks into the memory cache once more when it starts.

- **Removes** 5.7 and 6.1 item 12; needs no disk cache, so it also works on the web.
- **Cost.** One small, difficult class with many tests. Coil's simpler version already had a fault here: all requests for a key hung when one waiter was cancelled (CHANGELOG 35).
- **Can go wrong.** A fetcher that loads through the same loader and the same key waits for itself: detect it with a coroutine context element. Everything that changes the bytes must be in the key. The first caller's event listener and trace context do not follow into the flight.

### 8.3 Keys that say what the image is and for whom

```kotlin
class SourceKey(val id: String, val partition: String = "")
class PixelKey(val source: SourceKey, val recipe: String)   // frame, colour, alpha, orientation, transformations, decoder

interface KeyPolicy {
    fun sourceId(request: NetworkRequest): String    // default: URL without fragment; method and body hash if not GET
    fun partition(request: NetworkRequest): String   // default: hash of Authorization and Cookie, else ""
}
fun KeyPolicy.ignoringQuery(vararg names: String): KeyPolicy   // signed URLs
```

One policy for memory, disk and flights. Decode options add themselves to `recipe`, so nobody has to remember it. Explicit `memoryCacheKey`, `diskCacheKey` and extras stay for parity.

- **Removes** 5.3, 5.4, 6.1 items 20 and 21; gives "clear everything of this account".
- **Cost.** Longer keys. Coil users with their own keys must learn the difference.
- **Can go wrong.** *Tokens that change every hour* create a new partition each time: everything is loaded again. The answer is an explicit `cachePartition(userId)` plus a debug message; the default should stay on the safe side, because the alternative shows one user's picture to another. *Apps that send `Authorization` for public images* need "this host is public". *Ignoring too many query parameters* merges different images, so it must be opt-in.

### 8.4 A memory cache that knows variants

```kotlin
interface MemoryCache {
    val size: Long
    var maxSize: Long
    fun find(key: PixelKey, wanted: Wanted): MemoryResult    // no suspension, no I/O, any thread
    fun put(key: PixelKey, image: Image, isFullSize: Boolean)
    fun variants(key: PixelKey): List<VariantInfo>
    fun remove(key: PixelKey): Boolean
    fun clear(partition: String? = null)
    fun trimToSize(bytes: Long)
}
sealed interface MemoryResult {
    class Ready(val image: Image) : MemoryResult
    class Preview(val image: Image) : MemoryResult           // same picture, wrong size: show it while loading
    data object None : MemoryResult
}
```

Rules: accept a variant that is at least as large as wanted (minus one pixel) and at most twice as large per side (start value), or that is the full source; `EXACT` keeps Coil's meaning. Otherwise return the nearest variant as a preview. If a larger variant with readable pixels exists, scale it down instead of decoding. Least recently used per *variant*, one byte limit for all, at most three strong variants per key, and a new variant that differs by less than 10 % replaces the old one, which handles window resizing. Search all weak variants as well, and move a hit back into the strong tier if it fits.

- **Removes** 5.2, 5.5, and the last four rows of 6.2.
- **Cost.** Several copies of one picture. For a 100 px grid cell and a 1080 px detail view that is 40 KB beside 4.7 MB, so under 1 %. With many similar sizes it would be more, hence the limits.
- **Can go wrong.** Hardware bitmaps cannot be scaled in memory cheaply. A transformation that crops to the requested size gives a different picture at another size, so transformations need a flag "independent of size", with "no" as the default; only then may a variant serve as a preview. Whether hit rates rise with a small cache should be checked with recorded traces.

### 8.5 The disk store

```kotlin
interface ByteStore {
    suspend fun read(key: StoreKey): StoredImage?                 // null for missing or damaged; does not throw
    suspend fun write(key: StoreKey, meta: SourceMeta, bytes: ByteArray)
    suspend fun updateMeta(key: StoreKey, meta: SourceMeta)       // after a 304; never touches the body
    suspend fun remove(key: StoreKey)
    suspend fun removeAll(where: (EntryInfo) -> Boolean)          // host, partition, age
    fun entries(): Flow<EntryInfo>
    val state: StateFlow<StoreState>                              // Open, Unavailable(cause), Closed
}
```

| Rule | Answers |
|---|---|
| One file for each entry: body first, then a trailer with URL, partition, headers, times, body length and checksum. Published with one rename | mixed metadata and body (M5, 6.1 item 23); one open per hit instead of two opens and three `stat`. Body first, so that platform decoders that take a path can still use the file |
| Each file describes itself; a missing or damaged journal is rebuilt from the directory listing | "corrupt, so delete all"; orphans (6.1 items 14, 17) |
| Length and checksum are tested on read. A mismatch, or a decode error, removes the entry and loads it from the network once | 6.1 items 1, 2, 15; power loss (6.3). Needed all the more because a damaged JPEG decodes |
| Reads do not write. Access times are collected and appended together, at the latest when the app goes to the background | one write per read (E17). A crash loses some order, no data |
| Index under a short lock; file operations outside it, ordered per key | one lock for all I/O (3.5) |
| The old version stays readable until the new one is published | M3, M4 |
| An error never fails a load: state `Unavailable`, an event, a new attempt later | 6.1 items 9, 10 |
| Limit for one entry, start value 1/8 of the maximum. Read the free space after the directory was created | 6.1 items 7, 8 |
| One instance per canonical path in a process; a lock file between processes; the second process uses its own subdirectory | 3.7 |
| Index in primitive arrays: 32-byte hash, size, time | 1.14 KB per entry; my estimate for the replacement is below 100 bytes |
| Everything `suspend`, nothing based on `FileSystem` in the interface | web (5.10), blocking calls (5.9) |

Default directory, always with the identity of the app:

| Platform | Directory |
|---|---|
| Android | `context.cacheDir/<library>`; per process if the app has several |
| iOS, tvOS, macOS | `Library/Caches/<bundle id>/<library>` |
| Linux | `$XDG_CACHE_HOME` or `~/.cache`, then `<app>/<library>` |
| Windows | `%LOCALAPPDATA%\<app>\<library>` |
| JVM | the application name cannot be found out reliably, so it is a parameter; without it a private temporary directory and a warning |

- **Cost.** A new format with its own tests; section 7 is the test list. No journal compatible with Coil, so users who migrate start with an empty cache.
- **Can go wrong.** Some decoders may dislike the trailer after the body (test MP4, HEIF, GIF with the platform decoders). On Windows a rename over an open file fails, so read the file completely and close it at once. File locks behave differently on network drives. The checksum costs one pass over the bytes; measure it on JS and native.

### 8.6 Freshness: show at once, correct in the background

```kotlin
sealed interface CacheRule {
    data object Http : CacheRule                          // RFC 9111, private cache
    data class AtLeast(val time: Duration) : CacheRule    // as Http, but fresh for at least this long
    data class Fixed(val time: Duration) : CacheRule      // ignore the headers
    data object Forever : CacheRule                       // what Coil does today
}
enum class WhenStale { ShowThenRefresh, RefreshFirst }
enum class AfterRefresh { ShowOnNextLoad, ReplaceNow }
```

Set per host or per request. My proposal for the default: `Http` with heuristic freshness, `ShowThenRefresh`, at most one refresh per URL in a few minutes, `ShowOnNextLoad`. The image appears as fast as with Coil's default and works offline, and unlike Coil's default it becomes correct.

Details that Coil gets wrong and that need tests:

- Store only complete `GET` answers with status 200 that begin like an image. Remember 404 and 410 in memory only, for about a minute.
- A 304 updates the stored headers but not `Content-Length`, and not the status (RFC 9111 §3.2, 6.1 item 18).
- All three date formats; any other date means "expired"; the header parser never throws (6.1 items 3, 4).
- Join repeated header lines (item 5).
- `Vary`: keep the request values it names; a difference is a miss; `*` always revalidates.
- On 5xx, timeout or no network, use the stored copy and mark it as stale, unless `must-revalidate` or `no-cache` forbids it.
- "Refresh" sends a conditional request, not a full download (H6, H7).

- **Removes** 5.1. It needs a result type that can deliver more than one image (the engine's slice).
- **Cost.** Background requests that Coil does not send. Against a server without validators each refresh is a full download, so the interval matters, and metered networks need a switch.
- **Can go wrong.** Replacing an image while the user looks at it is unpleasant, hence `ShowOnNextLoad`. Teams that rely on "never asks again" need `Forever` as one line in the migration guide.

### 8.7 Web

Use a small client of our own on `fetch`, since Ktor's js engine offers no `cache` option.

| Wanted | `cache` mode |
|---|---|
| normal | `default` |
| refresh | `no-cache`: the browser revalidates by itself, also across origins |
| prefer stored | `force-cache` |
| network off | do not call `fetch` at all; `only-if-cached` throws a `TypeError` unless the request is same-origin (Fetch standard) |

Do not add request headers for caching by hand: `Cache-Control` and `If-None-Match` both cause a CORS preflight, and a conditional header also turns the browser cache off for that request. `ETag`, `Date`, `Age` and `Vary` cannot be read across origins unless the server exposes them, so an RFC 9111 cache of our own would be blind there. An own store (Cache API or IndexedDB) is useful for offline use only and should be opt-in, because it holds the bytes twice.

- **Cost.** One more client to maintain, on js and wasmJs. In return: progress through `ReadableStream` and real cancellation through `AbortController`.

### 8.8 The network contract

```kotlin
interface HttpTransport {
    /** Calls [use] when the headers are there. Leaving [use] or cancelling ends the transfer. */
    suspend fun <T> execute(request: NetworkRequest, use: suspend (HttpResponse) -> T): T
}
interface HttpResponse {
    val status: Int
    val headers: NetworkHeaders
    val finalUrl: String
    suspend fun read(into: ByteArray, offset: Int, count: Int): Int   // -1 at the end; can be cancelled
}
```

Keep Coil's block shape (Ktor needs it), but let the pipeline pull the bytes. Then progress, limits, previews and timeouts exist once, for all clients.

| Rule | Answers |
|---|---|
| Network off, or known to be offline, is decided before the transport is called, with a typed error. The offline state comes from callbacks (Android `NetworkCallback`, Apple `NWPathMonitor`), not from a call per request | 5.12, E9, E17 |
| Cancelling closes the transfer at any time; the OkHttp adapter calls `Call.cancel()` during the body too | N1 |
| Own queue: visible before nearby before background, newest first within a level; limits per host (start value 6) and in total, counted until the body is complete | 5.11, N2 |
| Connect timeout and *idle* timeout (start values 15 s and 20 s), no total timeout; switch off the 15 s total of Ktor CIO | 4.6, K4 |
| Recommend one engine for each platform that keeps connections open, and test that; not CIO for HTTPS | K5 |
| Retry `GET` on connection errors, 408, 429, 502-504: twice, with growing pauses and `Retry-After`, only while somebody waits. Try failed visible images again when the network returns | 5.11 |
| Maximum number of bytes, checked against the declared and the received length | 5.6 |
| Resume with `Range` and `If-Range`, only with a strong validator | 5.6 |
| Errors: `Http(status, headers, first bytes)`, `Offline`, `NetworkDisabled`, `Timeout(phase)`, `NotAnImage(contentType, first bytes)`, `TooLarge`, `Truncated(expected, received)` | 4.8 |

- **Cost.** Our queue sits in front of the library's queue; OkHttp's limit of five per host must be raised or respected. One copy through an array instead of a direct transfer to the file, which the design needs anyway.
- **Can go wrong.** Retries add load to a server in trouble, so the number is small and limited per host. "Newest first" can starve old requests: let the priority rise with age. Servers with a faulty `Range` implementation: verify `Content-Range` and restart otherwise.

### 8.9 Previews during the download

ImageKodec has no incremental decoder. What works today: decode the received prefix of a JPEG again at 1/8 or 1/4 size at two or three points, only if the download is expected to take longer than about 700 ms (start value). Progressive files give a full soft picture, baseline files an upper part and gray below.

- **Cost.** CPU time for each preview; the decoder benchmarks decide whether it is acceptable on phones. An incremental entry point in ImageKodec would be the proper solution.
- Cheaper previews come first: a variant from memory (8.4), then the thumbnail embedded in the EXIF block near the start of most camera files (`ImageKodec.decodeThumbnail`, `ImageKodec.kt:209`).

### 8.10 A second disk tier for finished images

Key: `PixelKey`, size, and the validator of the source (`ETag`, or length and modification time for local files). Decide at run time instead of by rule: store a result if decoding and transforming took longer than, say, 30 ms and the result is much smaller than the source.

- **Removes** 5.8. It is worth more with a decoder in pure Kotlin than it would be for Coil, and it also serves local files and content providers, which have no disk cache today.
- **Cost.** Encoding time, disk space with its own limit, a further state to test.
- **Can go wrong.** Stale results: remove them together with their source. I would decide on this only after the decoder benchmark, and keep it out of the first version if fast paths such as reduced JPEG decoding are quick enough.

### 8.11 Memory budget and pressure

- **Size.** A number of screens (start value 5 x pixels x 4 bytes; about 52 MB for 1080 x 2400), limited by the memory class on Android and the physical memory on Apple. Never a share of `-Xmx`.
- **One budget for everything large:** cached pixels, encoded bytes in flight, and the pixels that are being decoded. ImageKodec decodes into an `IntArray` on the heap, so a 12 MP photo needs 48 MB at once; Coil's limit of four parallel decodes (`BitmapFactoryDecoder.kt:209`) would mean 192 MB there. Limit parallel decodes by bytes, not by count.
- **Pressure.**

| Platform | Signal | Action |
|---|---|---|
| Android | `UI_HIDDEN`, process stop | shrink if configured, as Coil |
| | `BACKGROUND` | clear strong references, **keep the weak ones** |
| | `RUNNING_LOW` | half |
| | `RUNNING_CRITICAL` (own limit reached, API 38+) | clear strong references, stop prefetching, one decode at a time |
| iOS, tvOS | memory warning; entering the background | clear strong references; shrink if configured |
| macOS | memory pressure dispatch source | half, or clear |
| Web | page hidden | shrink if configured |
| JVM, Linux | no reliable signal | rely on the fixed budget |

- **Cost.** Little code for each platform. **Can go wrong:** reacting too often causes decoding in a loop; allow one reaction per few seconds.

### 8.12 Observability

Counters (`hits`, `previews`, misses by reason, bytes from network, bytes saved by 304, evictions, store errors) and a trace on each result: "memory: has 100x100, wanted 400x400; disk: fresh; decode 12 ms". Builds on Coil's log lines (section 7, last row). **Cost:** nothing on a memory hit unless a listener is installed.

### 8.13 What I would not change

- The memory lookup on the caller's thread before any dispatcher change.
- Pluggable HTTP clients, created lazily; the four cache policies; public access to both caches; hand-written entries.
- No bitmap pool.
- Deletion that waits for readers, and all other rows of section 7.

### 8.14 Order, and decisions that are needed

Order by value and by dependency: keys (8.3), disk store (8.5), byte array and flights (8.1, 8.2), variants (8.4), freshness (8.6), network rules (8.8), pressure (8.11), web client (8.7), previews (8.9), finished images (8.10).

Decisions for you:

1. Default freshness: "show, then refresh" as proposed, or Coil's "for ever".
2. Default partition by `Authorization`: safe but costly with changing tokens, or a warning only.
3. JVM desktop: is an application name mandatory?
4. Own store on the web in the first version, or later?
5. Second disk tier: after the benchmark.
6. Which HTTP engine we recommend for desktop and Linux. Ktor CIO works everywhere, but opens a connection for each image and stops after 15 s (K4, K5).

---

## 9. What I could not establish

- **Times.** I counted operations and calls; I did not measure latency on a phone, because the machine was reserved for benchmarks and there was no device. The cost of the journal write per read, of the connectivity calls and of the global lock is therefore known in kind, not in milliseconds.
- **Behaviour after power loss**, on any file system.
- **iOS**: when the system empties `$TMPDIR`, and how often memory warnings end in a kill with the default cache size.
- **Browsers**: everything about the web is from the Fetch standard and from the Ktor source, not from a run.
- **Ktor on Apple platforms** (Darwin engine): read, not run.
- **HttpEngine** needs an Android device. Its behaviour is from the source and its tests.
- **Default timeouts of the Ktor engines other than CIO** (Darwin, Android, OkHttp, js).
- **How often** the rare races of 6.1 occur in the field. The issue tracker is another agent's slice.
- **Hit rates** of the variant cache (8.4) compared with Coil's. This needs traces of real scrolling.

---

## 10. How the runs were done

Released jars from Maven Central: coil-core-jvm, coil-network-core-jvm, coil-network-cache-control-jvm and coil-network-okhttp-jvm 3.7.0, OkHttp 4.12.1, Okio 3.18.2, coroutines 1.11.0, kotlinx-datetime 0.7.1, on JDK 21 (Linux). I compared the released sources of the first three with the checkout: in the files concerned they differ only in `LruCache.trimToSize`, the interval of the weak cleaning, some annotations, and the closing of a snapshot when the strategy refuses to store (`NetworkFetcher.kt:185-189`). None of these changes a result below.

The network client is a small stub unless OkHttp is named; the images are `ColorImage`s from a stub decoder; an empty class stands in for Skia's `Bitmap`. For Ktor: coil-network-ktor3-jvm 3.7.0 with Ktor 3.4.1, because most of its jars were already on this machine. The 3.5.4 source of the CIO engine shows the same rules (15,000 ms for a request, one connection for each request, no handling of `only-if-cached`). The programs ran on one core at the lowest priority. Sources: `checks/cache-network/`.

| Run | Set-up | Result |
|---|---|---|
| E1 | maximum size, directory missing / existing | 10,485,760 / 262,144,000 bytes |
| E2 | limit 1000 bytes, ten entries of 80, then one of 2000 | 0 of 10 entries left, the large one gone too |
| E3 | Cache-Control strategy; entry removed during the conditional request; server answers 304 | loads 2, 3 and 4 return an empty body, each with one call |
| E4 | cache directory that cannot be created | `IOException`, 0 network calls |
| E5 | `Cache-Control: no-cache`, `Expires: -1` | first load works; each later one throws `DateTimeFormatException`, no call |
| E6 | 404 with `no-store`, then the server recovers | `HttpException: HTTP 404` three times, 1 call |
| E7 | HTML with status 200 and `no-store`, then the real image | the HTML comes from disk, 1 call |
| E8 | six equal requests with DeDupe, 250 ms per call | with disk cache: 1 call, 262 ms. Without: 6 calls, 506 ms. Failing host: 6 calls in sequence, 1505 ms |
| E9 | `networkCachePolicy(DISABLED)`, stub client | client called with `only-if-cached, max-stale=2147483647`; image downloaded and stored |
| E10 | `clear()` while the body is written | 2 calls; with a read-once body `IllegalStateException` |
| E11 | `READ_ONLY` disk policy and 304 | a further unconditional request, full download |
| E12 | open a cache with 5,000 / 12,500 entries | 5.6 / 14.0 MB of heap, about 1,140 bytes per entry |
| E13 | journal with one `CLEAN`, one `DIRTY` and one bad line | `size` 0, then -5100; the `DIRTY` key gets no editor |
| E14 | memory cache: 400 px then 100 px under one key; trim; clear | strong tier returns 100 px; after `trimToSize(0)` 400 px from the weak tier; after `clear()` null, though both images are alive |
| E15 | metadata file with text instead of numbers | `NumberFormatException`, 0 calls |
| E16 | cached 404, then 304 | second load succeeds with the error page as image |
| E17 | counting file system | hit: 3 `stat`, 1 journal append, 2 opens, 1 connectivity check. Miss and store: 23 operations |
| E18 | same URL, `Authorization` A then B, `Vary: Authorization`, `private` | B gets A's body from disk, with both strategies |
| E19 | two `Cache-Control` lines, the second `no-store` | stored |
| M1 | full image loader, ten loads alternating 100 px and 200 px, all results kept | `EXACT`: 10 decodes. `INEXACT`: 2 |
| M2 | eight equal loads at once | default: 8 calls, 8 decodes. DeDupe: 1 call, 8 decodes |
| M3 | load while another request rewrites the entry | full download although the old copy is on disk |
| M4 | reopen the directory in the middle of a rewrite | old copy deleted, only the journal is left |
| M5 | two instances on one directory | second does not see new entries; published entry has metadata of one and body of the other; entry lost after the other rewrote the journal |
| M6 | journal deleted, files kept | `size` 0, 5 KB on disk |
| M7 | evicted image read six times, then its last reference dropped | lost |
| M8 | `HTTPS://` URL; one URL with two fragments | "Unable to create a fetcher"; 2 downloads |
| M9 | `Date` header in several forms | only `Sun, 06 Nov 1994 08:49:37 GMT` is accepted; RFC 850, asctime, `UTC`, `-1` and the empty value throw |
| H1-H3 | Cache-Control strategy, 1 s old, no lifetime given | with `ETag`: conditional request. With `Last-Modified`: conditional. With neither: full request |
| H4 | `max-age=60, stale-while-revalidate=86400`, 61 s old | conditional request, stored image not used |
| H5 | `max-age=60, immutable`, 30 s old | from disk |
| H6, H7 | request `no-cache` / request `max-age=0` | full request / conditional request |
| H8-H10 | a day old with the offline header: plain / `must-revalidate` / `no-cache` | from disk / request / request |
| H11, H12 | `must-revalidate` and expired / `Age: 100` with `max-age=60` | request / conditional request |
| H13 | `Vary: *` | stored and served from disk |
| H14 | `private="set-cookie` without the closing quote | `StringIndexOutOfBoundsException` |
| H15, H16 | `s-maxage=0, max-age=60` / second line `no-cache` | from disk (correct) / from disk (wrong) |
| J1 | one journal write fails | 0 of the next 500 entries stored; works again after 2000 cache hits |
| J2 | one / two requests revalidate one image | 0 / 1 full downloads |
| J3 | `shutdown()` on a loader made with `newBuilder()` | memory cache of the first loader is empty |
| J4 | network disabled, OkHttp | `HTTP 504`, server not contacted |
| N1 | OkHttp, 10 MB over 1.2 s from a local server, cancelled after 326 ms | server sent all 10 MB; the entry was stored |
| N2 | twelve images from one host, OkHttp default limits | twelve bodies in transfer at once |
| U | second OS user on the cache directory of the first (imitated by dropping root's right to bypass file permissions) | each load: `IOException: failed to delete …`, 0 calls |
| K1 | network disabled, Ktor with CIO / with OkHttp engine | CIO: 1 request at the server, image loaded. OkHttp engine: `HTTP 504`, no request |
| K2 | as N1 with Ktor, cancelled after 0.4 s | CIO: stopped at 437 ms, 4 of 10 MB sent. OkHttp engine: 435 ms, 3.5 MB. Nothing stored |
| K3 | twelve images from one host, Ktor | twelve bodies at once with both engines |
| K4 | body of 20 bytes, one per second, Ktor | CIO: `HttpRequestTimeoutException` after 15.0 s. OkHttp engine: loaded after 19 s |
| K5 | six images from one host, one after the other, Ktor | CIO: six connections. OkHttp engine: one |
