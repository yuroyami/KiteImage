# ImageKodec as the codec layer of a loader: what it gives, what it costs, what is missing

State: ImageKodec at commit 6acdf99 (after 0.5.0), KiteCanvas at 0.4.0 in the clone and 0.2.2 as the dependency, Coil at a03f872 (3.8.0-SNAPSHOT). Written on 2026-12-25.

**How to read the claims.** *Measured* means that I ran it on this machine; the numbers of section 4 all are, unless the line says *estimate*. *Read* means that it follows from the source, with `path:line`. *Estimate* means that I reason from the two. Claims of the repository's own documentation that I did not check are marked as the owner's.

**Short names.** `IK/` is `imagekodec/src/io/github/yuroyami/imagekodec/`. A path without a folder in sections 2, 3, 5 and 9 is in `IK/codec/` or its subfolders. B/px is bytes per pixel. "The bench folder" is `checks/imagekodec`.

## 1. Public API inventory

Read in the source and checked against the ABI dump `imagekodec/api/jvm/imagekodec.api` (925 lines). Every type below is in `io.github.yuroyami.imagekodec`.

**What is published.** 0.5.0 (2026-12-14) is on Maven Central. The clone is ahead of it: `decodeAnimationFrames`, `framesThatFit`, `ImageTooLargeException`, tolerance of cut-off JPEGs, `KiteAnimationBitmaps(frames, delays, loopCount)`, `KiteImageDecoder.Factory(maxParallelism)` and the sealed `KiteAnimationImage` are all under "Unreleased" in `CHANGELOG.md`. A loader that needs any of them needs the next release. The version is pre-1.0 and minor versions may break the API (`CHANGELOG.md:10-12`).

**Conventions that hold for every function of the facade**

* Input is always one complete `ByteArray`. There is no overload for a source, a stream, a range or a file.
* All functions block. Nothing is `suspend`. The only control is `cancellationCheck: (() -> Unit)? = null`, a lambda that the decoder calls now and then and that may throw.
* Decoding throws `ImageDecodeException` (`Exceptions.kt`, `open`, extends `Exception`), or one of its two subclasses `UnsupportedImageException` and `ImageTooLargeException`. Wrong arguments throw `IllegalArgumentException`. The `@Throws` annotations are there for Swift and Java.
* `colorTarget` is `ColorTarget.Source` (default: samples as stored) or `ColorTarget.Srgb(intent = RenderingIntent.Perceptual)`. There is no Display P3 or HDR target (`ColorTarget.kt`).
* Output is `KiteBitmap(width, height, argb: IntArray)`: straight (not premultiplied) ARGB, `argb.size` must equal `width * height` (`KiteBitmap.kt`), or `KiteBitmap16(width, height, channels, samples: ShortArray)`.

### 1.1 `imagekodec` (core): `object ImageKodec`

| Line in `IK/ImageKodec.kt` | Signature (options with their defaults) | Returns | Throws |
|---|---|---|---|
| 96 | `detect(data)` | `ImageFormat?` | nothing |
| 112 | `probe(data)` | `ImageInfo` | decode |
| 126 | `probePage(data, page: Int)` | `ImageInfo` | decode, argument |
| 137 | `probeOrNull(data)` | `ImageInfo?` | nothing |
| 179 | `decode(data, applyOrientation = false, colorTarget = Source, cancellationCheck = null)` | `KiteBitmap` | decode |
| 466 | `decodeReduced(data, reduction /* 1, 2, 4, 8 */, colorTarget = Source, cancellationCheck = null)` | `KiteBitmap` | decode, argument |
| 513 | `decodeScaled(data, maxWidth, maxHeight, applyOrientation = false, colorTarget = Source, cancellationCheck = null)` (fits in the box, keeps the ratio) | `KiteBitmap` | decode, argument |
| 548 | `decodeDownscaledTo(data, width, height, applyOrientation = false, colorTarget = Source, cancellationCheck = null)` (exact size, never up) | `KiteBitmap` | decode, argument |
| 209 | `decodeThumbnail(data, maxWidth = Int.MAX_VALUE, maxHeight = Int.MAX_VALUE, applyOrientation = false, colorTarget = Source, cancellationCheck = null)` | `KiteBitmap?` | decode, argument |
| 324 | `decodePage(data, page, applyOrientation = false, colorTarget = Source, cancellationCheck = null)` | `KiteBitmap` | decode, argument |
| 384 | `decode16(data, page = 0, applyOrientation = false, colorTarget = Source, cancellationCheck = null)` | `KiteBitmap16` | decode, argument |
| 2012 | `decodeAnimation(data, applyOrientation = false, maxFrames = Int.MAX_VALUE, colorTarget = Source, cancellationCheck = null)` | `KiteAnimation` | decode, argument |
| 2106 | `decodeAnimationDownscaledTo(data, width, height, applyOrientation = false, maxFrames = Int.MAX_VALUE, colorTarget = Source, cancellationCheck = null)` | `KiteAnimation` | decode, argument |
| 2133 | `decodeAnimationFrames(data, applyOrientation = false, maxFrames = Int.MAX_VALUE, colorTarget = Source, cancellationCheck = null, onFrame: (KiteFrame) -> Unit)` | `KiteAnimationTiming` | decode, argument |
| 2152 | the same with `width, height` after `data` | `KiteAnimationTiming` | decode, argument |
| 2224, 2235 | `framesThatFit(data)`, `framesThatFit(data, width, height)` | `Int` | decode, argument |
| 255 | `auxiliaryImages(data)` (HEIC, AVIF) | `List<AuxiliaryImage>` | decode |
| 275 | `decodeAuxiliaryImage(data, index, cancellationCheck = null)` | `KiteBitmap16` | decode, argument |
| 296 | `decodeGainMap(data, cancellationCheck = null)` (HEIC, AVIF; for a JPEG see 2.3) | `HeifGainMap?` | decode |
| 1636 | `readMetadata(data)` | `ImageMetadata(exif, xmp, icc, gainMap)` | nothing |
| 1648, 1662 | `motionPhoto(data)`, `removeMotion(data)` | `MotionPhotoInfo?`, `ByteArray` | decode for the second |
| 663, 691 | `decodeJpegComponents(data, reduction = 1, …)`, `decodeJpxComponents(data, reduction = 1, …)` (raw planes, for a PDF reader) | `JpegComponents`, `JpxComponents` | decode, argument |
| 709, 713 | `convertToSrgb(bitmap: KiteBitmap or KiteBitmap16, profile: ColorProfile, intent = Perceptual)` | same type | nothing |
| 726, 742 | `convertCmykToSrgb(width, height, ink: ByteArray or ShortArray, profile, intent = Perceptual)` | `KiteBitmap?`, `KiteBitmap16?` | argument |
| 93 | `setTileRunner(runner: TileRunner)` (process-wide) | | |
| 66, 77 | `registerHeifCodec(codec: HeifCodec)`, `registerHeifEncoder(encoder: HeifEncoder)` (process-wide) | | argument |
| 1340 | `repackJpeg(bytes, progressive = false)` (lossless, never larger) | `ByteArray` | |
| 1357 | `ssimulacra2(reference, distorted)` | `Double` | argument |

Encoders, all returning a `ByteArray` and all taking `metadata: ImageMetadata = ImageMetadata(), cancellationCheck = null` in their full overload: `encodeJpeg(bitmap, quality = 90)` and with `JpegEncodeOptions` (:1234, :1296), `encodeJpeg16` (:1319), `encodePng` and `encodePng16` with `PngEncodeOptions` (:905–:989, the animation overloads write APNG), `encodeWebp(bitmap)` lossless, `encodeWebp(bitmap, quality)` lossy, with `WebpEncodeOptions`, and an animated overload (:1162–:1218), `encodeAvif(bitmap, quality = 50)`, with `HeifEncodeOptions`, animated, and `encodeAvif16` (:1443–:1529), `encodeHeic`, animated, and `encodeHeic16` (:1384–:1513, need `imagekodec-heic`), `encodeJxl(bitmap, quality = 90)`, with `JxlEncodeOptions`, 16-bit and animated (:1829–:1884), `encodeGif(bitmap or animation, dither = true)` (:1710–:1754), `encodeBmp`, `encodeTiff`, `encodeTiff16`, `encodeTiffCmyk`, `encodeJp2`, `encodeJp2Wide`, `encodeJxr`, `encodeJxr16`, `encodeJxrCmyk`, `encodeCcitt`, `encodeJbig2` (:1006–:1951).

**Types that a loader reads**

* `ImageInfo` (`ImageInfo.kt`): `format, width, height, bitDepth, hasAlpha, frameCount, loopCount: Long, orientation, isDecodable, unsupportedReason, pageCount, colorProfile`, then `colorChannels, thumbnailWidth, thumbnailHeight, stereoLeftPage, stereoRightPage, isAnimated, displayWidth, displayHeight` (the last two after orientation).
* `KiteAnimation(width, height, frames: List<KiteFrame>, loopCount: Long)`, `KiteFrame(bitmap, delayMillis, delayRawCentiseconds)`, `KiteAnimationTiming(width, height, delaysMillis, loopCount; frameCount)`. `loopCount` 0 means forever.
* `ImageFormat`: `PNG, JPEG, GIF, BMP, WEBP, TIFF, JP2, AVIF, JXL, JXR, HEIC`, with `ImageFormat.sniff(data)`.
* `ColorProfile` (ICC bytes, CICP code points, PNG gamma and chromaticities, content light level), `Orientation` (the eight EXIF values).

**Extensions on the results** (each allocates its result): `KiteBitmap.scaled(maxWidth, maxHeight)` (`Scaling.kt:27`), `.downscaledTo(w, h)` (:56), the same two on `KiteAnimation` (:225, :240); in `Transforms.kt` `rotated90/180/270`, `flippedHorizontal/Vertical`, `transposed`, `transversed`, `oriented(orientation)`, `cropped(x, y, w, h)` for both bitmap types; `KiteBitmap16.toBitmap()`.

**Lower-level public objects**: `codec.JpxDecoder`, `codec.CcittFax`, `codec.Jbig2Decoder`. The per-format decoders (`JpegDecoder`, `PngDecoder`, `WebpDecoder`, …) are `internal`. A loader cannot call one codec without the dispatch by format, which matters for code size (section 8.3).

**Experimental**: only the HEIF codec interface, `@ExperimentalHeifCodecApi` (opt-in at error level): `HeifCodec`, `HeifCodecSession`, `HeifCodecInfo`, `HeifPlanes`, `HeifPictureCheck`, `HeifEncoder`, `HeifSequenceEncoder`, `HeifCodedPicture`, `HeifCodedSample`, and the two `register…` functions. It matters to us, because it is the hook through which a platform HEVC or AV1 decoder can be plugged under ImageKodec's HEIF container code: `HeifCodecs.register` replaces the codec of an item type (`IK/codec/avif/HeifCodecs.kt:33-42`), and AVIF items look the codec up like all others (`AvifDecoder.kt:390`, `:1388`).

**Java view**: there is no `@JvmStatic` or `@JvmOverloads`, so Java calls `ImageKodec.INSTANCE.decode(bytes, false, ColorTarget.Source.INSTANCE, null)`.

### 1.2 `imagekodec-heic`

`object ImageKodecHeic { fun install() }`. It registers an HEVC decoder and an HEVC encoder for `hvc1`/`hev1`. Idempotent and thread-safe. Nothing else is public. Without it, a HEIC file probes with `isDecodable = false` and `unsupportedReason` names the module.

### 1.3 `imagekodec-compose`

* `@Composable KiteImage(data: ByteArray, contentDescription, modifier = Modifier, alignment = Center, contentScale = Fit, alpha = DefaultAlpha, colorFilter = null, filterQuality = DrawScope.DefaultFilterQuality, animate = true, colorTarget = ColorTarget.Srgb(), onError: ((ImageDecodeException) -> Unit)? = null)` and `KiteImage(bitmap: KiteBitmap, …)` (`KiteImageComposable.kt:86`, `:113`).
* `@Composable KiteAnimatedImage(…)` for a decoded `KiteAnimation` or a `KiteAnimationBitmaps` (`KiteAnimatedImage.kt`).
* `@Stable class KiteAnimationBitmaps`, constructors `(animation: KiteAnimation)` and `(frames: List<ImageBitmap>, delaysMillis: List<Int>, loopCount: Long)`.
* `fun KiteBitmap.toImageBitmap(): ImageBitmap`.

### 1.4 `imagekodec-coil`

* `class KiteImageDecoder(source, options, maxCacheableAnimationBytes = 64 MiB, colorTarget = ColorTarget.Srgb()) : Decoder` and `KiteImageDecoder.Factory(maxCacheableAnimationBytes = 64 MiB, colorTarget = ColorTarget.Srgb(), maxParallelism = 4)`.
* `sealed class KiteAnimationImage : coil3.Image` with `Display` (bitmaps) and `Decoded` (pixels).
* Request options `ImageRequest.Builder.maxFrames(n)` and `decodedAnimation()`.
* `@Composable KiteAsyncImage(model, contentDescription, modifier, imageLoader, alignment, contentScale, alpha, colorFilter, filterQuality, animate, placeholder, error, onSuccess, onError)`.

## 2. Capability matrix

"Yes" and "no" describe the public API at commit 6acdf99. Citations follow the tables. `IK/` is `imagekodec/src/io/github/yuroyami/imagekodec/`.

### 2.1 How a decode can be shaped

| Format | Header probe: what it must see (measured on the bench images, see 2.3) | Full decode | Smaller size inside the decoder | Region or tile only | Cut-off file, progressive passes | Animation |
|---|---|---|---|---|---|---|
| JPEG | markers up to the first SOF, so all EXIF, ICC and XMP before it | yes | **yes: 1/2, 1/4, 1/8 in the inverse DCT** | no | **a prefix decodes** once the first scan header is whole; no callback for passes | n/a |
| PNG, APNG | chunks up to the first `IDAT` | yes | no, full decode then box filter | no | throws | frame by frame, push only |
| WebP | `VP8X` or the first image chunk; the frame count needs the whole file | yes | no | no | throws | frame by frame, push only |
| GIF | screen descriptor; the frame count needs the whole file | yes | no | no | `decodeAnimationFrames` hands out the frames before the cut, then throws; `decodeAnimation` loses them | frame by frame, push only |
| AVIF, single picture | the whole `meta` box | yes | no | no | throws | sequences: frame by frame, push only |
| AVIF, HEIC grid | the whole `meta` box | yes | memory only: scales one row of tiles at a time, every tile still decodes at full size | no (but tiles are separate items) | throws | see AVIF |
| HEIC, single picture | the whole `meta` box | with `imagekodec-heic` | no | no | throws | sequences, with the module |
| JPEG XL | image header, ICC and, for an animation, the frame headers | yes | no | no | throws; the 1:8 picture and the passes exist inside, no API | frame by frame, push only |
| JPEG 2000 | main header and tile-part headers | yes | **yes: drops wavelet levels** | no (tiles and precincts exist inside) | throws | n/a |
| JPEG XR | directory, can be anywhere | yes | **yes: 1/2, 1/4, 1/8** | no | throws | n/a |
| TIFF | every IFD, often at the end of the file | yes, per page | no | no (strips and tiles exist inside) | throws | pages |
| BMP | fixed header | yes | only an embedded JPEG | no | throws | n/a |

### 2.2 What a decode understands

| Format | Alpha | More than 8 bits | CMYK | ICC to sRGB | HDR | Gain map | EXIF, XMP | Orientation in `probe` and `applyOrientation` | Embedded thumbnail | Encoding |
|---|---|---|---|---|---|---|---|---|---|---|
| JPEG | n/a | 12-bit and lossless through `decode16` | yes, also YCCK | yes, CMYK profiles too | n/a | Ultra HDR map as JPEG bytes from `readMetadata`, its parameters not parsed | read, write | yes, EXIF | yes, EXIF | baseline, progressive, arithmetic, 12-bit, lossless; Jpegli port |
| PNG, APNG | yes, `tRNS` too | 16-bit | n/a | yes, and `cICP`, `gAMA`, `cHRM` | PQ, HLG by `cICP` | no | read, write | **no: `eXIf` orientation ignored** | no | yes, palette, 16-bit, APNG |
| WebP | yes | n/a | n/a | yes | n/a | no | read, write | **no: EXIF orientation ignored** | no | lossy, lossless, animated |
| GIF | 1 bit | n/a | n/a | no | n/a | n/a | XMP | n/a | n/a | yes, animated |
| AVIF | yes, premultiplied too | 10, 12, 16-bit samples | n/a | yes, and CICP | PQ, HLG tone-mapped to SDR sRGB | `tmap` with ISO 21496-1 fields | read, write | yes, `irot` and `imir` | yes, `thmb` | still, grid, animated, 10 and 12-bit |
| HEIC | yes | to 16-bit | n/a | yes, and CICP | as AVIF | ISO `tmap` and Apple's | read, write | yes | yes, `thmb` | with the module |
| JPEG XL | yes | to 32-bit float in, 16-bit out | yes | yes | as AVIF | no | read, write | yes, header | preview skipped | lossy, lossless, animated |
| JPEG 2000 | yes | to 16-bit | yes | yes | no | no | read, write | no | no | yes, HTJ2K (`.jph`) too, and both decode |
| JPEG XR | yes | 16-bit, half and float | yes | yes | clipped to SDR | no | read, write | yes, container tag | no | yes |
| TIFF | yes | to 32-bit, float | yes | yes | no | no | read, write | yes, EXIF tag | no | yes |
| BMP | yes | n/a | n/a | yes | no | no | n/a | n/a | n/a | yes |

HDR always ends as SDR: the only targets are the stored samples and sRGB, tone-mapped with BT.2390 to 203 nits (`IK/internal/color/ColorManagement.kt:68`, `Cicp.kt`). Gain maps are returned and never applied.

Not decoded at all: SVG, ICO/CUR, PSD, raw camera formats, video frames. (Skia in Skiko reads ICO and DNG, checked in its iOS library.) Coil has decoders for SVG and video frames (Android), so a loader needs its own answer there.

### 2.3 Citations

* **Sniffing** needs 12 bytes at most, except for HEIF files whose major brand does not decide (`IK/ImageFormat.kt:49-54`).
* **Probe** (`IK/codec/ImageProbe.kt`): PNG `:68`, JPEG `:154`, GIF `:213` (walks every block of the file to count frames), BMP `:331`, TIFF `:403`, JP2 `:621`, WebP `:761` (an image chunk cut by the end of the data still counts, `:781-786`), HEIF `AvifDecoder.kt`, JXL `JxlDecoder.kt:96`, JXR `JxrDecoder.kt:90`. A header that is cut off gives an `ImageDecodeException` like any damage: nothing tells the caller "send more bytes".
* **Bytes that `probe` needs**, *measured* by cutting the bench files (`results/checks-probe.tsv`): JPEG 177 (213 with an EXIF block; a camera file with a big EXIF, ICC or MPF block needs all of it, so tens of KB), PNG 29 to 900, lossy WebP 30, lossless WebP 25, `VP8X` WebP 48, JPEG XL 8 to 52, AVIF 274, HEIC 372, a 48-tile iPhone HEIC 3,934, GIF 819 to 1,587 (the first frame's header). With that prefix the size, depth, alpha, profile and orientation are already right. **The frame count is not**: for GIF and animated WebP it needs the file up to the last frame's header (98 %), animated AVIF 1,235 bytes. A PNG that is cut before its `IDAT` gives a result with a field missing and no error.
* **Cost of `probe`**, *measured*: 0.1 to 0.2 µs for JPEG, PNG, WebP and JPEG XL, 7 µs for AVIF, 0.3 ms and 600 KB of garbage for the iPhone HEIC, 0.6 ms for an 8 MB GIF, because it walks every block to count frames. In code size it is not cheap: 219 KB as Wasm (8.3).
* **Reduction**: `reducesWhileDecoding` (`IK/ImageKodec.kt:571-576`), the choice of 8, 4 or 2 (`reducedTo`, `:622-643`), the grid path (`heifReducedTo`, `:586-615`, and `AvifDecoder.kt:1257-1326`). Everything else takes `decodeWith(…).downscaledTo(…)` (`:558`).
* **JPEG**: reduced inverse DCTs `JpegDecoder.kt:646-660`; progressive coefficients are only turned into pixels at the end of the file, by `finishProgressive` (`:1682`); missing blocks stay gray (`:1414-1416`).
* **PNG**: all `IDAT` data is joined and inflated as one (`PngDecoder.kt:595-640`), Adam7 included (`:650-665`). **WebP** `WebpDecoder.kt:136` parses the whole RIFF first. **GIF** `GifDecoder.kt:54-226`.
* **Orientation**: `probe` sets `Orientation.Normal` for PNG (`ImageProbe.kt:142`) and WebP (`:851`) whatever their EXIF says (*confirmed* with files tagged orientation 6, `images-exif/`: the JPEG probes as `Rotate90`, the PNG and the WebP as `Normal`), `docs/limits.md` ("Orientation") lists JPEG, TIFF, AVIF, JPEG XL and JPEG XR only. Coil on Android honours EXIF orientation in JPEG, WebP, HEIC and HEIF by default (`coil-core/src/androidMain/kotlin/coil3/decode/ExifOrientationStrategy.kt:42-48`).
* **Gain maps**: `decodeGainMap` reads HEIF only (`ImageKodec.kt:296`); for a JPEG, `UltraHdr.find` returns the second image's bytes (`IK/codec/UltraHdr.kt:49`).
* **Frame by frame**: `FRAME_BY_FRAME` (`ImageKodec.kt:2257`) lists GIF, PNG, WebP, AVIF, HEIC, JXL. The decoder drives and calls `onFrame`; no function decodes frame *n*, or stops after a frame and goes on later. `maxFrames = 1` gives the first frame alone without decoding the rest.

## 3. Memory behaviour

### 3.1 What a decode holds at its peak

"Read" is what the code allocates and keeps at the same time, in bytes per pixel of the image, without the input. "Measured" is the smallest Java heap (`-Xmx`, serial collector) in which the decode of that file finishes, minus the same for a program that only loads the file, divided by the pixel count. See `results/jvm-heap.tsv`.

| File | Full decode: smallest heap | Above the file itself | Bytes per source pixel | Target 400 wide |
|---|---|---|---|---|
| JPEG baseline 12 MP | 69 MiB | 62 MiB | 5.4 (read: 5.5) | **under 1 MiB above the file** (1,000 wide: 4 MiB) |
| JPEG progressive 12 MP | 105 MiB | 98 MiB | 8.6 (read: 8.5) | 34 MiB, 3.0 B/px, the coefficients |
| JPEG baseline 1080×1350 | 11 MiB | 5 MiB | about 4 to 5 | 1 MiB |
| PNG photo 1080×1350, 2.6 MB | 25 MiB | 19 MiB | 13.7 | the same as full |
| PNG screenshot 1080×2400, 257 KB | 25 MiB | 19 MiB | 7.7 | the same |
| PNG with alpha 2268×1512, 5.5 MB | 53 MiB | 44 MiB | 13.5 | the same |
| WebP lossy 12 MP | 69 MiB | 63 MiB | 5.5 | **69 MiB, no saving** |
| WebP lossless 1080×1350 | 11 MiB | 5 MiB | about 4 | the same |
| AVIF 12 MP, one item | 87 MiB | 81 MiB | 7.1 | **87 MiB, no saving** |
| JPEG XL lossy 12 MP | **423 MiB** | 417 MiB | **36** | **423 MiB, no saving** |
| HEIC 12 MP, 48 tiles | 87 MiB | 81 MiB | 7.0 | **13 MiB, 1.1 B/px** |

(The search has a step of 1 MiB, so the small images are only good to about 1 B/px. Native decoders need the 4 B/px bitmap and a few rows for baseline JPEG, PNG and WebP.)

Where the read numbers come from:

* **JPEG**: planes of the components (1.5 B/px for 4:2:0, 3 for 4:4:4) and the `IntArray` (4), together at the end because `forEachRow` reads the planes while it fills the bitmap (`JpegDecoder.kt:2608-2614`). A progressive file also holds all coefficients as shorts, 3 B/px for 4:2:0, and holds them **at full size even for a reduced decode** (`:1423`). At a reduction of 1/8 a baseline file needs 1/64 of its planes and bitmap: that is the cheapest thumbnail in the library.
* **PNG**: the joined `IDAT` data (a second copy of the file, and a third inside the parse), the inflated rows (3 or 4 B/px at 8 bits, one array), the `IntArray` (4) (`PngDecoder.kt:595-665`).
* **WebP lossy**: planes 1.5, `IntArray` 4 (`Vp8Decoder.kt:587-589`, `:1156`), plus 1 for an alpha plane. **Lossless**: one `IntArray`, plus transform data.
* **AVIF**: the frame decoder keeps samples as `ShortArray`: 3 B/px for 4:2:0, and copies for the filters, then `IntArray`. A grid scales band by band, so a small target holds one row of tiles plus the target.
* **HEIC grid**: the same path. At full size it holds the final `IntArray` and the tiles being decoded.
* **JPEG XL**: `FloatArray` planes, 12 B/px, copies for the filters and the `IntArray` at the end. The hungriest codec.
* **After the decode**, each of these makes a second full-size array while the first is alive: `applyOrientation` for anything but Normal, `ColorTarget.Srgb` when the file has a profile that is not sRGB, `downscaledTo` (target size only). More than 8 bits with `Srgb` goes through a 16-bit bitmap first (8 B/px).
* The caller then copies into a platform bitmap: 4 B/px more while both live.

### 3.2 Can buffers be supplied or reused?

No, nowhere. Every decode function takes a `ByteArray` and returns a new `KiteBitmap`. `KiteBitmap` requires `argb.size == width * height`, so even wrapping a larger pooled array is refused. Nothing in the decoders is pooled between calls either. The only reuse in the family is on the output side: KiteCanvas' `PixelBuffer.toAndroidBitmap(reuse = …)` writes into an existing Android bitmap.

For the JVM and ART this means garbage of the full bitmap per decode (allocation per decode is in the tables of section 4). A 12 MP JPEG allocates 66 MB for a full decode and 1.8 MB for a 400-pixel one.

### 3.3 Animations

* `decodeAnimation` holds **every frame** as a full-canvas `IntArray`: `frames × width × height × 4` bytes. *Measured* above the file itself: 30 MiB for 60 GIF frames of 480×270, 148 MiB for 300 frames; the animated WebP and AVIF of 60 frames 29 and 31 MiB.
* `decodeAnimationFrames` holds the canvas, the frame being built and the codec's reference frames, whatever the length. *Measured*: under 1 MiB above the file for both GIFs, 1 MiB for WebP, 3 MiB for AVIF. The 300-frame GIF needs 43 MiB instead of 191, and 41 of the 43 are the file.
* The frame ceiling still counts streamed frames as kept (`ImageKodec.kt:2126`): 2^28 pixels in total, so a 480×270 animation is cut off at 2,071 frames and a 1080×1080 one at 230 frames (about 10 s at 25 fps), and for GIF and APNG the ceiling also shrinks with the file size. `framesThatFit` tells the number before the decode.
* `imagekodec-compose` and `imagekodec-coil` convert to `ImageBitmap` frame by frame but then keep all of them (section 7).

### 3.4 Limits against hostile input

Read in `IK/internal/Budget.kt`, `docs/limits.md` and the callers.

| Guard | Value | Applies to |
|---|---|---|
| Pixels of one image | 2^28 (268 million, 1 GiB of ARGB) | every format |
| Pixels per input byte | 4,096, at least 2^20 in total; more for samples under 8 bits; 32,768 for Zstandard and LZMA | GIF, PNG, APNG, TIFF, and others with an expansion bound |
| Kept frames of one animation | the same ceilings, counted over all frames | every animated format |
| Work of one animation | 2^30 decoded pixels, and input-relative for GIF and APNG | every animated format |
| Header blocks | bounded by the file: chunk, box and segment lengths are checked against the data | every parser |

* All are checked before the allocation. A refusal is an `ImageTooLargeException`.
* They are constants. They protect a server or a desktop, not a phone: an image of 16,000 × 16,000 pixels passes and asks for 1 GiB. **A loader needs its own, lower limit**, from `probe`, and should decode to the size of the view, which for WebP, PNG, AVIF and JPEG XL still allocates the full bitmap first.
* WebP, AVIF, HEIC, JPEG XL and JPEG XR have no input-relative bound, because a small file can honestly be a large flat picture. A 100-byte WebP can ask for 16383 × 16383 pixels (lossless solid colour).
* On Kotlin/Native a failed allocation cannot be caught, and on Wasm it traps. On the JVM and ART an `OutOfMemoryError` passes through `ImageKodec` unchanged.

## 4. Speed

Everything in this section is **measured** unless a line says *estimate*. The raw results are in `checks/imagekodec/results/`, the sources in `checks/imagekodec/harness/` and in `checks/imagekodec/modules/` (added to a copy of the repository at 6acdf99, codecs unchanged).

### 4.1 Machine and method

* **Machine**: a virtual machine with 4 vCPUs of an Intel Xeon at 2.10 GHz (with AVX-512), 15 GB of memory, Ubuntu 24.04. Read the **ratios**, not the milliseconds: a recent phone runs the same code about 1.5 to 3 times faster (*estimate*, 4.2 and 4.8).
* **JVM**: OpenJDK 21.0.13, G1, `-Xms2g -Xmx2g`, one process per case, one decoding thread. 4 to 15 s of warm-up, then 3 to 9 s of measurement. The median is given, and the 10th and 90th percentile where they matter.
* **Noise**: the host is shared. Some runs were up to 1.9 times slower than their neighbours without any load of our own. Doubtful cases ran in two or three rounds, and the tables take the round with the lowest median (`harness/report/table.py`). The competitors ran as often as ImageKodec or once more, with three exceptions where only ImageKodec had a second run: the phone screenshot in 4.4, the desktop screenshot in 4.4 against ImageIO, and the icon in 4.3 against Skia. Differences under 15 % mean nothing here, and **a ratio is good to about a quarter**: against Skia, lossy WebP came out at 2.2 and 2.6 in the two rounds of one picture, 3.3 and 2.5 in another, 4.1 and 3.2 at 12 MP, and one 12 MP JPEG at 1.0 and 1.5.
* **Libraries compared**: Skia through Skiko 0.156.1 (`Image.makeFromEncoded` and a draw, which is what Coil does on the desktop and on iOS), `javax.imageio` of the same JDK, and as the native yardstick the C libraries with their SIMD code, called from a small C program: libjpeg-turbo 2.1.5, libpng 1.6.43, libwebp 1.3.2, dav1d 1.4.1 through libavif 1.0.4, libjxl 0.7.0, libde265 through libheif 1.17.6. All with one thread.
* **Images**: three photographs (a fjord at sunrise, a forest, a portrait of a dog; free licences) at 1080×1350 and two at 4000×3000, encoded by the usual tools: `cjpeg` with 4:2:0 and optimised tables, baseline and progressive, quality 82 at 1080 pixels (136 to 420 KB) and 92 at 12 megapixels (3.0 to 3.7 MB), `cwebp` quality 80, `avifenc` quality 60, `cjxl` distance 1, `heif-enc`; a phone and a desktop screenshot; a photo with an alpha channel; a real 12 MP HEIC from an iPhone; and a 60-frame, 480×270 pan as GIF, animated WebP and animated AVIF. `harness/make-images.sh` has every command, `results/images.sha256` the checksums.
* "Small" means a target 400 pixels wide, through `decodeDownscaledTo` for ImageKodec, a draw into a small bitmap for Skia, and source subsampling for ImageIO (which gives about 540 pixels, not 400).

### 4.2 Android's own runtime, measured

The Android runtime of Android 12 (ART 2.1.0, `x86_64`, from AOSP's prebuilt modules) runs on this machine in a chroot, so these are real ART numbers and not a guess from HotSpot. "JIT" is a fresh install without a profile. "AOT" is `dex2oat --compiler-filter=speed` for the generic variant `silvermont` (SSE 4.2, no AVX), the state that a baseline profile gives an app. The C column is what `BitmapFactory` and `ImageDecoder` call, on the same CPU, one thread, without the framework around it. Sources in `harness/art/`, raw data in `results/art.tsv`.

| Image | ART, JIT | ART, AOT | HotSpot | C library | ART ÷ C |
|---|---|---|---|---|---|
| JPEG 1080×1350, fjord | **24** | 26 | 19 | 6.4 | 3.8 |
| same, dog | 19 | 21 | 14 | 3.6 | 5.4 |
| JPEG 1080×1350, 400 wide | 24 | 26 | 20 | 5.2 (at 1/2) | 4.6 |
| JPEG progressive | 44 | 46 | 37 | 18 | 2.4 |
| JPEG 12 MP, full | 186 | 195 | 155 | 58 | 3.2 |
| JPEG 12 MP, 400 wide | **66** | 75 | 56 | 28 (at 1/8) | 2.4 |
| PNG photo 1080×1350 | 103 | 111 | 45 | 33 | 3.1 |
| PNG phone screenshot 1080×2400 | **95** | 104 | 18 | 18 | 5.2 |
| same, 400 wide | 130 | 139 | 46 | | |
| PNG with alpha 2268×1512 | 333 | 340 | 197 | 118 | 2.8 |
| WebP lossy 1080×1350 | **77** | 78 | 66 | 26 | 3.0 |
| same, 400 wide | 97 | 103 | 82 | 27 | 3.7 |
| WebP lossy 12 MP | 494 | 517 | 437 | 146 | 3.4 |
| WebP lossless photo | 163 to 251 | 160 | 96 to 136 | 32 | 5 to 8 |
| WebP lossless screenshot | 17 | 14 | 9.8 | 9.3 | 1.8 |
| AVIF 1080×1350 | **320** | 316 (a) | 164 | dav1d 31, libgav1 71 to 100 | 10, 3.2 to 4.5 |
| JPEG XL 1080×1350 | 228 | 225 | 217 | 47 to 66 | 3.5 to 4.9 |
| HEIC 1080×1350 | 173 | 179 | 141 | 105 to 114 | 1.6 |
| HEIC 12 MP, 48 tiles, one thread | 972 | 923 | 705 | 527 | 1.8 |
| GIF, 60 frames 480×270 | 143 | 145 | 93 | | |
| animated WebP, 60 frames | 436 | 444 | 308 | 162 | 2.7 |
| animated AVIF, 60 frames | 1,020 | 1,069 | 647 | 61 | 17 |

Medians in milliseconds after warm-up, one run per case except where noted. (a) from the later decodes of nine fresh processes; two longer runs were unsteady, with medians of 473 and 519 and a best tenth of 329 to 371. The first AOT runs of the baseline JPEG and the lossy WebP were unsteady too (41 and 123 ms); the table has the second runs, which agree with nine fresh processes each.

**Against the native decoders that Android uses, ImageKodec on ART is about 4 times slower for JPEG, 3 for WebP, 3 to 5 for PNG, and 3 to 10 for AVIF** (libgav1 at first, dav1d later; which device has which I know only from memory). Against HotSpot it loses 5 to 60 %, except for AVIF (1.9) and PNG (1.7 to 5.2).

**Cold start.** Median of 9 process starts, milliseconds of the first, second, third and later decodes:

| Image | JIT, no profile | AOT |
|---|---|---|
| JPEG 1080×1350 | **86**, 30, 27, then 25 | **28**, 26, 25, then 26 |
| JPEG progressive | 127, 57, 45, then 45 | 48, 47, 46, then 46 |
| WebP lossy | 189, 90, 91, then 79 | 80, 79, 80, then 78 |
| PNG screenshot 1080×2400 | 177, 119, 145, then 96 | 108, 107, 106, then 106 |
| AVIF 1080×1350 | 587, 338, 320, then 310 | 351, 320, 317, then 316 |

* **A baseline profile for the decoder classes makes the first picture 2 to 3 times faster**, and after that the JIT reaches the same speed within three decodes of one image. The loader's Android artifact should ship `baseline-prof.txt` rules for `io.github.yuroyami.imagekodec.**`. ImageKodec ships none today (searched).
* **The interpreter is hopeless**: 1.6 s for the 1080-pixel JPEG, 3.5 s for the WebP, 3.9 s for the PNG screenshot. An app sees a mix of this and the JIT in its first tens of milliseconds, more so on a phone with slow cores.

**Why PNG is so slow on ART.** `PngDecoder.expand` (`PngDecoder.kt:817-894`) asks a lambda `(x: Int, y: Int) -> Int` for the target index of every pixel, and reads and scales each sample through local functions. In the bytecode, each pixel boxes both arguments and the result: three `Integer` objects, 7.8 million for this screenshot, around 120 MB of garbage. HotSpot inlines the lambda and the boxes disappear; ART's compilers do neither, with the JIT or with `speed`.

I tested the explanation with a prototype that has plain loops for 8-bit files without interlacing (`prototypes/png.py`, `png2.py`, same pixels):

| On ART | today | prototype |
|---|---|---|
| PNG screenshot, JIT | 95 to 99 | **28 to 30** |
| PNG screenshot, AOT | 104 to 112 | **31** |
| PNG photo, JIT | 103 to 110 | **65 to 68** (one unsteady run 96) |
| PNG with alpha, JIT | 333 to 344 | 220 to 304, unsteady |

So a change of about 60 lines makes screenshots 3.3 times faster on Android. **This is the best return on effort in the whole library**, and it should come before a first release. The general rule for code that has to run on ART: no lambda, no boxed value and no local function that captures variables inside a loop over pixels.

**Heap.** The step at which a decode in a fresh process succeeds (`-Xmx` of 64, 96, 128, 192, 256, 384, 512 MiB; many phones give an app 256):

| Decode | Fits in |
|---|---|
| 12 MP JPEG baseline, WebP lossy, full size | 128 MiB |
| 12 MP JPEG progressive, AVIF, HEIC, full size | 192 MiB |
| 12 MP JPEG XL, full size **or 400 pixels** | **384 MiB: out of memory on a phone with a 256 MiB heap** |
| 12 MP JPEG or HEIC grid to 400 pixels, every 1080×1350 image | 64 MiB |

**From here to a phone, *estimate*.** The ratios should carry over within about 30 %: ART's arm64 compiler gets more care than its x86-64 one, and the C libraries have NEON code as they have AVX2 code here. In absolute time, a performance core of a recent phone does roughly 1.5 to 2.5 times the work of this 2.1 GHz virtual CPU, a small core of a cheap phone a third to a half of it. So a 1080-pixel JPEG costs about 10 to 17 ms on a good phone and 50 to 75 ms on a cheap one, against 3 to 20 ms for the platform's decoder. Android 14 and later ship a newer ART through Play updates; I expect no loss there.

### 4.3 Warmed-up JVM, full-size decode

Median milliseconds. "×" is ImageKodec divided by the column. Raw: `results/jvm-steady.tsv`, `jvm-steady-round2.tsv`, merged in `jvm-steady-merged.txt`; native: `native-ref.tsv`.

| Image | ImageKodec | Skia (Skiko) | × | ImageIO | × | C library, SIMD | × | Garbage |
|---|---|---|---|---|---|---|---|---|
| JPEG baseline 1080×1350, fjord | 19.2 | 12.3 | 1.6 | 10.3 | 1.9 | 6.4 | **3.0** | 8 MB |
| same, forest | 20.2 | 12.7 | 1.6 | 10.6 | 1.9 | 6.5 | 3.1 | 8 MB |
| same, dog | 14.3 | 8.8 | 1.6 | 8.1 | 1.8 | 3.6 | 4.0 | 8 MB |
| JPEG 4:4:4, quality 92 | 28.4 | 17.0 | 1.7 | 14.7 | 1.9 | 10.6 | 2.7 | 10 MB |
| JPEG progressive, fjord | 37.1 | 24.7 | 1.5 | 91.8 | **0.40** | 18.4 | 2.0 | 13 MB |
| same, forest | 38.2 | 25.6 | 1.5 | 84.6 | 0.45 | 18.8 | 2.0 | 13 MB |
| JPEG baseline 12 MP, fjord | 155 | 98 | 1.6 | 77 | 2.0 | 58 | 2.7 | 66 MB |
| same, forest | 164 | 107 | 1.5 | 87 | 1.9 | 62 | 2.6 | 66 MB |
| JPEG progressive 12 MP | 312 to 350 | 197 | 1.7 | 763 | 0.44 | 157 | 2.1 | 102 MB |
| PNG photo 1080×1350, 2.6 MB | 44.8 | 23.2 | 1.9 | 39.7 | 1.1 | 33.3 | 1.3 | 25 MB |
| PNG phone screenshot 1080×2400 | 18.3 | 9.9 | 1.8 | 21.9 | 0.8 | 18.2 | 1.0 | 27 MB |
| PNG desktop screenshot 2560×1440 | 54.0 | 27 to 31 | 1.8 | 52.1 | 1.0 | 41.9 | 1.3 | 45 MB |
| PNG with alpha 2268×1512, 5.5 MB | 197 | 76 | 2.6 | 170 | 1.2 | 118 | 1.7 | 57 MB |
| PNG icon 512×512 with alpha | 2.0 | 1.3 | 1.6 | 2.5 | 0.8 | 1.7 | 1.2 | 4 MB |
| WebP lossy 1080×1350, fjord | 66.4 | 25.3 | 2.6 | none | | 26.0 | 2.6 | 15 MB |
| same, forest | 67.9 | 27.4 | 2.5 | none | | 27.9 | 2.4 | 17 MB |
| WebP lossy 12 MP | 437 | 139 | 3.1 | none | | 146 | 3.0 | 104 MB |
| WebP lossless photo 1080×1350 (a) | 96 to 136 | 30.4 | **3.2 to 4.5** | none | | 32.2 | 3.0 to 4.2 | 6 MB |
| WebP lossless phone screenshot | 9.8 | 5.7 | 1.7 | none | | 9.3 | 1.1 | 11 MB |
| AVIF 1080×1350, fjord | 164 | cannot | | none | | dav1d 31, libgav1 71 to 100 | **5.3**, 1.6 to 2.3 | 52 MB |
| same, 10 bits | 167 | cannot | | none | | 34, 74 | 4.9, 2.3 | 55 MB |
| AVIF 12 MP | 976 | cannot | | none | | 181 to 192, 415 | 5.2, 2.4 | 426 MB |
| JPEG XL lossy 1080×1350 | 217 | cannot | | none | | 47 to 66 | 3.3 to 4.6 | 113 MB |
| JPEG XL lossy 12 MP | 1,666 | cannot | | none | | 356 | 4.7 | 781 MB |
| JPEG XL from a JPEG, lossless | 94 | cannot | | none | | 47 | 2.0 | 60 MB |
| JPEG XL lossless photo | 491 | cannot | | none | | 404 to 600 | about 1 | 63 MB |
| HEIC 1080×1350, `heif-enc` | 141 | cannot | | none | | libde265 105 to 114 | 1.3 | 16 MB |
| HEIC 12 MP from an iPhone, 48 tiles | 705 | cannot | | none | | 527 | 1.3 | 174 MB |
| same, 4 threads for the tiles | 352 | | | | | | | |
| GIF, 60 frames 480×270 | 93 | 44 | 2.1 | 153, no compositing | 0.6 | | | 50 MB |
| animated WebP, 60 frames | 308 | 167 | 1.8 | none | | 162 | 1.9 | 150 MB |
| animated AVIF, 60 frames | 647 | cannot | | none | | 61 | **10.6** | 161 MB |

(a) HotSpot compiles this decoder in more than one way: each process stays at one speed between 96 and 136 ms.

"Cannot" was tested on linux-x64: `Image.makeFromEncoded` and `Codec` of Skiko 0.156.1 refuse AVIF, HEIC and JPEG XL.

Read it this way:

* **Slower, by a factor that a user can see in a list**: WebP (2.5 to 4.5), PNG with a lot of data (1.9 to 2.6), JPEG against libjpeg-turbo's SIMD code (3). Android's `BitmapFactory` and `ImageDecoder` use exactly that code.
* **Close**: JPEG against Skia as Skiko ships it for Linux x64 (1.6, because that library contains no SIMD code for JPEG and is itself twice as slow as libjpeg-turbo; the iOS and macOS arm64 libraries do contain the NEON code, checked in their symbols, so there the factor is more likely 3 to 5, *estimate*), PNG screenshots against libpng (1.0 to 1.3), HEIC against libde265 (1.3), lossless JPEG XL against libjxl (1).
* **Faster**: progressive JPEG and PNG screenshots against ImageIO.
* **No competitor** in Skia or ImageIO: AVIF, HEIC, JPEG XL, and everything else of section 10. The user waits longer than with a native decoder, but the alternative there is no picture.
* One 1080-pixel JPEG costs 19 ms of one 2.1 GHz core, a WebP 66 ms, an AVIF 164 ms, a JPEG XL 217 ms, a 12 MP HEIC 700 ms.
* **Two steps come on top** (`results/jvm-extra.tsv`). `ColorTarget.Srgb` on a picture in Display P3 costs about 16 ns per pixel: the 12 MP iPhone photo goes from 707 to 909 ms and allocates another 50 MB, nothing for a file without a profile. The copy into a Skia bitmap costs 2 to 3 ns per pixel: 4.9 and 7.0 ms for the phone screenshot in two runs, a quarter to a third of its decode.

### 4.4 Warmed-up JVM, target 400 pixels wide

| Image | ImageKodec full | ImageKodec 400 | Skia 400 | ImageIO about 540 | C library reduced |
|---|---|---|---|---|---|
| JPEG 12 MP | 155 | **56** | 102 | 53 | 28 (at 1/8) |
| JPEG progressive 12 MP | 350 | 214 | 211 | 431 | 134 (at 1/8) |
| JPEG 1080×1350 | 19.2 | 20.0 | 13.1 | 8.1 | 5.2 (at 1/2) |
| PNG photo 1080×1350 | 44.8 | 60.0 | 24.4 | 42.0 | |
| PNG phone screenshot | 18.3 | **46.4** | 11.2 | 27.7 | |
| PNG desktop screenshot | 54.0 | 71.7 | 27.8 | 45.0 | |
| WebP lossy 1080×1350 | 66.4 | 81.5 | 25.9 | | 26.5 |
| WebP lossless phone screenshot | 9.8 | **36.3** | 7.2 | | 12 to 17 |
| WebP lossy 12 MP | 437 | 476 | 142 | | 131 |
| AVIF 1080×1350 | 164 | 176 to 190 | | | |
| AVIF 12 MP | 976 | 1,027 | | | |
| JPEG XL 12 MP | 1,666 | 1,766 | | | |
| HEIC 12 MP, tiles | 705 | 851 | | | |

* **Only JPEG gains from a small target**, and only when a reduction of 1/4 or 1/8 fits: a 12 MP photo at 400 pixels takes a third of the time and 1.8 MB of garbage instead of 66 MB, and beats what Coil does on the desktop and on iOS (102 ms, full decode, nearest-neighbour sampling).
* **For every other format a small target makes the decode slower**, because the area filter runs after the full decode: 26 to 29 ms for a 1080×2400 screenshot, more than the PNG or WebP decode itself.
* The filter (`IK/Scaling.kt:56-109`) does four 64-bit multiplications per source pixel and per target pixel it touches: 4 to 12 ns per source pixel for a strong reduction, 32 ns when the target is nearly as large as the source. I wrote two prototypes that give the same pixels (`harness/jvm/FastBox.java`; medians of every round, `results/jvm-filter-rounds.tsv` and `jvm-extra.tsv`):

| Filter alone, opaque pixels | `KiteBitmap.downscaledTo`, two rounds | rows first, plain loops, one round | columns first, two channels at once, three rounds |
|---|---|---|---|
| 1080×2400 to 400×889 | 26.0, 26.0 | 15.3 | 10.1, 10.5, 20.0 |
| 4000×3000 to 400×300 | 48.0, 73.7 | 41.8 | 22.8, 23.4, 32.4 |
| 1080×1350 to 540×675 | 13.6, 17.4 | 9.9 | 5.6, 5.9, 8.7 |
| 1080×1350 to 1000×1250 | 46.0, 47.4 | 28.9 | 17.3, 26.6, 26.8 |

  So the filter can be 1.3 to 2.7 times faster on the JVM; the rounds are too far apart to say more. For images with alpha the first prototype gains nothing, and I did not write the second one for them.

* Skia's own good downscale (linear with mipmaps, `skia w400q`) costs 8 ms on top of the JPEG and 14 ms on top of the screenshot, so ImageKodec with today's filter is **on par with a Skia path of the same quality** for the 1080-pixel JPEG (20.0 against 21.3 ms).
* The 1080×1350 JPEG at 400 pixels does decode at half size inside the IDCT, and then loses what it saved to the same filter.
* **A stored copy at the display size makes all of this irrelevant for a list.** *Measured for the plan of the disk cache* with this harness (`checks/disk-format/result-jvm.txt`): a 400×300 copy as JPEG quality 90 decodes in 1.7 ms with ImageKodec and 1.0 ms with Skia, as WebP quality 80 in 5.2 and 1.9 ms, as PNG in 6.2 and 2.6 ms; a 1080×810 JPEG copy in 11.9 and 10.8 ms. ImageKodec can also write the copy.

### 4.5 Cold start on the JVM

A fresh JVM for each row, 15 starts, median milliseconds of the first, second and third decode, then of the eighth (`results/jvm-cold.tsv`). "Loaded" means that Skiko's native library was loaded before the clock started, as it is in a running Compose app.

| Image | ImageKodec | Skia, loaded | Skia with loading the library | ImageIO |
|---|---|---|---|---|
| JPEG 1080×1350 | **136**, 34, 27, 24 | 24, 13, 13, 12 | 147 | 83, 14, 17, 15 |
| JPEG progressive | 204, 64, 40, 39 | 38, 27, 25, 25 | 160 | 164, 93, 97, 94 |
| PNG screenshot | 168, 82, 29, 26 | 18, 11, 11, 10 | 151 | 132, 34, 27, 25 |
| WebP lossy | 218, 85, 74, 65 | 33, 26, 26, 25 | 157 | none |

* The first picture of a desktop app costs 100 to 200 ms more than in the steady state; the third is warm. Decoding several images at once at the start hides most of it.
* With the C1 compiler only (`-XX:TieredStopAtLevel=1`), JPEG settles at 32 ms and WebP at 96; in the interpreter alone one JPEG takes 1.0 s and one WebP 2.0 s. Startup options such as an AOT cache (JDK 25) would help here as a baseline profile does on Android; I did not measure that.

### 4.6 Web: Kotlin/JS and Kotlin/Wasm in Chrome 159

Release builds (`js/app` and `wasm-js/app` without extra optimisation) on the page's thread, against the browser's own decoder used as Coil uses it: `createImageBitmap` in a Web Worker, a draw into an `OffscreenCanvas`, `getImageData`, and a transfer back. The browser column is the time from the request to the pixels on the page's thread. Raw data: `results/web.tsv`, and `web-fresh.tsv` with one page per case (the slow JS cases ran only 3 to 5 times; the tables take the faster of the two). Pages: `harness/web/`.

| Image, full size | JVM | Wasm | JS | Browser, in a worker | Wasm ÷ browser |
|---|---|---|---|---|---|
| JPEG 1080×1350 | 19 | 51 | 37 | 16 | 3.2 |
| JPEG progressive | 37 | 90 | 80 | 30 | 3.0 |
| JPEG 12 MP | 155 | 414 | 289 | 119 | 3.5 |
| PNG photo | 45 | 126 | 98 | 28 | 4.5 |
| PNG phone screenshot | 18 | 116 | 42 | 24 | 4.9 |
| PNG with alpha 2268×1512 | 197 | 445 | 361 | 75 | 5.9 |
| WebP lossy | 66 | 103 | 137 | 36 | 2.8 |
| WebP lossless photo | 136 | 226 | **2,888** | 47 | 4.8 |
| AVIF 1080×1350 | 164 | 428 | **3,702** | 49 | 8.8 |
| JPEG XL 1080×1350 | 217 | 359 | **927** | 29 | 12 |
| HEIC 1080×1350 | 141 | 269 | 241 | cannot | |
| HEIC 12 MP, 48 tiles | 705 | 2,034 | 1,307 | cannot | |
| GIF, 60 frames | 93 | 143 | **1,020** | 70 (WebCodecs) | 2.0 |
| animated WebP, 60 frames | 308 | 817 | 664 | 196 (WebCodecs) | 4.2 |

| Image, 400 wide | JVM | Wasm | JS | Browser |
|---|---|---|---|---|
| JPEG 1080×1350 | 20 | 35 | **1,074** | 16 |
| JPEG 12 MP | 56 | 84 | **628** | 80 |
| PNG photo | 60 | 143 | **2,085** | 27 |
| PNG phone screenshot | 46 | 147 | **3,791** | 21 |
| WebP lossy | 82 | 121 | **2,192** | 35 |
| AVIF | 190 | 446 | **6,779** | 48 |

**1. On Kotlin/JS every loop with a `Long` is ruined.** Kotlin 2.5 compiles `Long` to `BigInt` there, which allocates for each operation. `decodeDownscaledTo` is up to 90 times slower than `decode`, because the area filter sums into `Long` (`IK/Scaling.kt:78-101`): one phone screenshot at 400 pixels blocks the page for **3.8 seconds** (4.2 s in a page that does nothing else, 1.0 s in Node 22, whose V8 is older). The same illness, seen in CPU profiles: lossless WebP (`BitReader.buf`, `Vp8lDecoder.kt:645`), AVIF (residuals and transforms are `LongArray`, `avif/Av1Transform.kt:19-30`, `:85`, `:264-265`, and `avif/Av1Cdef.kt:23-24`), and GIF (the LZW loop of ArchiveKodec compares a `Long` for every code). JPEG XL has no single culprit. Until these loops use `Int` and `Double`, **a loader on Kotlin/JS must not call `decodeDownscaledTo`** and must not decode AVIF, lossless WebP or GIF itself.

The cure is cheap where I tried it: the same area filter written with `Int32Array` sums and doubles, which are exact up to 2^53, gives the same pixels in **15 ms instead of about 1,000** for the screenshot and 8 instead of about 460 for the PNG photo (one run in Node 22, `harness/web/fastbox.mjs`, `results/js-filter.tsv`). It would be the fastest version on every platform.

**2. The freeze.** Everything above in the Wasm and JS columns is time in which the page neither scrolls nor paints. A frame has 16 ms, so even one 1080-pixel JPEG drops 2 to 3 frames, a screenshot 7, a HEIC from a phone 120. No codec can yield. The browser column is off the page's thread. *Measured for chapter 9.7 of the specification* (`checks/web/`): `createImageBitmap` decodes in the background, but its reduction (`resizeWidth`) runs on the calling thread and stops the page for 14 to 22 ms for a 12 MP photo; from a worker it is 0.3 to 1.9 ms.

**3. Wasm is not faster than JS** where the loops use `Int`: JPEG, PNG and HEIC run 1.1 to 2.8 times slower as Wasm. WasmGC arrays keep their bounds checks and V8 does not vectorise. Wasm wins for lossy WebP stills and for everything with 64-bit integers. The first decode of a page costs 25 to 50 ms more than the later ones in both, and 130 to 300 ms more for the PNG in Wasm.

**4. The hand-off of the pixels to Skia.** This is a cost of the binding, not of the codecs, and today it is larger than the decode (`results/web-skia.tsv`, `Bitmap` of Skiko 0.156.1):

| 1080×1350 | JS | Wasm |
|---|---|---|
| `installPixels(ByteArray)`, what KiteCanvas does, with the conversion to bytes | 47 ms | **114 ms** |
| `installPixelsFromArrayBuffer` (`org.jetbrains.skia.webext`, public, experimental) | **1.1 ms** | **8 ms**, of which 7 copy the ints out of a GC array into linear memory |
| 12 MP, the same two rows | 377 and 7 ms | 972 and 67 ms |

`installPixels(ByteArray)` crosses from Kotlin to Skia's memory byte by byte. The bulk function does one `Uint8Array.set`; Coil's web decoder already uses it. On JS an `IntArray` already is an `Int32Array`, so its buffer goes in as `BGRA_8888` with `UNPREMUL` and no conversion at all. KiteCanvas should use it (`kitecanvas-pixels-skia/src/SkiaBitmaps.kt:50`, `kitecanvas-pixels-compose/src@skiko/LiveImage.skiko.kt:36`); its `docs/live-image.md:88-103` says that Skiko has no faster way, and that is no longer true. If the decoder wrote its rows into linear memory in the first place (gap 3), Wasm would cost 1 ms too.

**5. Skia's own decoder on the web** (`Image.makeFromEncoded` on the page's thread, JS build): 51 ms for the 1080-pixel JPEG, 157 for 12 MP at 400 pixels, 82 for the screenshot, 80 for the WebP. That is no faster than ImageKodec and blocks the page as well. The choice on the web is between the browser and ImageKodec; Skia is not in the race.

**6. What Chrome 159 decodes by itself**: JPEG, PNG, WebP, GIF, AVIF **and JPEG XL**, not HEIC, TIFF, JPEG 2000 or JPEG XR (`createImageBitmap` and `ImageDecoder.isTypeSupported`, tested). Its WebCodecs `ImageDecoder` hands out animation frames one at a time and by index, at 1 to 4 ms per frame and under 1 ms on the page's thread (measured twice, with different programs). I could test only Chrome; other browsers differ in JPEG XL, HEIC (Safari has it) and `ImageDecoder`, so the loader has to ask at run time.

**Consequence.** On the web the browser comes first, for speed, for the free thread and for the bundle. ImageKodec serves what the browser refuses, inside a worker (a second Wasm or JS executable without Compose), and hands an `ArrayBuffer` back to `installPixelsFromArrayBuffer`. A Wasm build is the right one for that worker even when the page itself is Kotlin/JS.

### 4.7 Cut-off files

What `decode` does with the first part of a file (`results/checks-prefix.tsv`). "Final" is the share of the pixels that already have the value of the whole file.

| File, first | 5 % | 25 % | 50 % | 75 % | 99 % |
|---|---|---|---|---|---|
| JPEG baseline 1080×1350 | picture, 21 % final | 46 % | 66 % | 82 % | 99 % |
| JPEG baseline 12 MP | picture, 17 % | 42 % | 63 % | 83 % | 99 % |
| JPEG progressive 1080×1350 | **picture**, 1 % | 2 % | 2 % | 52 % | 98 % |
| JPEG progressive 12 MP | picture, 6 % | 11 % | 13 % | 48 % | 98 % |
| GIF, first frame of `decode` | picture, whole | whole | whole | whole | whole |
| animated AVIF, first frame | throws | whole | whole | whole | whole |
| PNG, WebP (still and animated), AVIF, HEIC, JPEG XL | throws | throws | throws | throws | throws |

* A baseline JPEG fills from the top, the rest is gray. A progressive one is a complete but soft picture from its first scan on. Few pixels are final before the last scans, but the eye is content much earlier (I looked at the 1080-pixel fjord): at 5 % of the file the scene is there in 8×8 blocks with the last tenth still gray, at 10 % it is whole, at 25 % it looks sharp at a third of its size, at 50 % it is hard to tell from the final picture.
* **Progressive JPEG while downloading works today** by decoding a longer prefix again. The price is a full decode for each step: 25 to 45 ms per step at 1080×1350 on ART, 31 ms at half size on the JVM. Three or four steps per download on a slow connection are affordable, one per network packet is not. A decoder that keeps its coefficients (gap 7) would pay the entropy decode once.
* The exception for a cut-off PNG, WebP or HEIF says "truncated" or "runs past the file" in its text only. AVIF has an internal `Truncated` type that does not reach the caller. A loader that checks `Content-Length` does not need more.

### 4.8 Kotlin/Native: measured on linuxX64, and what that says about iOS

A release executable for linuxX64, Kotlin 2.5.0 (`results/linux-steady.tsv`). There is no warm-up: the first decode of a process takes the same time as the hundredth, plus 0 to 10 ms.

| Image | JVM | linuxX64 | × JVM | C library | × C |
|---|---|---|---|---|---|
| JPEG 1080×1350, full | 19.2 | 34.8 | 1.8 | 6.4 | 5.5 |
| JPEG 1080×1350, 400 wide | 20.0 | 24.7 | 1.2 | | |
| JPEG progressive | 37.1 | 58.6 | 1.6 | 18.4 | 3.2 |
| JPEG 12 MP, full | 155 | 273 | 1.8 | 58 | 4.7 |
| JPEG 12 MP, 400 wide | 56 | **61** | 1.1 | 28 | 2.2 |
| PNG photo | 44.8 | 71.4 | 1.6 | 33.3 | 2.1 |
| PNG phone screenshot | 18.3 | 35.9 | 2.0 | 18.2 | 2.0 |
| PNG with alpha | 197 | 222 | 1.1 | 118 | 1.9 |
| WebP lossy | 66.4 | 64.1 | 1.0 | 26.0 | 2.5 |
| WebP lossless photo | 136 | 172 | 1.3 | 32.2 | 5.3 |
| AVIF 1080×1350 | 164 | 300 | 1.8 | 31 | 9.7 |
| JPEG XL 1080×1350 | 217 | 224 | 1.0 | 47 to 66 | 3.4 to 4.8 |
| HEIC 1080×1350 | 141 | 149 | 1.1 | 105 to 114 | 1.3 to 1.4 |
| HEIC 12 MP, 48 tiles | 705 | 837 | 1.2 | 527 | 1.6 |
| GIF, 60 frames | 93 | 131 | 1.4 | | |
| animated WebP, 60 frames | 308 | 345 | 1.1 | 162 | 2.1 |
| animated AVIF, 60 frames | 647 | 1,076 | 1.7 | 61 | 17.5 |

**iOS, *estimate*.** The same compiler backend (LLVM) and the same garbage collector build the iosArm64 binary, so the ratio to C should be close to the last column: 3 to 5 for JPEG, 2.5 for WebP, 10 for AVIF. The performance cores of the iPhones of the last four years do about 2.5 to 3 times the work of this virtual CPU per second, which gives roughly 12 to 14 ms for a 1080-pixel JPEG, 20 to 25 ms for a 12 MP photo at 400 pixels, 25 ms for a WebP, 80 ms for a JPEG XL, 110 ms for an AVIF, and 300 ms for a 12 MP HEIC without hardware, which the system decodes in a few tens of milliseconds. I had no Apple machine to check.

Two things are different on native and matter to the design. Debug builds are 4 to 6 times slower than release builds (the owner's measurement, `docs/limits.md:585`), so a developer sees slow images in every debug run on iOS and in the simulator. And an allocation that fails ends the app, so the memory limits of section 3 have to hold before the decode starts.

### 4.9 Where the time goes, and what a prototype gained

**Profile.** Java Flight Recorder on the warmed-up JVM, share of the samples by the method that runs (`results/jvm-profile.txt`).

| Decode | Where the time goes |
|---|---|
| JPEG baseline | Huffman and bit reader 35 %, YCbCr to RGB 32 %, inverse DCT 25 %, chroma upsampling 6 % |
| PNG photo | DEFLATE (ArchiveKodec) 59 %, row filters 35 %, expansion to ARGB 4 % (on ART it dominates, 4.2) |
| WebP lossy | boolean decoder and coefficients 44 %, loop filter 24 %, YUV to RGB with upsampling 10 %, transforms 9 % |
| WebP lossless | prefix codes read bit by bit 46 %, bit reader 23 %, predictors and colour transforms 23 % |
| AVIF | symbols and coefficients 39 %, transforms 14 %, YUV to RGB **in `Double`s** 13 %, intra prediction 10 %, loop filter 9 % |
| animated AVIF | inter prediction 30 %, CDEF and loop filter 24 %, YUV to RGB 17 % |
| HEIC | CABAC and residuals 41 %, YUV to RGB 17 %, inverse transform 16 %, SAO filter 10 %, intra prediction 8 % |
| JPEG XL | colour conversion and rounding 38 %, edge-preserving filter 16 %, coefficients 14 %, inverse DCT 12 %, smoothing 11 % |
| GIF | LZW (ArchiveKodec) 81 % |

**Prototypes.** I changed copies of three decoders and the area filter. The pixels are identical on all bench files (91 decodes at full size and at a third, compared by checksum); I did not run the repository's own test suites on them. Patches: `prototypes/*.py`; timings: `results/prototypes.tsv`. Milliseconds before and after:

| Prototype | JVM | ART, JIT | ART, AOT |
|---|---|---|---|
| **PNG**: plain loops instead of a boxed lambda per pixel, filters without a border test per byte | screenshot and photo unchanged, alpha photo 196 to 231 → 187 to 191 | screenshot 95 to 99 → **28 to 30**, photo 103 to 110 → **65 to 68** | screenshot 104 to 112 → **31** |
| **WebP lossless**: 8-bit lookup tables for the prefix codes, 32-bit refill, no arrays per pixel in the predictors | photo 96 to 136 → **60**, screenshot 10.3 → **8.4** | photo 163 to 251 → **60**, screenshot 17.9 → 15.0 | photo 160 → **58** |
| **JPEG baseline**: bit buffer in locals, a shortcut for flat blocks, one range test per pixel instead of six | 19.2 → 18.8, 12 MP 155 → 156 | 24 → 24, 12 MP 192 → 193 | 25.6 → 24.6 |
| **Area filter** (4.4) | 26 → 10 to 20, 48 to 74 → 23 to 32 | not measured | not measured |
| **Area filter without `Long`**, on Kotlin/JS (4.6) | in Node: about 1,000 → **15** | | |

What this says:

* **PNG and lossless WebP have large, cheap gains.** Both were written for clarity, and a day each brings a factor of 3 on ART.
* **JPEG has none.** The textbook tricks for the entropy decoder changed nothing on either runtime. What remains is arithmetic on pixels (inverse DCT, colour conversion and upsampling, 63 % of the time), which libjpeg-turbo does 16 or 32 at a time with SIMD. Kotlin has no portable SIMD, so **expect JPEG to stay 3 to 4 times slower than libjpeg-turbo** unless the platform's decoder does it. That is the strongest argument for a platform decoder as the first choice for JPEG on Android and iOS.
* **AVIF and HEIC share one slow function.** `AvifColor.convert` (`avif/AvifColor.kt:204-340`) takes 13 to 17 % of both: it does each pixel in `Double`s with four table lookups per chroma sample and a rounding to 16 bits. A fixed-point version for the common case (8 bits, 4:2:0, BT.601 or BT.709) would bring about 10 % on both (*estimate*). It has to stay within one level of libavif, which the tests allow.
* **AV1 residuals are `LongArray`s** (`avif/Av1Transform.kt:312`). 32 bits are enough for 8 and 10-bit pictures. `Int` would help every platform a little and Kotlin/JS a lot.
* **JPEG XL** widens each `Float` to `Double` in its two filters and rounds back (`jxl/JxlFilters.kt:102-125`, `:162`). For a small target the 1:8 picture alone would be enough (gap 10), which beats any tuning.
* **WebP lossy**: the boolean decoder loads one byte at a time and keeps its state in fields (`Vp8Decoder.kt:90-150`). libwebp loads 56 bits. I expect 10 to 20 % (*estimate*), not a factor.

### 4.10 How to rerun

`B` is the bench folder. For the `java` runs, unset `JAVA_TOOL_OPTIONS` and `_JAVA_OPTIONS`.

| What | Command |
|---|---|
| test images | `$B/harness/make-images.sh $B` (already made, checksums in `results/images.sha256`) |
| JVM steady state, all or by a regex on "library op file" | `$B/harness/jvm/run-steady.sh $B out.tsv 'ik full fjord-1080-base'` |
| JVM cold start, smallest heap, profile | `run-cold.sh $B out.tsv 15 8`, `run-heap.sh $B out.tsv`, `profile.sh $B out.txt full:fjord-1080.png:1080x1350`, in the same folder |
| one JVM case by hand | `java -Xms2g -Xmx2g -Ddims=1080x1350 -cp "$B/harness/jvm/classes:$(ls $B/harness/jars/*.jar \| tr '\n' ':')" Bench steady ik full $B/images/fjord-1080-base.jpg 5000 4000` |
| the prototypes | the same with `harness/jars-fast` or `harness/jars-fast2` instead of `harness/jars` |
| C libraries | `$B/harness/native/run-ref.sh $B out.tsv` |
| Kotlin/Native, Node | `$B/harness/native/run-kn.sh $B out.tsv linux` (or `node-js`, `node-wasm`; `FILTER='full fjord-1080.png'`) |
| Android runtime | `$B/harness/art/run-art.sh $B jit steady full /data/images/fjord-1080.png 1080 1350 3000 2500 5` (`jit`, `aot`, `int`, `fast2jit`); everything: `run-art-all.sh $B out.tsv`; needs root for the chroot |
| Chrome | `$B/harness/web/run-web.sh $B out.tsv`, also `run-skia.sh`, `run-fresh.sh` |
| sizes | `$B/harness/size/measure.sh $B out.tsv wasm js linux jvm`, then `r8.sh $B out.tsv` |
| rebuild after a change of the codecs | in `$B/imagekodec-src`, a copy of the repository with `modules/` in it (or `imagekodec-fast`, the same with `prototypes/` applied): `./kotlin build -p jvm -m imagekodec -v release`, copy the jar into `harness/jars`, for ART also `harness/art/build.sh $B $B/harness/jars $B/art-root/data/bench/bench.jar` |

## 5. Threads and cancellation

Read in the source, except where marked measured.

* **One decode uses one thread**: the caller's. No codec starts a thread or a coroutine.
* **Parts in parallel**: only the tiles of a HEIC or AVIF grid, through the process-wide `ImageKodec.setTileRunner(runner)` (`IK/TileRunner.kt`, `IK/internal/Tiles.kt:15`, used by `AvifGrid` for tiles that are independent coded items, `AvifDecoder.kt:1397-1398`). There is no runner per call, so two loaders in one process share it, and a decode cannot choose. AV1 tiles, HEVC wavefront rows, JPEG XL groups, JPEG restart intervals, JPEG 2000 and TIFF tiles all decode one after another.
* **Several decodes at once are safe.** I looked for shared mutable state in all of `imagekodec/src` and `imagekodec-heic/src`. What exists: the codec table and encoder table (`IK/codec/avif/HeifCodecs.kt:31`, `:52`, immutable maps behind an `AtomicReference`), the tile runner (`AtomicReference`), `Budget.limits` (internal, tests only, `IK/internal/Budget.kt:47`), and constant tables behind `lazy`. No cache of pixels, no pooled buffers. *Measured*: the 1080×1350 JPEG decodes 52 times per second on one thread and 194 times on four (3.7 times as many); Skia goes from 76 to 306 (4.0) (`results/jvm-extra.tsv`). Memory is the limit, not contention: four 12 MP decodes at once need four times the peak of section 3.
* **Cancellation is cooperative and partial.** The check is a plain lambda that may throw; whatever it throws comes out of the call unchanged (`IK/internal/Cancellation.kt`). With coroutines the pattern is `cancellationCheck = { context.ensureActive() }`. How often it runs depends on the format:

*Measured* on the JVM, milliseconds (`results/checks-cancel.tsv`). The last column is what a cancelled decode can still waste.

| Decode | Total | Calls of the check | Longest gap between two calls | After the last call |
|---|---|---|---|---|
| JPEG 1080×1350, baseline and progressive | 20, 38 | 128, 1,568 | 1.2 | 0.1 |
| JPEG 12 MP | 158 | 282 | 6 | 0.5 |
| PNG photo, PNG screenshot | 48, 21 | 112, 46 | 5, 2 | 2, 4 |
| **WebP lossy 1080×1350, 12 MP** | 66, 577 | **1, before the start** | | **66, 577** |
| **WebP lossless 1080×1350** | 107 | **1** | | **107** |
| AVIF 1080×1350 | 172 | 11 | 17 | 52 |
| HEIC 1080×1350 | 139 | 23 | 7 | 26 |
| HEIC 12 MP, 48 tiles | 884 | 864 | 5 | **385** |
| JPEG XL 1080×1350 | 285 | 31 | 42 | **172** |
| JPEG XL 12 MP | 2,194 | 196 | 41 | **1,679** |

* JPEG and PNG stop within a few milliseconds. AVIF, HEIC and JPEG XL check while they read the coded data, and then run the filters, the colour conversion and the final copy without a check. For JPEG XL that is 60 to 77 % of the time.
* GIF and BMP stills have no check either (`GifDecoder.kt`, `BmpDecoder.kt`). Animated GIF, PNG and WebP check after each frame (`GifDecoder.kt:169`, `PngDecoder.kt:163`, `WebpDecoder.kt:103`), animated AVIF and JPEG XL also inside a frame.
* The steps after the decode have no check at all: `downscaledTo`, orientation, conversion to sRGB, conversion of planes to ARGB. With a target 400 pixels wide the filter therefore adds its own time to the last column: 9 ms for the 1080-pixel JPEG, 33 for the phone screenshot, 2,014 in all for the 12 MP JPEG XL, and up to 107 ms between two checks for the iPhone HEIC.
* **No progress callback.** Because the check runs at regular points of the coded data for JPEG, PNG, JPEG 2000, AVIF, HEIC, JPEG XL and JPEG XR, it could carry a fraction with little work, but today it has no argument.
* **Web**: JS and Wasm have one thread, `TileRunner.Serial` is the only choice there, and no decode yields to the event loop. A decode blocks the page for its whole time (section 4.6).

## 6. Fidelity and robustness

This section is what the repository claims and tests, read in `CONTRIBUTING.md`, `docs/limits.md`, the test sources and the CI workflow. I did not rerun the oracle suites.

### 6.1 Reference decoders

| Codec | Compared with | Match claimed and asserted |
|---|---|---|
| JPEG | `stb_image` (committed vectors); `djpeg -scale` for reduced decodes; libjpeg-turbo 3.1 for 12-bit; the T.81 reference software for lossless and hierarchical | 8-bit bit-identical to stb_image; 12-bit within 2 levels where chroma is upsampled |
| PNG, APNG, GIF | ImageIO, Pillow, ffmpeg, `pngcheck`, ImageMagick, mostly through round trips | exact |
| WebP | libwebp's `dwebp` | lossless bit-identical, lossy the same pixels (a port of libwebp's scalar code) |
| AV1, AVIF | dav1d; libavif's float conversion; libheif for geometry | samples identical to dav1d, film grain included; RGB within 1 level |
| HEVC, HEIC | the 211 HEVC_v1, RExt and SCC conformance streams; libde265, libheif | every stream's MD5; samples equal to `dec265` |
| JPEG XL | libjxl 0.11 | lossless exact, lossy to the nearest 8-bit value (port) |
| JPEG 2000, HTJ2K | OpenJPEG | exact for reversible |
| JPEG XR | jxrlib | same samples (port) |
| ICC | Little CMS 2 | within 1 level at 8 bits, every intent |
| PQ, HLG to SDR | libplacebo's curve | BT.2390 at 203 nits |

An oracle test skips silently when its tool is missing. CI sets `IMAGEKODEC_REQUIRE_ORACLES=1` and builds the tools at pinned versions, so there they cannot skip.

A consequence for our own tests: **JPEG output differs from the platform's by design.** stb_image's inverse DCT and chroma upsampling are not libjpeg-turbo's, so a screenshot test that compares ImageKodec with `BitmapFactory` or Skia needs a tolerance.

### 6.2 Damaged and cut-off files

* A JPEG gives a picture as soon as its first scan header is whole. What is missing stays gray in a baseline file and is softer in a progressive one ("Unreleased" in the changelog, #209). Every other format throws `ImageDecodeException` on a cut-off file. Measured in section 4.7.
* A decoder must fail as an `ImageDecodeException`; `SECURITY.md` calls anything else, including a decode whose time is unrelated to the input, a bug to report privately.
* Size refusals are their own type, `ImageTooLargeException`, so a loader can tell "too large" from "broken".

### 6.3 Fuzzing

`FuzzTest` (755 lines, in the common tests, so it runs on every target) mutates a corpus with fixed seeds in CI and with a seed from the date, times four rounds, once a week (`.github/workflows/fuzz.yml`). The HEVC module has a suite of its own. A failure prints its seed. It is mutation fuzzing without coverage feedback: no libFuzzer or Jazzer harness exists. A format that is not in the corpus is not fuzzed.

### 6.4 Openness about limits

Very good. `docs/limits.md` (about 700 lines) lists what each codec refuses, `probe` predicts the refusal (`isDecodable`, `unsupportedReason`) from the header, and the messages name the feature. This lets a loader decide between ImageKodec and the platform decoder before it decodes anything. `probe` checks declared features, not the data, so a damaged file still probes as decodable.

## 7. What `imagekodec-compose` and `imagekodec-coil` do today

Short names: `C/` is `imagekodec-compose/src/io/github/yuroyami/imagekodec/compose/`, `K/` is `imagekodec-coil/src/io/github/yuroyami/imagekodec/coil/`.

### 7.1 `imagekodec-compose` (740 lines)

* **Input** is a `ByteArray` the caller already has, or a `KiteBitmap`. No fetching, no cache.
* **Threading**: `produceState` plus `withContext(Dispatchers.Default)` (`C/KiteImageComposable.kt:263-275`), the check is `ensureActive()`. Nothing limits how many decodes run at once. On JS and Wasm `Dispatchers.Default` is the page's only thread.
* **Size**: a layout modifier records the constraints, and nothing decodes before the first layout (`:255-261`). A still then decodes with `decodeDownscaledTo` at the size it is drawn at (`:197-206`) and decodes again when its box grows (`:294-298`). `DrawBounds.sizeFor` (`:152-166`) maps the six built-in `ContentScale`s to a target size.
* **Colour**: `ColorTarget.Srgb()` by default. **Orientation** is applied.
* **Animation**: `decodeAnimationFrames` converts every frame to an `ImageBitmap` and **keeps them all** (`:212-225`). The player (`C/KiteAnimatedImage.kt`, `play`) follows elapsed frame-clock time, skips late frames, sleeps until 12 ms before the next frame is due and calls `prepareToDraw()` on the next one. The frame index is composition state, so each frame recomposes `FramePlayer` and builds a new `BitmapPainter`.
* **Hand-off**: `KiteBitmap.toImageBitmap()` wraps the `IntArray` in KiteCanvas' `PixelBuffer` as straight ARGB and converts (`C/ToImageBitmap.kt` and its `android` and `skiko` actuals). On Android that is `Bitmap.setPixels` into an `ARGB_8888` bitmap, on Skiko targets a premultiply and copy in 256 KiB bands. The `IntArray` and the platform bitmap exist together for a moment: 8 bytes per pixel.
* **No loading state**: there is no placeholder, no error slot, no crossfade. Failure only calls `onError`.

### 7.2 `imagekodec-coil` (808 lines)

* **`KiteImageDecoder`** is a Coil `Decoder`. The factory peeks at 64 KiB, up to 16 MiB for a HEIF `meta` box, walks all WebP chunks, and claims the file only when `probe` says it is decodable (`K/KiteImageDecoder.kt:239-281`). Otherwise Coil's own decoder gets it.
* It reads **the whole file into a `ByteArray`** (`:91`), outside the permit, then decodes under a `Semaphore` that the decoders of one factory share, 4 by default (`:92`, `:237`).
* Stills other than PNG go through `decodeDownscaledTo` with Coil's target size (`:102-113`), PNG and animations through `decodeAnimationFrames` (`:115-137`), again with all frames kept as `ImageBitmap`s.
* **Caching**: results are ordinary Coil images. An animation is shareable, so the memory cache keeps it, when its frames fit in 64 MiB (`:187-188`); larger ones decode again on every visit.
* **`KiteAsyncImage`** exists because Coil's `AsyncImage` cannot play a `KiteAnimationImage`. It repeats much of `AsyncImage` and leaves out crossfade, state callbacks for loading, and content slots (`K/KiteAsyncImage.kt:76-80`). It looks the memory cache up in composition, so a cached image shows in the first frame.
* **No platform views**: `KiteAnimationImage` has no `Drawable` or `UIImage` that animates.

### 7.3 What a new loader can reuse, and what it should replace

| Piece | Verdict |
|---|---|
| Codecs, `probe`, `decodeDownscaledTo`, `readMetadata`, `framesThatFit` | reuse as they are; on the web not in the page's own bundle, not even `probe` (8.3) |
| `KiteBitmap.toImageBitmap()` and KiteCanvas' `PixelBuffer` | reuse on Android, iOS and desktop; replace on the web (section 4.6) |
| `DrawBounds.sizeFor`, `DecodeUtils`-style target size | reuse the idea; it is `internal` |
| The timing rules in `play` (elapsed time, skip late frames, wake early) | reuse the rules, but read the frame index in the draw phase instead of in composition |
| Keeping every frame of an animation | replace by a player that decodes a few frames ahead into a KiteCanvas `LiveImage` (7.4); needs the pull API of section 9 |
| The decode semaphore | replace by one scheduler with priorities, per-format cost and memory accounting |
| Reading the whole file into a `ByteArray` | needed by the API today; replace once input can be streamed |
| `KiteImageDecoder` for Coil | leave where it is. It is a migration path: an app can use our codecs under Coil first |
| `KiteAsyncImage` | replaced by the new loader's composable |

### 7.4 What KiteCanvas and KiteCore add

Read in the clones (KiteCanvas 0.4.0; ImageKodec still depends on 0.2.2).

| Piece | For the loader |
|---|---|
| `LiveImage` (`kitecanvas-pixels-compose/src/LiveImage.kt:35`, experimental) | **The output of an animation player.** One platform image takes new frames from any thread, and only the draw runs again, without recomposition. It holds at most three buffers of the frame's size. `write(width, height) { target -> … }` hands out its premultiplied staging buffer, so a decoder with row output (gap 3) could fill it directly. On the web it needs the bulk copy first (4.6). |
| `toImageBitmap`, `toAndroidBitmap(reuse)`, `toCGImage`, `toSkiaBitmap`, `asBufferedImage` | The hand-off for Compose and for platform views, one copy each. Always 8-bit sRGB: no hardware bitmap, no `RGBA_F16`, no Display P3 (gap 9). |
| `kitecanvas-surface` with `PixelSurfaceClient` | A native surface for large animations, on the web a canvas of its own. |
| `kitecanvas-vector` | Fills, strokes, gradients, clips, masks and blend modes in plain Kotlin on 21 targets (`docs/vector.md`). The base for an SVG decoder with the same pixels everywhere. It lacks the XML and CSS parser, text (it has no fonts) and filter effects. |
| KiteCore: `ioDispatcher`, `WeakRef`, `retryWithBackoff`, `runCatchingCancellable`, `parallelMap` | Usable as they are. 8 targets: JVM, Android, iOS, macOS, JS, Wasm. |
| KiteCore: `SingleFlight` | **Not fit for sharing one download between several images.** The first caller runs the work in its own coroutine. When that caller is cancelled, the others start again from zero (`coroutines/Sync.kt:69-74`, `:103`). A loader needs a shared job that ends when the last waiter leaves. |

## 8. Costs of depending on it

### 8.1 Targets and versions

| Module | Targets |
|---|---|
| `imagekodec`, `imagekodec-heic` | 21: jvm, android, iosArm64, iosSimulatorArm64, iosX64, macosArm64, tvosArm64, tvosSimulatorArm64, watchosArm64, watchosDeviceArm64, watchosSimulatorArm64, androidNativeArm32, androidNativeArm64, androidNativeX64, androidNativeX86, linuxX64, linuxArm64, mingwX64, js, wasmJs, wasmWasi |
| `imagekodec-compose`, `imagekodec-coil` | 7: jvm, android, iosArm64, iosSimulatorArm64, macosArm64, js, wasmJs |

* **Kotlin 2.5.0** (`library.module-template.yaml`). Klibs written by 2.5.0 need a consumer on 2.5.0 or newer for native, JS and Wasm. JVM and Android artifacts work from Kotlin 2.4 (`CHANGELOG.md`).
* **Compose Multiplatform 1.13.0**, Coil 3.7.0, KiteCanvas 0.2.2, all at the top of what exists today (`libs.versions.toml`). A dependency on `imagekodec-compose` can raise an app's Compose version.
* **Android**: minSdk 21, compileSdk 37.2. Consumers of the Compose and Coil modules need compileSdk 37.1 or newer (`README.md`); the core does not ask for it.
* **JVM**: class files for Java 11 (`release: 11`), built with JDK 25.
* **Dependencies of the core**: only ArchiveKodec (DEFLATE, LZW, Zstandard, LZMA, Brotli). No coroutines, no kotlinx-io, no Okio.

### 8.2 Size

Small release programs, optimised as an app would be. *Measured*; raw numbers in `results/sizes.tsv`, probes and scripts in `harness/size/`. KB is 1,000 bytes. Wasm after `wasm-opt -Oz`, JS minified with esbuild, Android dex after R8 (minSdk 26), linuxX64 as a stripped executable.

| What the program calls | Wasm | Wasm, brotli | JS | JS, brotli | dex | dex, gzip | linuxX64 |
|---|---|---|---|---|---|---|---|
| nothing | 0.3 | 0.2 | 4.8 | 1.8 | 0.8 | 0.5 | 366 |
| JPEG decoder alone (a) | 83 | 30 | 99 | 30 | 48 | 30 | 562 |
| JPEG, PNG, GIF, WebP (a) | 178 | **64** | 212 | 63 | 137 | 80 | 918 |
| the same four and AVIF (a) | 776 | 266 | | | 576 | 359 | |
| the same four and JPEG XL (a) | 364 | 128 | | | 299 | 181 | |
| `ImageKodec.probe` alone | 631 | **219** | 724 | 224 | 442 | 280 | |
| `ImageKodec.decode` | 1,141 | 386 | 1,330 | 394 | 900 | 554 | 4,338 |
| **what a loader calls** (b) | 1,198 | **404** | 1,358 | **402** | 944 | **584** | 4,471 |
| the same with `imagekodec-heic` | 1,317 | 443 | 1,498 | 440 | 1,056 | 647 | 5,088 |

(a) through an internal door that exists only in the bench copy (`BenchSizeProbes.kt`). (b) `probe`, `decodeDownscaledTo` and `decodeAnimationFrames` with orientation and sRGB. Empty cells were not built.

* **Web**: a Compose app already loads Skia, 2,403 KB with brotli (`skiko.wasm` of Skiko 0.156.1). ImageKodec adds 17 % to that.
* **Android**: 0.9 to 1.1 MB of dex after R8. Without R8, as in a debug build, all jars together are 6.3 MB of dex.
* **JVM**: `imagekodec-jvm` 2.8 MB, ArchiveKodec 1.3 MB, `imagekodec-heic-jvm` 0.39 MB, KiteCanvas 0.04 MB.

### 8.3 Can unused codecs be stripped?

**No.** `decode`, `decodeDownscaledTo`, `decodeAnimationFrames` and `probe` each reach every codec of the core through a `when` over the sniffed format (`IK/ImageKodec.kt:870-899`, `ImageProbe.kt:37`), and the per-format decoders are `internal`, so an app that only wants JPEG and WebP has no other door. Dead code elimination on JS and Wasm and R8 on Android can remove the encoders, but none of the decoders. Only HEVC is separate, as its own module behind a registry. I checked the JS output: only stubs and one 5 KB table of the JPEG encoder are left of all encoders.

What that costs (Wasm, brotli): a door to JPEG, PNG, GIF and WebP alone would weigh 64 KB instead of 386, so **five sixths of the code serve other formats**. AVIF is the heaviest with about 200 KB, JPEG XL adds 64 KB, HEVC 39 KB. In the JS output of `decode`, AV1 with the HEIF container has 29 % of the bytes, JPEG XL 15 %, ArchiveKodec 8 %, JPEG XR, JPEG 2000 and TIFF about 6 % each, JPEG 5 %, WebP 4 %, PNG 1 %, GIF 0.5 %.

**`probe` is cheap in time but not in code.** Alone it weighs 219 KB, more than half of the whole decoder, because the table of HEIF codecs that it asks names the AV1 decoder object itself (`IK/codec/avif/HeifCodecs.kt:30`). Its JS output contains the whole AV1 decoder, inter prediction and transforms included. A web loader that lets the browser decode and calls `probe` only to learn the size would pay for AV1. In the page's own bundle it should read the few header formats itself, and keep ImageKodec in the worker's bundle, loaded on demand.

### 8.4 R8

Nothing is needed. The four modules use no reflection, no `ServiceLoader`, no `Class.forName` and no JNI (searched), and the repository ships no consumer rules.

### 8.5 Licence and patents

* Apache-2.0. `NOTICE` (170 lines) also carries notices for ported code: IJG (libjpeg-turbo's reduced and 12-bit DCT), MIT (Little CMS), BSD 3-clause (libwebp, libjxl, jpegli), BSD 2-clause (jxrlib). An app that ships the library has to reproduce them, so our documentation should say so.
* **HEIC**: HEVC is covered by patent pools (`docs/heic.md`, "Patents"); Apache-2.0 grants no rights to them. ImageKodec keeps the HEVC code in its own module for this reason. A loader should do the same: an opt-in artifact, never a transitive default. On iOS, macOS and Android 9 and later the platform's own HEVC decoder is licensed by the vendor, so using it there avoids the question.
* AV1, WebP, JPEG XL and the rest are royalty-free by their owners' statements.

### 8.6 The build system of this family

The projects use the **Kotlin Toolchain** (JetBrains, formerly Amper), version 0.15.0, through the committed wrapper `./kotlin`. There is no Gradle.

* **Declaring modules**: `project.yaml` lists the modules; each has a `module.yaml` with `product: { type: kmp/lib, platforms: […] }`, `dependencies` (`//other-module`, `$libs.name`, `: exported`), and `apply:` of a shared template (`library.module-template.yaml`, `compose.module-template.yaml`). Platform sources live in `src@android`, `src@skiko`, and so on, next to `src`; aliases group platforms.
* **Settings that matter**: `explicitApi: strict`, JDK 25 with `release: 11`, `freeCompilerArgs` for a stable klib module name.
* **Tests**: `./kotlin test -p jvm|linuxX64|android|macosArm64 [-v release]`. The toolchain runs no JS or wasmWasi tests, and its wasmJs runner has a 30 s limit. The repositories link the test executables with `./kotlin task …` and run them in Node and Chrome with their own scripts.
* **Lint**: no ktlint or detekt. Strict explicit API and ABI dumps are the gate: `./kotlin check abi`, `./kotlin check klibAbi`, updated with `./kotlin do updateAbi` and `updateKlibAbi` (plugins in `build-plugins/`).
* **Docs**: Dokka through a build plugin, MkDocs for the guides.
* **Publishing**: Maven Central group `io.github.yuroyami`, from a macOS runner on a version tag, only when CI passed on that commit; `scripts/central-zip.sh` merges the per-target artifacts into one upload (`.github/workflows/publish.yml`). `./kotlin publish mavenLocal -m <module>` for local use.
* Known trouble: `./kotlin build -v release` prints a harmless "variant ignored" warning on JVM; a wasm compile that says "Key ic#… is missing in the map" needs `build/` deleted.

## 9. The gap list

Every item was checked in the code. "Matters" is from the point of view of a loader: **A** changes the design or blocks a headline feature, **B** is needed to be better than Coil, **C** is good to have. Effort is for someone who knows the codebase: S is about a day, M a week, L several weeks.

### 9.1 Overview

| # | Gap | Matters | Effort | Blocked by |
|---|---|---|---|---|
| 1 | Decode speed of the hot loops | A | S to L, per loop | nothing; pixel-exact tests exist |
| 2 | Pull-based, resumable animation decoder | A | S for GIF, WebP, AVIF, HEIC; M for APNG, JPEG XL | nothing |
| 3 | Row output into the caller's memory (premultiplied, RGBA or BGRA bytes, platform bitmap) | A | M | nothing |
| 4 | Decode off the page's thread on the web, or in slices | A | M in the loader (worker), L in the codecs (slices) | no threads in Kotlin/Wasm and JS |
| 5 | Per-format entry points, so unused codecs strip | A on the web | S to M | API design |
| 6 | Region decode for very large images | B | S (HEIF grid, TIFF, BMP), M (JPEG, JPEG 2000, JPEG XL), L (PNG), not possible without a full decode (WebP, one-picture AVIF and HEIC) | the formats themselves |
| 7 | Progressive output | B | M (JPEG, JPEG XL) | needs 8 to be worth much |
| 8 | Streamed input, and a probe that says "send more" | B | S (probe), M (blocking source), L (true incremental) | decoders index a `ByteArray` directly |
| 9 | Wide gamut and HDR output, applying gain maps | B | M | KiteCanvas is 8-bit sRGB only |
| 10 | Smaller size inside the decoder for PNG, WebP, AVIF, JPEG XL; more JPEG ratios | B | S (PNG, via `BandScaler`), M (others) | nothing |
| 11 | Cancellation in WebP, GIF, BMP stills and in scale, turn and colour steps; progress | B | S | nothing |
| 12 | Parallel decode inside one image, runner per call | B | S (runner per call), M (JPEG restart intervals, AV1 tiles, JPEG XL groups) | nothing |
| 13 | EXIF orientation of WebP and PNG | B | S | nothing |
| 14 | Limits as parameters, and a memory estimate before the decode | B | S | nothing |
| 15 | One parsed handle instead of parsing again in every call | C | M | API design |
| 16 | Ultra HDR parameters of a JPEG | C | S | nothing |
| 17 | Changed rectangle and key frame flag of animation frames | C | S | 2 |
| 18 | `HeifCodec` out of experimental, so platform HEVC and AV1 decoders can plug in | C | S | API freeze |
| 19 | SVG, ICO | C | outside the scope of ImageKodec | |

What I expected to be missing but exists: cooperative cancellation (partly, see 11), frame-by-frame delivery (push only), reduced decode for JPEG, JPEG 2000, JPEG XR and HEIF grids, decoding a JPEG prefix, thumbnails, gain maps of HEIC and AVIF, 16-bit output, animation at a reduced size.

### 9.2 The gaps in detail

Effort notes assume that the output must stay identical to today's, which the oracle tests check. APIs are proposals.

**1. Speed of the hot loops.** All of it is internal, no API changes. 4.9 has the profile and the prototypes. In the order of return on effort:

| Change | Where | Gain | Effort |
|---|---|---|---|
| PNG expansion without a lambda per pixel | `PngDecoder.kt:817`, also `expand16` `:897` | *measured* on ART: screenshot from 95 to 99 ms down to 28 to 30, photo from 103 to 110 down to 65 to 68; nothing on the JVM | S |
| Area filter in two passes with `Int` sums | `Scaling.kt:56-109`, and `BandScaler` `:118` | *measured*: 1.3 to 2.7 times faster on the JVM, about 1,000 to 15 ms on Kotlin/JS. Every small target of every format but JPEG profits | S |
| Lookup tables for the prefix codes of lossless WebP | `Vp8lDecoder.kt:431`, `:645` | *measured*: ART 160 to 58 ms, JVM 96 to 136 down to 60 | S |
| YUV to RGB of AVIF and HEIC in fixed point | `avif/AvifColor.kt:204` | *estimate*: about 10 % of both formats | S to M |
| AV1 residuals and transforms with `Int` for up to 10 bits | `avif/Av1Transform.kt`, `Av1Cdef.kt` | *estimate*: small, but removes the JS disaster | M |
| Boolean decoder and loop filter of lossy WebP | `Vp8Decoder.kt:90`, `needsFilter2` | *estimate*: 10 to 20 % | M |
| Inter prediction of animated AVIF | `avif/Av1InterPrediction.kt` | unknown; a third of the time | M |
| JPEG | | *measured*: nothing cheap is left | L, needs SIMD |

**2. Pull-based animation decoder.** Today the decoder drives: `decodeAnimationFrames` runs from the first frame to the last and calls `onFrame` (`ImageKodec.kt:2133`, `:2152`). A player needs the opposite: decode a few frames ahead, stop, go on, loop.

* Workaround today: let `onFrame` block a dedicated thread until the player wants the next frame. This works on JVM, Android and native, costs a thread per visible animation, and cannot work on JS or Wasm. Each loop pays a whole decode again.
* The memory check counts the frames as if they were kept, even for a sink (documented at `:2126`, `GifDecoder.kt:127`, `WebpDecoder.kt:65`). A streaming player is refused a long animation that it could play in constant memory.
* Where: the loops are already forward-only state machines with one canvas. `GifDecoder.decodeAnimation` (`GifDecoder.kt:54-226`), `WebpDecoder.decodeAnimation` (`:41-117`), `AvifDecoder` (`TrackReader.next()` at `:340` already *is* a pull decoder), `PngDecoder` (`:116`, `Canvas8` at `:489`), `JxlDecoder.decodeAnimation` (`:230`). Turn the local variables into fields of a class.
* Effort: S for GIF, WebP, AVIF and HEIC; M for APNG (three canvas kinds) and JPEG XL (hidden and reference frames).

```kotlin
public fun openAnimation(data: ByteArray, width: Int = 0, height: Int = 0, applyOrientation: Boolean = false,
    colorTarget: ColorTarget = ColorTarget.Source): AnimationReader

public class AnimationReader : AutoCloseable {
    public val info: ImageInfo
    public val loopCount: Long
    public val position: Int                       // index of the frame that next() returns
    public fun next(into: KiteBitmap? = null, cancellationCheck: (() -> Unit)? = null): KiteFrame?  // null after the last
    public fun rewind()                            // keeps parsed headers and buffers
}
```

**3. Row output into the caller's memory.** Every decoder allocates a new `IntArray` with straight ARGB (`KiteBitmap.kt`, `argb.size` must equal `width * height`), and the loader then copies into a `Bitmap`, a `CGImage` or a Skia bitmap, which wants premultiplied RGBA or BGRA bytes. Peak at the hand-off is 8 bytes per pixel plus the decoder's planes; every full-size decode is garbage of 4 bytes per pixel.

* Where: JPEG already emits row by row (`forEachRow`, `JpegDecoder.kt:3095`), PNG expands row by row (`PngDecoder.kt:817`), WebP converts row by row (`Vp8Decoder.kt:1156`), HEIF by bands (`AvifDecoder.kt:1257-1334`), JPEG XL at the end. A `RowSink` below the current functions keeps `KiteBitmap` as one sink among others.
* Effort: M for the plumbing in all formats, S for each. Animation canvases and Adam7 PNG need the whole canvas anyway and would write to the sink at the end.
* With a sink, `applyOrientation` for 180° and mirror needs no second buffer, colour conversion runs in the row, and `BandScaler` (`Scaling.kt:118`) can sit between decoder and sink: this also closes gap 10 for PNG.
* On Android the sink can write into a direct `ByteBuffer` for `Bitmap.copyPixelsFromBuffer`, on Apple into the `NSMutableData` behind the `CGImage`, on Wasm into linear memory, from where Skiko's bulk copy takes 1 ms instead of 114 (4.6), on JS into an `Int32Array`, on Skiko into a `Bitmap`'s pixels.

```kotlin
public fun interface PixelRows { public fun rows(y: Int, count: Int, argb: IntArray, offset: Int, stride: Int) }
public fun decodeInto(data: ByteArray, width: Int, height: Int, alpha: AlphaKind, sink: PixelRows, …): ImageInfo
```

**4. The web's one thread.** Kotlin/JS and Kotlin/Wasm have one thread, and no codec yields. Section 4.6 has the length of the freeze.

* In the loader: run the codecs in a Web Worker from a second, small executable without Compose. It needs its own `wasm` file, and the pixels come back as a transferable `ArrayBuffer`, which Skiko's `installPixelsFromArrayBuffer` takes in 1 ms (4.6). The same family has a pattern for this in KitePlayer (`kiteplayer-web-worker`). Coil already runs the browser's decoder in a worker, so doing less would be a step back.
* In the codecs: a `suspend` or sliced decode. The JPEG and PNG loops could stop after a row of MCUs or a DEFLATE block (all the places where the cancellation check runs are possible stops), but a `suspend` call inside those loops costs speed on every target, and an explicit state machine is L for the block codecs. The worker is the better answer.
* The browser's own decoder is 3 to 12 times faster than our Wasm for what it knows (4.6), so on the web ImageKodec should be the fallback, not the default.
* **`Long` in hot loops is a gap of its own on Kotlin/JS** (4.6): the area filter takes about 70 times as long as the prototype without `Long`, and lossless WebP, AVIF and GIF take 7 to 13 times as long as the same code built as Wasm. The filter and the LZW loop are S, lossless WebP is S (the reader of prototype 4.9 with two `Int`s), the AV1 transforms are M (`Int` is enough for 8 and 10 bits).

**5. Per-format entry points.** *Measured* in 8.2: four formats would weigh 64 KB instead of 386 (Wasm, brotli), and `probe` alone weighs 219. Proposal: make each decoder reachable by itself and let the loader hold a list.

A first step that needs no new API: split the half of a HEIF codec that describes an item from the half that decodes it, so that `probe` reaches only the first (`avif/HeifCodecs.kt:30`). S.

```kotlin
public interface ImageCodec { public val format: ImageFormat; public fun sniff(head: ByteArray): Boolean; public fun probe(…); public fun decode(…); … }
public object JpegCodec : ImageCodec; public object WebpCodec : ImageCodec; …
```

`ImageKodec.decode` keeps today's behaviour with all of them. Effort: S for the objects, M for untangling: BMP and TIFF embed JPEG and PNG, TIFF embeds JPEG 2000, WebP, CCITT and JBIG2, and HEIF grids can hold JPEG tiles, so those need a registry lookup too, as HEVC has today (`HeifCodecs`).

**6. Region decode.** Needed for a zoomable viewer of images that are too large to hold (maps, scans, 100 MP photos), which Coil leaves to other libraries.

| Format | What allows it | Where | Effort |
|---|---|---|---|
| HEIC, AVIF grid | tiles are independent items | `AvifGrid`, `downscaledGrid` (`AvifDecoder.kt:1257`) picks tiles per row already | S |
| TIFF | strips and tiles with offsets | `TiffDecoder.block()` `:539` | S |
| BMP | fixed row size | `BmpDecoder.decode` `:79` | S |
| JPEG 2000 | tiles, precincts, resolutions | tile loop `JpxDecoder.kt:622`, `decodeTile` `:707` | M |
| JPEG baseline | entropy decode is sequential, but planes and IDCT can be skipped outside the region; an index of (bit position, DC predictors) per MCU row, or restart markers, makes the next tile cheap | `parse…` loop `JpegDecoder.kt:1591-1609` | M |
| JPEG progressive | needs all coefficients in memory (3 B/px); IDCT only the region | `finishProgressive` `:1682` | M |
| JPEG XL | groups of 256×256 with a table of contents, filters need a border | `JxlFrameDecoder.kt:77-149` | M to L |
| PNG | rows depend on all before them; possible with row checkpoints of the DEFLATE window | `PngDecoder.unpack` `:595` | L, or decode once into a tiled cache |
| WebP, single-picture AVIF and HEIC | prediction crosses the whole picture | | decode in full, keep in tiles |

```kotlin
public fun openRegions(data: ByteArray): RegionDecoder?   // null when the format cannot
public class RegionDecoder { public val info: ImageInfo; public fun decode(left: Int, top: Int, width: Int, height: Int, sampleSize: Int, …): KiteBitmap }
```

**7. Progressive output.**

* JPEG: `finishProgressive` (`:1682`) runs once at the end. Running it (at 1/8 or 1/4 scale it is cheap) after a chosen scan gives a preview. A prefix of the file already decodes, so a loader can fake this by calling `decode` again on a longer prefix, at the price of repeating the entropy decode from the start each time (4.7 has the numbers).
* JPEG XL: after `LfGlobal` and the LF groups a 1:8 picture exists (`JxlFrameDecoder.kt:77-149`); passes refine it.
* PNG Adam7 and JPEG 2000 layers: possible, files are rare.
* WebP and AVIF have no progressive form. WebP can show finished rows from the top; AVIF nothing.
* Effort M for JPEG and JPEG XL. Worth it only with streamed input (gap 8).

**8. Streamed input and a probe that can ask for more.** All decoders index the `ByteArray` (`ByteReader`, `BitReader`, JPEG's `State.input`).

* Step one, S: a typed result for a header that is cut off, `ProbeResult.NeedMoreBytes(atLeast)`. Today `probe` throws the same `ImageDecodeException` for a cut and for damage, so a loader has to guess a prefix size and retry. The byte counts are in 2.3.
* Step two, M: a blocking source (`fun interface ByteSource { fun read(into, offset, length): Int }`) for JPEG, PNG, GIF, WebP and TIFF, so that a file in the disk cache is not held twice (file and heap). HEIF, JPEG XL and JPEG 2000 need random access.
* Step three, L: resumable decoders. Only worth it for progressive JPEG and JPEG XL.
* A download is usually slower than the decode, so holding the compressed bytes (0.1 to 5 MB) costs little. This gap matters less than it looks, except for the disk cache and for huge files.

**9. Wide gamut, HDR, gain maps.** `ColorTarget` has two values, `Source` and `Srgb` (`ColorTarget.kt`). A P3 photo loses its colours on a P3 screen, which is every recent phone, and HDR always becomes SDR.

* Where: `internal/color/ColorManagement.kt:68` builds a conversion to sRGB; the math takes any matrix profile as its target. Add `ColorTarget.DisplayP3` (S to M, 8 bits is enough), `ColorTarget.LinearExtendedSrgb` as half floats for HDR (M: `KiteBitmap16` holds integers only).
* Applying a gain map (ISO 21496-1 math: log2 gain, weight from the display's headroom) exists nowhere in the family; M in the loader or in ImageKodec.
* On Android 14 and later the loader can pass base and map to `Bitmap.setGainmap(Gainmap)` instead and let the system apply it. That needs only gap 16 for JPEG; HEIF and AVIF maps are there today.
* Blocked by KiteCanvas for the hand-off: `PixelBuffer` is 8-bit sRGB. A wide target needs `Bitmap.Config.RGBA_F16` or an `ARGB_8888` bitmap tagged with a colour space, a `CGImage` with a P3 colour space, and a Skia `ImageInfo` with one.

**10. Smaller size inside the decoder.** Only JPEG (1/2, 1/4, 1/8), JPEG 2000 and JPEG XR shrink while they decode; HEIF grids shrink per row of tiles. For everything else a small target costs the full decode, the full bitmap and a filter pass, so it is **slower** than the full decode (4.4).

* JPEG offers 1/2, 1/4 and 1/8 only; libjpeg-turbo has every 1/8 step, so Android's `inSampleSize` path and Coil get no better there, but a direct 3/8 decode would skip the area filter's work on 1080 to 400 pixels, where the filter eats what the half-size decode saves (4.4): at exactly half size the same JPEG takes 11.8 ms instead of 19.2 (*measured*).
* PNG: feed `BandScaler` with rows as they are expanded: S, saves 4 B/px of ARGB and cache misses, not the inflate.
* WebP: the same after the loop filter, M. AVIF, single-picture HEIC, JPEG XL: the same at the YUV to RGB step, S each; `BandScaler` is already in `AvifDecoder`.
* JPEG XL: use the 1:8 picture alone when the target is that small (M). This is 1/64 of the work.

**11. Cancellation and progress.**

* `WebpDecoder.decode(data)` takes no check (`WebpDecoder.kt:34`), nor do GIF and BMP stills; `downscaledTo`, `oriented` and the colour conversion have none either. A 12 MP WebP therefore runs to its end after the user has scrolled away. Pass `cancel` into `Vp8Decoder.decodeFrame` (`Vp8Decoder.kt:582`, once per macroblock row), `Vp8lDecoder` (once per 16 rows) and the four pixel loops. S.
* Progress: give the check an argument, or add `onProgress: (Float) -> Unit` next to it. Every place that calls `cancel` knows its row and the total. S. A loader mostly wants the progress of the download, so C.

**12. Parallel decode.**

* `ImageKodec.setTileRunner` is global (`TileRunner.kt`). A loader wants to pass its own runner per call, so that one decode in a thumbnail list stays on one thread and one full-screen decode may take four. Add `tileRunner: TileRunner? = null` to the decode functions. S.
* More work to split: JPEG with restart markers (each interval is independent, `decodeScans`, `JpegDecoder.kt:2830`), JPEG's colour conversion in bands (`forEachRow`), AV1 tiles (`Av1FrameDecoder`), JPEG XL groups (`JxlFrameDecoder.kt:77-149`), JPEG 2000 tiles and code blocks, TIFF strips. M in sum; phone cameras write HEIC grids and often JPEGs without restart markers, so the JPEG XL and AV1 parts matter most.
* In a list, several images already decode at once, one per core. Splitting one image helps only the single large picture.

**13. EXIF orientation of WebP and PNG.** `probe` answers `Normal` for both whatever the EXIF says (`ImageProbe.kt:142`, `:851`). Phones and image CDNs write WebP with an EXIF orientation, browsers and Android's `ImageDecoder` honour it. `MetadataIo.orientation(ImageMetadata)` already finds the tag, but it is internal, and `ImageMetadata` has no public accessor for it. S: read the `EXIF` chunk in the two probes. This is a visible bug for a loader that replaces Coil, so do it first.

**14. Limits and memory before the decode.**

* The ceilings are constants (`internal/Budget.kt`): 2^28 pixels, about 1 GiB of ARGB. An Android app with a 256 MiB heap dies long before. A loader can compare `ImageInfo.width * height` with its own budget after `probe`, which covers stills, but it does not know the codec's working memory (section 3).
* Proposal: `ImageKodec.estimateDecodeBytes(info, width, height): Long` from the table of section 3, and `DecodeLimits(maxPixels, maxFrames, maxWork)` as a parameter. S.
* On native and Wasm a failed allocation ends the process or the module: neither can catch it. The estimate is the only protection there.

**15. A parsed handle.** Each call sniffs and parses from the start: `decodeDownscaledTo` runs `detect` twice, `probe` once and the decoder's own header parse; `inColor` probes again to find the ICC profile (`ImageKodec.kt:802`). For JPEG and PNG this costs less than a microsecond (2.3), for a HEIF file the `meta` box is parsed several times, at 0.3 ms for an iPhone photo. `ImageKodec.open(data): ImageSource` with `info`, `metadata`, `thumbnail()`, `decode(…)`, `animation()`, `regions()` would be a cleaner base for gaps 2, 6 and 10. M, mostly API design.

**16. Ultra HDR parameters.** For a JPEG the gain map's bytes come back (`UltraHdr.kt:49`), but not its parameters (min and max log2 gain, gamma, offsets, capacity) from the `hdrgm` XMP or the ISO 21496-1 segment. HEIF maps have them parsed (`HeifGainMap`). S.

**17. Animation details.** `KiteFrame` has a full canvas and a delay, no changed rectangle, no key-frame flag. A player could skip uploads for small changes and seek without decoding from the start. S once 2 exists.

**18. Platform decoders behind the HEIF container.** `HeifCodecs.register` replaces the codec of an item type (`HeifCodecs.kt:33-42`), so a session backed by `MediaCodec` or VideoToolbox could decode HEVC or AV1 tiles while ImageKodec does the container, grids, alpha, colour and gain maps. The interface is an opt-in experimental API and hands planes over as `ShortArray`s. It is process-wide, like the tile runner. S to stabilise, M per platform to implement.

**19. Not ImageKodec's job, but a loader needs it**: SVG (Coil has a module; `kitecanvas-vector` could draw it, 7.4), ICO and CUR for favicons on the web and desktop, video frames, BlurHash and ThumbHash, a disk cache format. For the last one the encoders help: QOI-like speed is not available, JPEG or lossless WebP are (docs/encoding.md has the owner's timings).

### 9.3 Order of work

1. For the first release of a loader: 13 (orientation), the first three rows of 1 (PNG, area filter, lossless WebP), 2 (pull animation), 11 (WebP cancel), 12 (runner per call), 14 (estimate). All S or small M, none blocked. In KiteCanvas: the bulk copy to Skia on the web (4.6).
2. For "clearly better than Coil": 3 (row sinks), 5 (codec objects), 9 (P3 and gain maps), 6 for HEIF, TIFF and JPEG.
3. Later: 7 and 8 together, 6 for the rest, 4 as a worker in the loader.

## 10. What ImageKodec makes possible that Coil cannot do

Coil facts are from its source at a03f872 (3.8.0-SNAPSHOT, 23 December 2026). "Coil decodes with" matters most here:

| Platform | Coil decodes stills with | Animated images | Video frames |
|---|---|---|---|
| Android 10 and later | `ImageDecoder` (`StaticImageDecoder.kt`) | with `coil-gif`: GIF, animated WebP, animated HEIF from Android 11 (`AnimatedImageDecoder.kt`, `decodeUtils.kt`); not animated AVIF, APNG, JPEG XL | `coil-video`, Android only |
| Android before 10 | `BitmapFactory` | the same from Android 9, below it GIF through `Movie` | same |
| Desktop JVM, iOS, macOS | Skia through Skiko, full size, then a draw with **nearest-neighbour** sampling (`SkiaImageDecoder.kt`, `utils.nonAndroid.kt:24-73`) | **first frame only** | none |
| Web (JS, Wasm) | the browser's `createImageBitmap` in a Web Worker, resized with `resizeQuality: 'high'` (`WebWorker.kt`, `SkiaImageDecoder.jsCommon.kt`) | **first frame only** | none |

`coil-gif` and `coil-video` have only an Android source set (`src/main`), so everything animated is an Android feature in Coil.

### 10.1 On every platform

* **Animated images outside Android**: GIF, APNG, animated WebP, AVIF, HEIC and JPEG XL play on desktop, iOS, macOS and the web from one code path, at a reduced size, with the same timing rules. This is the biggest visible difference on four of five platforms.
* **One format list**: JPEG XL, JPEG 2000, JPEG XR, TIFF (multi-page) decode everywhere, AVIF and HEIC too (HEIC with the opt-in module). `probe` tells before the decode whether the file will work and why not.
* **The same pixels everywhere**, so one set of screenshot baselines serves all targets, and a server or CLI (linuxX64, mingwX64, wasmWasi) can produce the thumbnails that the app shows.
* **Metadata as data**: size, frame count, colour profile, EXIF, XMP, orientation from the same bytes on every platform, without `ExifInterface`. A loader can expose it with the result.
* **Instant previews from the file itself**: the EXIF thumbnail of a camera JPEG and the `thmb` item of a HEIC decode without touching the main picture (`decodeThumbnail`).
* **A cut-off JPEG decodes**, so a progressive JPEG can sharpen while it downloads (repeating the work, 4.7). Coil shows nothing before the last byte.
* **HDR and 10-bit pictures are tone-mapped by a documented curve** instead of whatever the platform does, and gain maps of HEIC and AVIF come out as data.
* **Encoders**: the loader can write a resized WebP, AVIF or JPEG into its disk cache, or export what it shows, with no platform API. Coil's disk cache holds only the bytes it downloaded.
* **SVG with the same pixels everywhere** is within reach through `kitecanvas-vector` (7.4), but needs a parser and an answer for text.
* **Limits that hold**: a refusal is typed (`ImageTooLargeException`) and happens before the allocation.
* **Work stops when the user scrolls away**: JPEG and PNG decodes stop within a few milliseconds, the others in part, WebP not yet (section 5). Coil cannot interrupt a platform decode: `BitmapFactoryDecoder` only interrupts reads of the source, `StaticImageDecoder`, Skia and `createImageBitmap` run to the end.

### 10.2 Android

* AVIF below Android 12, HEIC below Android 8, and on every version: animated AVIF, APNG, JPEG XL, JPEG 2000, TIFF.
* The same colour handling on every API level.
* For JPEG, PNG and WebP the platform is faster (section 4) and can decode straight into a hardware bitmap. The advantage there is features, not speed.

### 10.3 iOS and macOS

* Coil has no HEIC there at all, although HEIC is what the iPhone camera writes, and no AVIF or JPEG XL. I checked the binaries of Skiko 0.156.1: the iOS library contains Skia codecs for JPEG, PNG, GIF, WebP, BMP, ICO, WBMP and DNG and no others, the macOS and Linux libraries have no HEIF, AVIF or JPEG XL code either, and Skia's bridge to Apple's ImageIO is linked in but never called by Skiko.
* Thumbnails: a 12 MP photo decodes at 1/8 inside our decoder and never exists at full size: 1.8 MB allocated instead of 48 MB, and with an area filter instead of nearest-neighbour sampling.
* The system's ImageIO would be the faster choice for HEIC and JPEG (hardware). A loader can use it behind the same interface and keep ImageKodec for what it lacks.

### 10.4 Desktop JVM

* Everything of iOS, plus it works without a native library, on any architecture that has a JVM, headless.
* Parallel HEIC tiles: 12 MP in 352 ms (705 with one) with four threads.

### 10.5 Web

* **HEIC in Chrome and Firefox**, which phones produce and no browser but Safari shows. TIFF, JPEG 2000 and JPEG XR anywhere, AVIF and JPEG XL in browsers that lack them. Chrome 159 itself decodes AVIF and JPEG XL (4.6), so on the web those two are no argument any more.
* Animated images. Coil shows the first frame, because `createImageBitmap` returns only that. Where WebCodecs' `ImageDecoder` exists it is the better source of frames (1 to 4 ms per frame, under 1 ms of it on the page's thread, 4.6); ImageKodec covers the browsers without it.
* The price is speed and the page's thread: 3 to 12 times the browser's time in Wasm, and up to 76 times for a full decode on Kotlin/JS (4.6). The browser's decoder has to stay the first choice.
