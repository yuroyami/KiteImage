# Coil 3 study, slice 5: Coil from the outside

What Coil's users ask for, complain about and leave it for; what rival libraries do that it does not; what has been measured; what follows for our design.

Date: 2026-12-25. Coil read at commit a03f872 (2026-12-23, 3.8.0-SNAPSHOT). Latest release: 3.7.0, 2026-12-08.

## 0. How to read this

**Notation**

- `#123` is https://github.com/coil-kt/coil/issues/123 (issues and pull requests share the numbers). `disc. #123` is https://github.com/coil-kt/coil/discussions/123.
- `owner/repo#123` is https://github.com/owner/repo/issues/123; GitHub redirects it when the number is a pull request.
- `SO 123` is https://stackoverflow.com/questions/123.
- After its first mention a repository is also written without its owner: `siskin#257`, `glide#5117`.
- `R58 C14` means 58 reactions and 14 comments on 2026-12-25.
- Paths that start with `coil-` are in the repository of Coil. Paths that start with a library's name (`sketch/`, `glide/`, ...) were read in the repositories that `README.md` lists.
- **[source]** I read it in code. **[single]** it rests on one comment or one report. **[extract]** the page was not readable and I saw only a search result's extract. **[inference]** my own conclusion.

**What was read**

- All 1,103 issues and 2,320 pull requests of coil-kt/coil through GitHub's search API (titles, bodies, reactions, states; saved in `issues/coil/`). By opening date: 451 issues in 2019-2021, 259 in 2022-2023, 393 in 2024-2026. 50 are open; 250 were closed as "not planned". Comments are not in that API; I read them on the web page for the issues that matter (about 70).
- The list of about 300 discussions by votes, and the top ones in full.
- 202 Stack Overflow questions tagged `coil`, through the Stack Exchange API.
- Source and docs of 15 rival libraries, cloned.
- About 90 pull requests and issues in *other* repositories in which an app team wrote about working around Coil, moving to it or moving away from it.

**How far to trust it**

- Quotes from issue comments were read through a page reader that was asked for the exact words, because the API gives no comments. Quotes from titles, descriptions, docs and source code were compared with the raw text by script.
- Reactions are few. Only 11 open issues have more than 5. So I count repeat requests, comments, discussions, Stack Overflow views and what app teams built for themselves as well.
- Theme counts come from regular expressions over titles and bodies. They are good for ranking, not for exact numbers.
- The reports from other repositories were found by searching GitHub for "coil" plus a symptom. That shows what goes wrong and how often it was found independently. It cannot show what share of apps is affected. Many of the repositories are small; the better known ones are SimpleX Chat, Amethyst, Metrolist, NuvioMobile, Session, Bitwarden, NewPipe, Jellyfin and Home Assistant.

## The eleven findings that should shape the design

1. **Outside Android, Coil's decoding is weak, and app teams are replacing it.** On iOS, macOS, desktop JVM and Linux it reads the whole file into the heap, decodes at full size, then shrinks with nearest-neighbour sampling; nothing limits parallel decodes and nothing reacts to memory warnings [source]. Between September and December 2026 seven apps independently replaced the shrinking step, and since May 16 repositories wrote their own animated-image player or filed the gap (A2.2). No other KMP loader does it properly either.
2. **Features alone do not win.** Sketch already has most of what Coil refuses (low-res request, processed-image disk cache, `Res.drawable`, progress, animated images on every platform, HEIF/AVIF on iOS, `restart()`), and has 2,412 stars to Coil's 11,980. I found three moves from Coil to it. What it lacks is a migration guide, proof of speed, and trust (B2.1, C6).
3. **The two oldest wishes are one missing idea.** A placeholder that goes through the pipeline (#37, R58) and a low-res image first (#27, R33), an image URL as error fallback (SO 68727567, 27,211 views) and "show the cached one, then refresh" (disc. #1175) all need a request that can deliver more than one image. Coil's pipeline is "built around returning one drawable per request".
4. **Coil is the only mature loader that does not share identical running work by default** [source, eight rivals checked]. Its opt-in strategy is experimental and never shares the decode.
5. **Coil's disk cache surprises people.** By default it ignores HTTP rules and never expires anything, a 404 included: six projects found the permanently missing image on their own within three months. With the rules switched on, a failed refresh fails the image although the old copy is still on disk, and "offline" is noticed only on Android (A2.4).
6. **Memory rules change on 2027-02-15.** Google Play then judges bitmap memory in the background, and Google's own table lists Coil 3 as "0% evicted" (A4.3). Clearing the cache is not enough: images still held by views count too.
7. **Coil falls back to the original size when it has no bounds; Glide falls back to the screen size.** The only recent controlled study I found measured the result: 625 to 715 ms against 193 to 258 ms (C5.1).
8. **Zoom on top of a loader keeps breaking.** Telephoto has at least 17 issues whose cause is that it opens the source a second time behind Coil's back (B2.8). Region decoding belongs inside the loader.
9. **Toolchain jumps hurt.** Coil 3.5 pulls in the Kotlin 2.4 standard library, 3.7 needs compileSdk 37.1, minSdk 24 and Compose Multiplatform 1.13. I list 14 projects that pinned, reverted or postponed a Coil version for that between June and December 2026 (A2.3).
10. **Coil has real strengths that KMP rivals mostly lack**: a test artifact, HTTP revalidation, lint rules, the widest choice of platforms, and good docs with a migration guide (A3). Losing one of them would cost more than most new features bring.
11. **There is no independent, current benchmark.** The one public comparison with a current Coil comes from a rival and ran on an emulator and a desktop JVM (C5.2). Nothing compares Coil 3 with Glide 5, and nothing covers a real phone, iOS or the web. Whoever publishes a reproducible one sets the terms.

---

# Part A. The voice of Coil's users

## A1. The most wanted features

### A1.1 Open, by reactions

| Issue | R / C | Opened | What is asked | State and what the maintainer said |
|---|---|---|---|---|
| #37 | 58 / 14 | 2019-08 | Transform the placeholder and error images (round corners, circle) as the result is | "I'd like to add this eventually as part of supporting chaining requests (similar to this issue #27)", "I haven't settled on an API yet, though." (2020-01-07). Nothing since. Repeats closed as not planned: #1568, #1936, #3285. Users: "so long time never update, lose hope." (2021); one moved to Glide over it (Dec 2021); one needs it for app widgets |
| #2812 | 55 / 11 | 2025-01 | `Res.drawable.x` as a compile-safe model | "I think it should definitely be a separate `coil-compose-resources` artifact." (2026-12-08). PR #3716 (2026-12-16) is open. Expect it in 2027. Related: #2077, #2345, #2833, #3257 |
| #27 | 33 / 24 | 2019-08 | A second URL as placeholder: small image first, then the full one | 2019: "would add a decent chunk of complexity to `RealImageLoader`", "not sure I'd want to add this in". Users: "This feature is the only thing keeping me using Glide for bigger projects." (Nov 2021); "This is the only feature I'm waiting to migrate from Glide" (Jan 2025); "is this even in plan ?" (Jun 2026). Repeats: #952, disc. #1087, disc. #1615 |
| #2347 | 25 / 15 | 2024-07 | Animated images on iOS and the other non-Android targets | Help wanted; a user put a $60 bounty on it (Nov 2025). Draft PR #3670 by the maintainer, no date (A4.1). PR #2594, the first attempt, has 24 reactions of its own |
| #605 | 19 / 10 | 2020-12 | Play a short MP4 like a GIF | "I don't have plans to work on this so someone else will need to implement this." (2024-11-21) |
| #132 | 17 / 11 | 2019-09 | Retry by itself when the network returns | Leans against it (2025-08-11) |
| #940 | 14 / 7 | 2021-10 | Progressive JPEG and incremental WebP | Wants Coil to stay "100% Kotlin code" without native code, so only as an external extension. "help wanted" was removed again |
| #2779 | 8 / 3 | 2025-01 | A placeholder changes the `ContentScale` of the final image | Possibly fixed in 3.4.0 by PR #3175; one user could not reproduce it any more on 2026-04-20 [single]. The family is large: #1505 (open), #1688 (open), #3234 (open), #2715, #2728 |
| #2742 | 7 / 7 | 2024-12 | AVIF on all platforms | "if there's enough demand"; "I'm hoping Skia adds support for AVIF". Repeats: #2982, #2419, #3715 |
| #1213 | 7 / 5 | 2022-03 | The original image size in the result | No answer in almost five years. Repeats: #1078, #1890 |
| #1908 | 6 / 0 | 2023-10 | Opened by the maintainer: placeholder and error painters only change on a state transition | Three open PRs (#3364, #3426, #3510), one duplicate in July 2026 (#3477) |

Smaller ones that are open and useful to know: #1920 own file names in the disk cache (R5); #1505 painter without intrinsic size resets the content scale (C9); #1688 layout size taken from the placeholder (R3); #2670 memory cache lookup before the interceptors (R2); #2630 atomic access to a request's disk cache entry (R1); #3348 a signature for disk cache entries (PR #3363); #1197 memory cache for drawables that are not bitmaps; #1951 disk cache on the web; #3473 crossfade between two pieces of data; #3705 and #3718 memory defaults (December 2026).

### A1.2 Declined: the gaps Coil has decided to leave

These matter most. The wording is the maintainer's; dates are of the comment.

| What | Issues | Reason given |
|---|---|---|
| Disk cache for the decoded or transformed image | #1959, #2926, #2809, disc. #1733 | "adds complexity to build and maintain" |
| Zoom and tiles for large images | #1833 | "outside the scope of this library as it introduces a lot of constraints"; go to Telephoto |
| Own decoders in general | #1405 (animated SVG, 2022-08), #940 | Coil does not implement its own decoders; it hands the data to the platform |
| HEIC outside Android | #2318 (2024-06) | "HEIC is a complex format and adding support for it on all of Coil's platforms would be a large task." |
| JPEG XL, .ico, resvg | #1903, #2919, #1464, #2369 | External libraries |
| Vector XML from a URL | #2925 (2025-04-28) | "In an effort to keep Coil small and modular, I think this is a good candidate for a custom `Decoder`." |
| Fonts in SVG | #2394 (2024-07-25) | "this isn't something Coil can support" |
| Metadata from the decoder in the result | #3174 (2025-09-19) | "I'd like to avoid adding this for now as it opens up a lot of potential scope for Coil." |
| Debug mark for the source, as Picasso has | #1456 (2022-09-18) | "best fit as an external library or a custom implementation"; "opinionated" |
| Download progress | #1232, disc. #1136 | "It's not possible to add simple APIs for every use case." |
| Request timeout | #3152 (C8) | "There are no plans to provide this feature in the library." |
| Pause loading while scrolling | #580, #3202 | Write an interceptor |
| Blur | #3249, #1350, disc. #1362, disc. #1604 | "There are no plans to add this functionality to Coil." |
| Scaling transformations | #617 (R8) | "I think this would fit best as an external library" |
| Refresh when a local file changes, or on a timer | #3620 (Oct 2026), #2457, disc. #2747, disc. #3021 | "I don't think this is a good fit for Coil" |
| Show stale, then refresh | disc. #1175 (8 votes) | The pipeline is "built around returning one drawable per request" |
| `coil-video` outside Android; HLS | #2943, #2145 | "there are no plans to implement this at the moment" |
| Several event listeners; default settings per component; suspending `Mapper`; open `ImageSource` | #1846, #1960, #3007, #3505 | "isn't something that's supported out of the box"; "intentional design decision"; "I don't think `ImageSource` is a class we want to open up for implementation" (2026-07-15) |
| Choose per URL or per status what is cached | #3376, #3369 | Write your own `CacheStrategy` |
| Recompose inside `AsyncImage` | #3500 (Jul 2026) | "`AsyncImage` is built to compose exactly once (for performance reasons)" |
| SwiftUI entry point | disc. #3332 (Feb 2026) | No answer |
| Glance widgets | disc. #1218 (6 votes, 2022) | No answer from the maintainer |

**What they have in common.** Five principles explain almost every refusal:

1. One request gives one image.
2. Coil does not decode; it calls the platform's decoder.
3. Core stays small, so everything else is "a good candidate for an external library".
4. Nothing opinionated, and no debug interface.
5. `AsyncImage` composes once.

A library that owns its codecs is free of number 2, and with it of the reason behind animated images, AVIF, HEIC, JPEG XL, progressive decoding, region decoding, metadata and original size. Number 1 is a design decision in the pipeline and very hard for Coil to change later without breaking its interceptors and its painter. **These two are where a lasting advantage is possible.** Principle 5 is one to copy: it is the source of Coil's Compose speed.

### A1.3 Delivered: what Coil already gave its users

| Wish | Issue | When |
|---|---|---|
| Compose Multiplatform | #842 (R141, C119, the most wanted ever) | 3.0, Oct 2024 |
| Compose | #443 (R18) | 1.3, 2021 |
| Reload after a failure | #884 (R15, C20) | `restart()` in 3.0; but `AsyncImage` gives no access to its painter (#3196, open) |
| Merge identical downloads | #1461 (R9, C16) | 3.4.0, opt-in and experimental |
| BOM, previews, screenshot tests | #806, #1327, #1910 | 2.x and 3.0 |
| Speed of `AsyncImage` | PR #2795 (R58) | 3.1.0, Feb 2025 |
| Decoding off the main thread on the web | #3226, PR #3305 (R16) | 3.4.0, Feb 2026 |

### A1.4 Other places where wishes show

**Discussions by votes**: disc. #882 flicker with crossfade in Compose (23), disc. #851 targets in Compose (9), disc. #1508 save the image from the disk cache (9), disc. #1715 previews (9), disc. #1175 stale-while-revalidate (8), disc. #1218 Glance (6), disc. #2660 ProGuard (6), disc. #1136 progress (3).

**Stack Overflow, tag `coil`** (202 questions, 695,170 views; 32 questions in 2021, 65 in 2022, 40 in 2024, 16 in 2025, 2 in 2026, so this is mostly Coil 1 and 2):

| Theme (by title) | Questions | Votes | Views |
|---|---|---|---|
| Placeholder, error, loading state | 44 | 118 | 155,805 |
| Size and scale | 22 | 80 | 102,197 |
| Caching | 24 | 89 | 79,739 |
| Image does not load | 27 | 71 | 75,561 |
| Get a bitmap out | 12 | 40 | 49,083 |
| Lag in lists (2 questions only) | 2 | 74 | 37,291 |
| Round corners, colour, transformation | 8 | 33 | 35,769 |
| SVG | 7 | 34 | 31,779 |
| Preload | 5 | 23 | 20,352 |
| Video frames | 7 | 16 | 18,187 |
| GIF | 9 | 16 | 13,906 |

Single questions with the most weight: SO 70592694 "Laggy Lazy Column Android Compose" (70 votes, 35,854 views), SO 68727567 "How to set an image URL as error placeholder" (27,211 views), SO 61892301 bitmap from a URL (19,337), SO 68908278 automatic height (18,094), SO 69388639 remote SVG (17,691), SO 69598009 preload (13,441), SO 68938351 progress bar (4,534). The Glide tag shows the same needs with more traffic: bitmap out (268,893 views), round image (213,338), progress bar (131,134 and 101,555), remove one image from the cache (120,893).

**Reading of A1.** Users of any image loader want five things that a loader's author sees as extras: a second image in place of the first or of the failed one, progress, a bitmap in the hand, the right size without thinking, and preloading.

## A2. Recurring pain

### A2.1 How often each theme comes up

Issues whose title or body matches the theme (regular expressions, approximate). One issue can count in several rows.

| Theme | All | Since 2024 | Open | Closed as not planned | Reactions |
|---|---|---|---|---|---|
| Layout, size, intrinsic size | 198 | 82 | 15 | 49 | 102 |
| GIF, animation | 137 | 36 | 4 | 28 | 89 |
| Desktop / JVM | 125 | 69 | 9 | 33 | 188 |
| Disk cache, cache control | 125 | 54 | 8 | 32 | 36 |
| Crossfade | 123 | 44 | 6 | 31 | 63 |
| Memory cache | 122 | 47 | 10 | 30 | 69 |
| SVG | 99 | 45 | 4 | 36 | 44 |
| Video | 80 | 23 | 5 | 19 | 35 |
| Transform or scale a placeholder or error | 57 | 19 | 7 | 13 | 85 |
| Headers, authentication | 51 | 21 | 0 | 10 | 11 |
| Retry, reload | 50 | 16 | 2 | 14 | 42 |
| Pixelated, blurry, quality | 50 | 27 | 7 | 10 | 44 |
| iOS | 44 | 39 | 3 | 23 | 42 |
| One device brand | 44 | 14 | 1 | 12 | 28 |
| Skiko, linkage, version mismatch | 42 | 29 | 1 | 16 | 8 |
| Widgets, Glance | 40 | 8 | 1 | 5 | 17 |
| Web (js, wasm) | 33 | 27 | 4 | 15 | 17 |
| Main thread, ANR | 31 | 13 | 2 | 11 | 12 |
| List performance | 24 | 10 | 2 | 8 | 35 |
| Flicker | 24 | 9 | 3 | 3 | 4 |
| R8, ProGuard | 23 | 12 | 1 | 6 | 23 |
| Compose resources | 15 | 15 | 4 | 6 | 76 |

By title only since 2024, the biggest groups are platform problems (49), build and linking (47), layout (32), SVG (31) and memory (29). So for Coil 3 the centre of gravity has moved **from Android runtime problems to multiplatform, build and layout problems**. That is where a new KMP library is compared first.

Themes with few reports, against my expectation: HDR and gain maps (about one real open issue, #2094), Palette (6), priority (5), progress (4), JPEG XL (2), BlurHash (2), TIFF (2), .ico (1).

### A2.2 What KMP app teams had to build themselves

This is the strongest evidence in the report, because these teams spent work on it. All reports are from September to December 2026 unless dated otherwise.

**Cause, read in Coil's source.** `SkiaImageDecoder.kt` (coil-core/src/nonAndroidMain/.../decode/) reads the whole source into a `ByteArray`, calls `Image.makeFromEncoded`, then `Bitmap.makeFromImage` (util/utils.nonAndroid.kt) draws it into the target size with `SamplingMode.DEFAULT`. In Skiko that is `FilterMipmap(FilterMode.NEAREST, MipmapMode.NONE)` (`skiko/.../SamplingMode.kt:17`). Three effects follow:

- Every image is decoded at full size, whatever size is shown.
- The shrink keeps one source pixel out of many: jagged and shimmering images.
- The limit on parallel decodes (`bitmapFactoryMaxParallelism`, 4) exists only in `androidMain`. Elsewhere decodes run without a cap on `Dispatchers.IO`.

The web target is the exception: since 3.4.0 a worker calls `createImageBitmap(..., resizeQuality: 'high')`.

**(a) Seven apps replaced the shrinking step in under four months**

| Report | What they measured or saw |
|---|---|
| homebase-id/chat-kmp#2688 (merged 2026-11-25) | "came out jagged, with shimmer on fine lines". One-pixel stripes shrunk 1.97 times pass at full contrast. By eye in the app: "Mitchell looked as jagged as the default. Mipmaps looked smooth but softer. Lanczos looked clearly best". Solution: halve repeatedly, then Lanczos; decodes above 24 megapixels run one at a time, because one 8000x6000 image took +344 MB of heap and 4.5 s on desktop |
| Xryonz/Astra#36 (merged 2026-09-18) | Against the area average, a 17-fold reduction gives error 87.5 (nearest), 84.0 (linear), 84.8 (Mitchell). Halving first, then Mitchell: from 82.4 to 1.0 for 1024 to 32 px. **Changing only the filter does not help** |
| vitorpamplona/amethyst#4482 (merged 2026-10-14) | "A 400 px avatar shown at 36 px keeps one source pixel in ~11". Added JPEG decoding at 1/2, 1/4, 1/8: a 6000x4000 photo for a feed card in "50 ms instead of 220 ms, through 1.5 MB instead of 96 MB" |
| NuvioMedia/NuvioDesktop#1247 (merged 2026-11-25) | Mipmaps, plus a cap of `(availableProcessors - 2).coerceIn(2, 8)` decodes |
| MetrolistGroup/Metrolist#6735 (merged 2026-12-23) | Linear with mipmaps, desktop and iOS |
| kira-manga/kira-app#17 (2026-09-02) | Own `HighQualitySkiaImageDecoder`, which then hid the SVG decoder because its factory accepts everything |
| teambtcmap/btcmap-app#113 (open, 2026-12-24) | Still so with Coil 3.7.0; drawing the original with `FilterQuality.High` does not fix it; they halve repeatedly |

Same symptom, not fixed: maxrave-dev/SimpMusic#3163 (2026-12-24). In Coil's own tracker: #2883 (open since 2025-03, help wanted, no word on a fix) and #2983 (open).

**(b) Memory and time of full-size decodes**

- homebase-id/chat-kmp#2559, measured in CI on the iOS simulator, one 48-megapixel photo for a 480 px thumbnail: +6 MB as JPEG or HEIC through Apple's ImageIO, **+189 MB as PNG through Coil's decoder**, +559 MB for a plain full decode.
- homebase-id/chat-kmp#1866 (2026-10-09): the app was killed seconds after a user picked 17 to 19 photos. Part of the fault was in their own code; "No concurrency cap" was another part.
- nessli420/aurora#67 (merged 2026-12-18), 330 real covers on a slow desktop machine: "Coil's Skia decoder always decodes the whole picture at full size and then scales it down." About 9 ms of work per cover, 150 to 200 ms in the slow cases. They store exact-size copies on disk (128 MB). They also measured and rejected shortcuts: Skia's 1/8 JPEG decode was off by 7.8 of 255 on average, "bucket" sizes scaled again at draw time by 13 of 255.
- #2765 (open since 2024-12): an iOS app crashes with memory warnings when a list of more than 500 images scrolls fast. `memoryCache(null)` did not help. The maintainer could not reproduce it (2025-01-13). Full-size decodes without a cap would explain it [inference, not established].

**(c) Animated images outside Android: 16 repositories, May to December 2026**

Coil shows the first frame only. `coil-gif` is Android-only. Reports: NuvioMedia/NuvioMobile#1181, CrossPaste/crosspaste-desktop#4409, homebase-id/chat-kmp#666, Plus-Mobile-Apps/chef-mate#478, simplex-chat/simplex-chat#7365, NuvioMedia/NuvioDesktop#904 and NuvioDesktop#936, botiverse/mobile#3581, Warren-93/GrassrootsFootballFriendlyHubApp#23, nisfeb/talon#83 and talon#135, vitorpamplona/amethyst#4847, marcosfariasdevops/tyba#477, HeyNaija/heynaija-mobile#49, weishiair/nodyssey#171, chrisjenx/pooltime#73 ("**No Coil:** Coil's `coil-gif` is Android-only per its docs"), matsumo0922/PixiView-KMP#263, stoatchat/for-android#169.

They all arrive at the same rules, which is a ready specification:

- Decode frames one at a time, keep at most a few. Holding all frames is ruinous: 201 frames of 480x480 take 7.2 MB with a window and 194 MB without; 2,000 frames 6.5 MB against 1,843 MB (heynaija-mobile#49). About 1 MB against 24 to 64 MB per sticker (talon#135).
- Decode at the size shown, not at the source size.
- Decode off the main thread.
- Stop when off screen or in the background; resume where it stopped.
- Treat a delay of 10 ms or less as 100 ms, as browsers do.
- Above a pixel budget, show a still image.
- Respect the system's Reduce Motion setting.

**(d) Formats that Skia cannot read on iOS and desktop.** botiverse/mobile#6443 (merged 2026-12-04): "Skia on iOS cannot decode HEIC, HEIF, AVIF, or TIFF, so picking an iPhone `.heic` photo … failed". The same in woowacourse-teams/2026-Mapmory#327, Philio/skriva#9, samuolis/domposable#143, rosuH/EasyWatermark#358, kira-manga/kira-app#16, and tyba#477 for JPEG XL. I checked the build flags of JetBrains' Skia: `skia_use_crabbyavif = false`, `skia_use_libjxl_decode = false`, and no HEIF option (`skia-jb/gn/skia.gni:51` and `:74`). Its GIF support is on for all targets (`:103`), so the claim in chef-mate#478 that iOS has no GIF codec is one unexplained report [single]; four other apps play GIFs on iOS with it.

**(e) Coil's decoder contract is hard to implement from outside.** kira-app#16: an own AVIF decoder read `Size(32, Undefined)` as a height of 0 and decoded a 32x352 image to 2x32. kira-app#17: a decoder factory that accepts everything hides all later ones. botiverse/mobile#5421: on non-Android targets, fetchers and decoders do not see the defaults set on the `ImageLoader` (Coil PR #3723, open).

### A2.3 Toolchain coupling: the freshest upgrade pain

Coil's Compose artifacts force the app to a minimum Kotlin, Compose, compileSdk and minSdk, and Coil moves these up in minor versions. Coil 3.7.0 needs minSdk 24, compileSdk 37.1, Kotlin language version 2.3, Compose Multiplatform 1.13 and Skiko 0.156.1 (CHANGELOG.md, 3.7.0). minSdk went from 21 to 24 within 2026.

- **Coil 3.5 and later pull in the Kotlin 2.4 standard library.** Reverted or pinned for that: MinhThang1009/MangaVN#118 (2026-06), code-payments/code-android-app#892 (2026-06, broke Hilt), rrbrambley/Flashcards#243 (2026-07), crlsribeiro/home-market-android#13 (2026-10), jefjesuswt/yasui#2 (2026-10), Xslx98/LRReader#208 and LRReader#214 (2026-12), aditrioka/nearyou-id#634 (2026-12), GetStream/stream-video-android#2010 (2026-12, uses 3.4.0, "the newest release built with Kotlin 2.3").
- **Coil 3.7 needs minSdk 24, compileSdk 37.1 or CMP 1.13.** Held back: WeBuddhist/WeBuddhist-android#34, torrey1028/FiberSocial#676, XKILLER2006Y/cloudstream-pro#83, Lumenol/Kreate#109, acerola-labs/acerola-reader#274 (all 2026-12), synonymdev/bitkit-android#2448 (Kotlin, Compose and Coil "have to move together").
- **Skiko mismatch.** CMP ships a new Skiko, Coil was built with another, and the build warns or fails at link time: #2771, #2799, #3382, #3392, #3488, #3553, #3691. Coil's FAQ has an entry for it and says that the warning "should not be assumed safe to ignore".
- **Build tools.** #2637 (C42, R8 missing classes; fixed), #3066 (kotlinx-datetime), #3153 (Android Studio could not read the metadata), #3530 (Ktor 3.5.1; fixed August 2026), #3585 (invalid `kotlin_module` name in release bundles; fixed 3.6.3), #3344 (mismatched Compose versions).

Kamel shows the same: its most wanted issue ever is a lower minSdk (Kamel-Media/Kamel#115, R11, C28).

### A2.4 The classes of bug that come back

| Class | Issues | Cause, as far as found | State | What to take from it |
|---|---|---|---|---|
| Jank in lists | #409 (C42), #1866 (R14, C25), #1610, #2584; SO 70592694 | Several. In #1866, items without a fixed height made the grid ask for more than 960 images at once instead of 8. Up to 3.0 also composition cost | 3.1.0 fixed the second part: PR #2795, by an engineer of Google's Compose team, made the first load 25% faster with 35% fewer allocations and reuse 40% faster with 48% fewer | A log message or lint when an image has no bounds in a lazy list |
| Image missing after fast scrolling | #3379 (open) | Reproduced by others as a delay from a slow transformation, not as a permanent blank | Open | Cancelled requests must restart in all cases; test it |
| Flicker | disc. #882 (23 votes), #2936 (open), #2959 (open), #2355, #2551, #2574, #2423 | #2936 is not explained; an explicit size stops it. #2959: content moved with `movableContentOf` flickers (PR #3671). #2138: new data shows the empty placeholder while it decodes; "expected behaviour", the user passes the current painter as placeholder by hand | Partly | The first frame must use the memory cache; the same key must never show the placeholder again; an option to keep the current image until the next one is ready |
| Placeholder changes the layout or the scale of the final image | #2779, #1505, #1688, #3234, #2715, #2728 | `CrossfadePainter` mixes the intrinsic sizes of both images | Partly fixed in 3.4.0 (PR #3175); PR #3240 open | Start and end image each keep their own scale; the layout follows the final image only |
| Intrinsic measurement | #2984 (open), #2999 (open), #3260 (open), #2573, #2686 (C13) | #2984: the request takes its size from the intrinsic pass, with an unbounded height, so a 128x240 slot gets a 128x165 bitmap (analysis in a comment, 2026-12-02). #3260: Compose's own `Image` behaves the same | Open; PR #3745 | Never start a request from an intrinsic pass |
| Fills the screen or never loads | #2349 (R3), #2186 | #2349: an empty image took all the space in the unbounded direction. #2186: a parent without a size gives zero constraints, so the request waits forever without a word | First fixed in 3.0; second "expected behavior", not planned | Tests for unbounded, zero and late constraints; a warning when a request waits for a size |
| Too small after a resize | #3196 (open) | "AsyncImage won't automatically restart the request when the density changes"; the painter inside `AsyncImage` cannot be reached | Open | Reload when the target grows; a state handle on the composable |
| Quality on Android | #2808 (open) | `ImageDecoder`, new in Coil 3, scales worse than `BitmapFactory`; "I'm going to ask the graphics team"; workaround `imageDecoderEnabled(false)`; again reported 2026-08 | Open | One decoder and one filter for all platforms |
| The platform cannot decode a valid file | #3000 (open), #3406, #2141 | "Given Coil passes the data directly to Android's native image decoders … I think this might be an Android platform issue" (#3000). Glide showed that file | Left to the platform | Own decoders remove the class |
| "Input was incomplete" | #2434, #2612 (C23) | Coil 3 before release and at 3.0 | Fixed 2024-11 | Damaged or short input: show what is there, and say so |
| SVG differs per platform | #3665, #2895 (CSS classes black outside Android), #3300, #3330 (text missing), #3009 (R2, images inside SVG missing), #2924, #3443, #2853; errors not reported #2798 | androidsvg on Android, Skia elsewhere | Not planned; #3090 (Skia on Android too) open | One SVG renderer with the same result everywhere |
| Too large for the canvas, out of memory | #3169 (432 MB bitmap), #2909, #2300, #1349 (C22), #3725 (open; four TIFFs of 107 MB each held in memory only to read their size) | Original size decoded, or the source peeked into the heap | #2211 fixed in 3.0; PR #3728 open | A hard limit on pixels by default; read headers without buffering the file |
| Hardware or recycled bitmap crashes | #159 (C26), #1560 (R4), #1701, #3322 (Honor and Huawei) | Bitmap used after its owner released it, or drawn in software | Not explained for Huawei | Clear ownership; a software path for captures |
| ANR | #1810 (C12), #2932, #3150 | #2932: many `CancellationException`s with stack traces while nested lists scroll. #1810 not reproduced on two Pixels | Not planned | No stack traces for cancellation; nothing slow in `onTrimMemory` |
| Cache does not do what is expected | #2668 (C10), #2656, #3219, #2892, #3391, #3290, disc. #2965 | HTTP rules, ETag and expiry are not visible to the user; #3391: a cached failure never expired | Bugs fixed; the confusion stays | Result says where it came from and why; per-image maximum age |
| Images do not load at all: setup | #2634 (R6), #2832, #2445; #1989 (C12), #2580; #3056 | The network is a separate artifact since 3.0; Ktor needs an engine; Ktor 2 and 3 artifacts mixed. The error is "Unable to create a fetcher that supports …" | FAQ and docs | The error names the missing artifact and the line to add |
| 403 from some hosts | #3191, #3232 (Wikimedia) | No `User-Agent` header; Glide sends one | Not planned: left to the network layer | Send a default `User-Agent` |
| iOS | #2765 (open), #2992 and #3017 (UI frozen by `stackTraceToString`, a Compose bug, CMP-8223; "Kamel worked"), #2956 | See A2.2 | Partly | Test failure paths on Kotlin/Native |
| Web | #3226 (20 to 50 ms on the main thread; fixed 3.4.0), #2793, #3489 (leak, fixed 3.6.0), #3557 (fixed 3.6.1), #2448 (CORS), #2786 (open), #3388 (EXIF; fixed 2026-12) | One thread; Skia objects need closing | Mostly fixed | Worker decode from day one; a clear message for CORS |
| Desktop | #2902, #3183, #3623 (release build with ProGuard), #2833 and #3220 (Windows paths; fixed 3.7.0), #3010 (open, MSIX) | Shrinking removed what is found at run time; path rules | Mostly fixed; rules ship with the JVM artifact since 3.6.0 | Release-mode desktop test in CI; no service loader needed |
| Merging of downloads | #3562 | Cancelling a waiter blocked the key for good | Fixed 3.6.2 | Property tests for cancellation |

**Problems seen by apps, hardly visible in Coil's tracker:**

- ***One 404 is forever.*** Since 3.4.0 the default strategy writes a 404 (also 405, 410, 414, 501) to the disk cache and `DefaultCacheStrategy.read` always answers from disk, so the image fails without a request until the entry is evicted or the cache is cleared [source: DefaultCacheStrategy.kt:11-46, NetworkFetcher.kt:84-101]. Found independently by six projects in under three months: damontecres/Wholphin#2031 ("blank forever, even after restarting"), cascadiacollections/bauhaus-android#126 and bauhaus-android#211 ("Coil kept 404s for good"; own `SuccessOnlyCacheStrategy`), nextcloud/android-common#1144 ("a preview the server couldn't generate once would stay missing"), youversion/platform-sdk-kotlin#248, codingismy11to7/siskin#257, Kickoman/QiYaa-android#104. #3391 and PR #3401 (3.5.0) only let *other* strategies get past it.
- *Caches know the URL and nothing else.* After switching accounts, "Sam was shown Alex's posters" (Wholphin#2031); NickRabit/stremio-offline#744 keeps one disk cache per account; Nextcloud builds its key from account, file, ETag and size. Keys for signed URLs that change every minute need the same care (LukeNeedham/AppHub#148).
- *A failed image never comes back.* Flow-Tube/Flow#2845 (merged 2026-12-16) waits for the network, the foreground or 5 seconds and loads again, and tells transport errors from "not an image". KettuAI/android#467 (2026-12-20): an unchanged URL is never tried again.
- *A stale copy is not used when refreshing fails.* stepcastapp/podcastapp#9 (merged 2026-12-09): cached artwork blank offline because the old entry was revalidated first. KettuAI/android#467: a cached avatar vanished after a failed revalidation. In the source: any exception or error status of the refresh fails the request although the old bytes are still on disk, and a 404 even overwrites them (NetworkFetcher.kt:104-153, DefaultCacheStrategy.kt:28-41). Coil's offline fallback (`max-stale`) depends on a connectivity check that exists **only on Android**; elsewhere it is always "online" (coil-network-core/src/nonAndroidMain/.../ConnectivityChecker.kt:5).
- *One app wrote down the whole specification of a forgiving cache* (KettuAI/android#467): write atomically and check that the bytes are an image; keep the valid copy on 429, 403, 404, 5xx, HTML bodies and cut-off responses; show it at once and refresh behind it with ETag; replace the picture live when a new one arrives; never store failures on disk; try again after 30 seconds to 10 minutes, respecting `Retry-After`, and at once when the network or the app comes back; limit the body size and check redirects.
- *Fallback to another source.* vitorpamplona/amethyst#4843 (merged 2026-11-20): on 404, 410 or 5xx the same file from other servers, checked by hash. RevenueCat/purchases-android#4644 (2026-11-24): "The cached low-res copy is never used as a fallback."
- *Animated images on Android are not cached in memory* and, without a disk tier, are downloaded again by every view (duguyihou/react-native-turbo-image#484, merged 2026-12-11). session-foundation/session-android#2285 (merged 2026-12-11): a native crash on Android 9 and 10 when an animated drawable reads from memory.
- *Open snapshots block cache entries.* saket/telephoto#181 (open, 2026-10-19): a snapshot that nobody closed made an image fail until the app was restarted.
- *Work done twice.* simplex-chat/simplex-chat#8496 (merged 2026-12-08, Coil 2.6.0): byte arrays without a key are never cached, so each image was decoded twice. homebase-id/chat-kmp#2388 (2026-11-13): `AsyncImage` waits for the layout before it can ask the memory cache, so the first frame is empty.
- *iOS memory.* MetrolistGroup/Metrolist#6245 (merged 2026-12-14): memory warnings need handling by hand, and "Kotlin/Native did not collect freed Skia bitmaps promptly". Coil's `SystemCallbacks` outside Android is empty, with a TODO for this.

### A2.5 Coil's own FAQ as a list of confusions

docs/faq.md answers: use from Java; how to preload (enqueue without a target, and `BlackholeDecoder.Factory()` to skip decoding); logging; Java 8 and 11 bytecode; the Skiko warning; snapshots; ProGuard rules. docs/recipes.md adds: Palette; the memory cache key as placeholder for the next screen; `AnimatedContent`; shared elements; Remote Views; transforming painters. Each of these is a candidate for an API that needs no recipe, above all `preload(...)` and "use what is already in memory for this image, at any size, as placeholder".

## A3. What users praise, and what must not be lost

**In their words**

- "I've thoroughly evaluated Glide, Fresco, and Coil, and Coil is already a clear winner" (#529, 2020-09).
- "it just works!" (#190); "great library" (#3705, 2026-12). Similar thanks open or close #11, #113, #402, #2481.
- Moving from Picasso "went quite easy as the APIs are very similar" (#429).
- Moved from Glide "because of its compatibility with jetpack compose" (#2809, 2025-01).
- jellyfin/jellyfin-androidtv#2889 (merged 2023-07): "performance is noticeably improved compared to our Glide implementation (try scrolling fast trough a library)".

**Who recommends it**

- Google's Compose documentation: Coil "(for Kotlin-first and Compose projects)" (https://developer.android.com/develop/ui/compose/graphics/images/optimization).
- Google's skills for coding agents, github.com/android/skills: "Coil is the recommended image loading library for Jetpack Compose." (migration/ios-to-android/references/dependencies-and-concurrency.md:363, which maps Kingfisher to Coil) and "Prefer AsyncImage instead of Image: Use Coil's `AsyncImage`" (jetpack-compose-performance/SKILL.md:144). Agents that follow these write Coil code by default.
- Picasso's README: "This library is deprecated. Please use alternatives like Coil".
- Glide's own users ask for Coil's painter API (bumptech/glide#5125, R25).

**Why projects pick it, from the migrations in C6**

1. Kotlin and coroutines throughout; cancellation follows the scope.
2. Compose first: `AsyncImage` works without setup.
3. It is maintained; Glide's Compose module is still a beta (1.0.0-beta11, November 2026) and Picasso is deprecated.
4. Small: 741 KB of artifacts for a Compose app, core plus network plus OkHttp (C5.3).
5. The app's own OkHttp or Ktor client is used, with its certificates and interceptors (home-assistant/android#4911 needed mTLS).
6. It works on all Kotlin platforms with the same API.
7. A result is an object the caller owns. codingismy11to7/siskin#257 left Glide because `FutureTarget` needs manual clearing.

**Strengths that KMP rivals mostly lack** (checked by search in their sources, B2)

| Strength | Coil | Sketch | Landscapist | Kamel | Compose ImageLoader |
|---|---|---|---|---|---|
| Test artifact (`coil-test`, `FakeImageLoaderEngine`) | yes | no | no | no | no |
| HTTP revalidation in the library (ETag, `CacheControlCacheStrategy`) | yes, separate artifact | no | no | through Ktor's plugin | no |
| Linux and tvOS targets | yes | no | no | no | no |
| Lint rules | yes | no | no | no | no |
| Baseline profiles | yes | no | yes | no | yes |
| BOM and version catalog | yes | no | yes | no | no |
| README in ten languages, FAQ, recipes, migration guide from Glide and Picasso | yes | large docs in two languages, no guide from other libraries | plugin docs | short docs | short docs |

Not a difference: all four rivals also accept the app's own HTTP client, and Landscapist also uses hardware bitmaps by default (for opaque images).

**Do not lose**: short call sites; `model = Any`; `AsyncImage` that composes once; the painter for custom layouts; the pluggable chain of mapper, keyer, fetcher, decoder and interceptor; sharing the app's HTTP client; hardware bitmaps on Android; previews that render; the fake engine for tests.

## A4. What is coming: the Coil we will be compared with

### A4.1 Planned or in progress

There are no milestones (2026-12-25) and no sign of a Coil 4. The project is run mostly by one person, Colin White, who merged about 20 pull requests in the last two weeks; terrakok (JetBrains) does the web part.

| Item | State on 2026-12-25 | Meaning for us |
|---|---|---|
| Animated GIF and WebP on JVM, iOS, macOS and Linux: PR #3670 | Draft by the maintainer, 2026-11-14. "Buffer two decoded frames by default"; "Defer JS/Wasm support because it introduces a lot of extra performance difficulties and isn't ready to ship". One open problem: reuse of a bitmap that a graphics layer replays. No release named | Assume it ships in 2027. Then the gap is the web, other formats, and quality |
| `Res.drawable`: PR #3716, `coil-compose-resources` | Open since 2026-12-16; the maintainer agrees with the artifact | Assume it ships in 2027 |
| Background memory: `memoryCacheMaxSizePercentWhileInBackground` | Default is still 1.0, which means no effect (`imageLoaders.android.kt:84`). The maintainer announced 0.5 for 3.8.0 (#3705, 2026-12-16). Landed: #3717, and #3719, which applies it when the process lifecycle stops | Closes a part of Google's complaint |
| Memory cache sized in screens: PR #3748, #3718 | Open | Follows Google's formula |
| Faster lists: PR #3722, no redraw when a parent recomposes | Open since 2026-12-16; its own Compose Desktop benchmark: frame time -13.3%, allocations -11.7% when rows recompose | The bar for Compose performance keeps rising |
| Smaller open PRs | #3363 disk cache signature, #3671 movable content, #3745 layout with fill scales, #3728 and #3641 no buffering of file sources, #3723 defaults outside Android, #3240 alignment in crossfade, #3689 MSIX | Many of the small complaints in A2.4 will go |

**Not in any plan I found**: a request chain, decoding at size with a good filter outside Android, HEIC, AVIF, JPEG XL, progressive decoding, region decoding, progress, retry, diagnostics, iOS memory warnings.

**How fast it moves**: 3.1.0 (Feb 2025) Compose speed; 3.2.0 (May 2025); 3.3.0 (Jul 2025); 3.4.0 (Feb 2026) merged downloads, web worker, Linux, `useExistingImageAsPlaceholder`; 3.5.0 (Jun 2026); 3.6.0 (Aug 2026); 3.7.0 (Dec 2026) HttpEngine, tvOS, version catalog. About one feature release per quarter.

**Easy for Coil to copy**: the shrink filter (one line for mipmaps, a day for a proper one), a decode cap, the resources artifact, memory limits. **Hard for Coil to copy**: anything that needs its own decoders, and more than one image per request.

### A4.2 First-party rivals

Google's Compose roadmap (updated November 2026, https://developer.android.com/jetpack/androidx/compose-roadmap) has no image loader; it lists "Wide Color Gamut and HDR support" as done and "Export portion of Bitmap" in focus. I found no JetBrains plan either; its resources documentation points to Compose ImageLoader, Kamel and Ktor for remote images, not to Coil (https://kotlinlang.org/docs/multiplatform/compose-multiplatform-resources-usage.html).

### A4.3 The outside force: Google's memory rules for 2027

- **Android vitals** (https://support.google.com/googleplay/android-developer/answer/18852573?hl=en): from **2027-02-15**, bad behaviour is a 90th percentile of bitmap memory over seven days above 200 MB with a user-perceived service, 200 MB in the background and 400 MB cached (measured on Android 16 and later). It "may affect your app's visibility and publishing capabilities on Google Play". There is no limit for the foreground. Apps with more than 10 MB of DEX (games: 50 MB) must also reach 25% each of obfuscation, optimization and shrinking.
- **Google's table of libraries** (https://developer.android.com/topic/performance/memory/bitmaps): when the UI is hidden, Coil 3 "0% evicted", Coil 2 0%, Fresco 0%, Lottie 0%, Glide in part. Coil 3.2.0 did halve its cache; 3.3.0 stopped (github.com/android/skills, performance/bitmap-memory-analyzer/references/image-loaders.md).
- **The page's rules for a loader**, which read like a specification: cache size = `state_multiplier × min(2 × window_w × window_h × 4, 0.20 × memoryClass)`, 0.12 on low-RAM devices, multiplier 1 while any activity is started and 0 when the UI stops, or 0.25 for a short hop to another app; resize with the window on foldables; "Enlarging an in-memory `LruCache` beyond two windows rarely improves p90 image load latency"; hardware bitmaps count; an embedded Display P3 profile doubles memory by going to RGBA_F16; at most two decodes in parallel; tiles for zoomable images; round corners by clipping when drawing, not by changing pixels, because that would force software bitmaps; cancel decodes when the UI stops; "Standardize on a single image loader per process", and if two must live together for a time, "divide your total cache budget between them".
- **The trap with a foreground service**: neither `UI_HIDDEN` nor `BACKGROUND` arrives, so a loader must watch the process lifecycle. Since Android 14 these two are the only trim signals left; the finer levels are no longer sent.
- **Widgets**: with target API 37 all bitmaps of a widget together may take 1.5 times the bytes of the screen.
- **Trimming is not enough**: in expo/expo#51300 (https://github.com/expo/expo/pull/51300, 2026-10-09) image views kept their bitmaps in the background; releasing them and loading again on return took memory from 8,710 KB to 329 KB. I found nothing in `coil-compose` that does so.
- **One production number**: #3705 reports 90th percentiles of 26 MB in the foreground, 52 MB with services, 56 MB in the background and 29 MB cached with Coil 3.7.0 [single]. So ordinary apps are far below the limit; the risk is in image-heavy apps.

---

# Part B. The competition

Versions read: Sketch 4.7.0 (e2df818), Landscapist 2.13.2 (44a34c4), Kamel 1.1.0 (c883744), Compose ImageLoader 1.10.0 (56469df), Telephoto 0.19 (db95a59), ZoomImage, Glide 5.0.10 (c6dc3b5), Fresco 3.10.0 (ad857b3), Picasso 3 (main), Nuke 14.0.2 (e548f7a), Kingfisher 8.17.2 (d713714), SDWebImage 5.21.7 (c3ad5e1), cached_network_image and extended_image (main).

**Stars on 2026-12-25**: Glide 34,988; SDWebImage 25,608; Kingfisher 24,432; Picasso 18,734; **Coil 11,980**; Nuke 8,704; cached_network_image 2,595; Landscapist 2,586; Sketch 2,412; extended_image 2,064; Telephoto 1,577; Kamel 793; ZoomImage 658; Compose ImageLoader 478. No other KMP image loader has more than 34 stars.

## B1. What runs through all of them

1. **Sharing identical work is normal; Coil is the exception.** Glide joins identical loads in its engine. Fresco has a multiplexer for bitmaps and one for encoded data (`BitmapMemoryCacheKeyMultiplexProducer`, `EncodedCacheKeyMultiplexProducer`). Picasso keeps one "hunter" per key (`BaseDispatcher.kt:57-139`). Sketch locks per key. Landscapist shares fetch and decode (`Landscapist.kt:91-108`, `414-435`). Nuke shares every step, processors included. Kingfisher shares the download and the decode per processor (`ImageDataProcessor.swift:66-111`). SDWebImage shares by URL and decode options (`SDWebImageDownloader.m:220-262`). Coil's default is `ConcurrentRequestStrategy.UNCOORDINATED`; `DeDupe` is marked experimental, shares only the download, and only through the disk cache. The sibling report on caches measured 8 identical loads: 8 calls and 8 decodes by default, 1 call and still 8 decodes with `DeDupe`.
2. **No KMP loader decodes to size outside Android with a good filter.** Coil and Sketch decode in full and shrink with nearest neighbour (Sketch: `decodes.nonAndroid.kt:135-160` calls the `drawImageRect` overload that uses `SamplingMode.DEFAULT`). Kamel has a resizing decoder on Android only, and there it is opt-in. Landscapist hands the raw bytes to Skia on Apple and web (`ImageDecoder.apple.kt`, `ImageDecoder.wasmJs.kt`); on desktop it reads JPEG at a reduced scale and resamples, which is the best of the four.
3. **No KMP loader has real progressive decoding**, resumable downloads, an alternative source on error, a prefetch helper for lazy lists, HDR, a reaction to iOS memory warnings, or region decoding on the web. Region decoding on Apple and desktop exists only in Landscapist's zoom module.
4. **The Apple libraries are a generation ahead** in diagnostics, animated images and in-flight sharing. Nuke 14 (November 2026) is the best model for our internals and for our documentation.
5. **Every library that treats animation as a first-class feature converged on one design**: parse once, a window of 2 to 10 frames, decode at view size, share between views, a global memory budget, stop off screen.

## B2. Kotlin and Android

### B2.1 Sketch 4.7.0 (panpf): the closest rival by features

Targets: Android, JVM desktop, iOS, macOS Arm, js, wasmJs. Views and Compose. 36 modules.

| Has, and Coil has not | API | How good |
|---|---|---|
| Low-res request first | `ImageRequest(context, uri) { thumbnail("https://…_thumbnail.jpg") }` or `thumbnail(ImageRequest)` (ImageRequest.common.kt:966, 975; docs/thumbnail.md) | Good. Both run in parallel; the small one stays if the big one fails; skipped when the big one is cached. One level only |
| Disk cache of processed images | Own directory, 200 MB, `resultCachePolicy` (:810; docs/result_cache.md) | Good; not on the web |
| Progress | `addProgressListener` (:517), `state.progress`, `Modifier.progressIndicator(state, painter)` with three styles (docs/progress_indicator.md) | Good |
| State handle | `rememberAsyncImageState()`: `restart()`, `result.imageInfo` (original size, MIME type, EXIF), `result.dataFrom`, `painterState` (docs/compose.md) | Very good; answers #884, #1213 and #3196 at once |
| Placeholders as a family | `StateImage`: `CurrentStateImage`, `MemoryCacheStateImage`, `ThumbnailMemoryCacheStateImage` (finds any cached size of the same image), `ConditionStateImage` (by kind of error), fixed-size icon with background (docs/state_image.md) | Very good; a class per need is a little heavy |
| Crossfade without a jump | `crossfade()` plus `resizeOnDraw()` (:860, :884; docs/transition.md) | Solves the #2779 family |
| `Res.drawable` | `placeholder(Res.drawable.x)`, `sketch-compose-resources` | Good |
| Animated GIF and WebP on all platforms, web included | Skia `Codec`; one frame ahead on an IO thread; stops with the lifecycle (docs/animated_image.md) | Works; full source size; "Codec decodes slower frames closer to the end of the animation", the workaround `cacheDecodeTimeoutFrame(true)` "will significantly increase memory consumption" |
| HEIF and AVIF on iOS (through `UIImage`), AVIF on Android from API 24, iOS Photos, video frames on iOS and macOS, `blurhash://` | Components that register themselves | Good on iOS, missing on desktop |
| Extras | Pause while scrolling, smaller images on cellular, MIME badge, `Modifier.dataFromLogo(state)` as a mark for the source, Koin modules, precision rules for very long images | Some are nobody's need; the source mark is what #1456 asked for |

Weak points: nearest-neighbour shrink and full decode outside Android; no priorities, retry or prefetch helper (docs/preload.md tells the user to repeat size, precision and scale by hand, or the preloaded image is not found); no test artifact; the README asks users to copy a Compose stability file; a small community, mostly in Chinese. docs/migrate.md covers only Sketch 3 to 4, so **there is no guide for a Coil user**.

**The lesson**: with most of Coil's declined list on board, it has a fifth of Coil's stars. Being better on paper did not move teams. Trust, proof, a guide, and the recommendation of Google and JetBrains did.

### B2.2 Landscapist 2.13.2 (skydoves)

First a layer over Glide, Coil and Fresco; now also with a KMP engine of its own (`landscapist-core`, `landscapist-image`).

- **Decode scheduler** with priorities IMMEDIATE 1000, HIGH 750, NORMAL 500, LOW 250, BACKGROUND 0, four decodes at a time, `boost`, `cancelByTag` (`core/scheduler/`). The only KMP loader with this.
- **Retry**: `RetryInterceptor(maxRetries: Int = 3, retryOnError: (Throwable?) -> Boolean = { true })`, without a delay between tries (`Interceptor.kt:146-175`).
- **Synchronous memory lookup** for the first frame, `peekMemoryCache` (`Landscapist.kt:233`). The cache is keyed by size, but a request is also served by a cached variant that covers it and is at most twice as large (`Landscapist.kt:262-355`, with comments that record every trap they fell into: box against pixel count, zero-sized first measure, decoders that ignore the size). Read that file before we write ours.
- **Placeholders**: shimmer, BlurHash and ThumbHash as plugins. `ThumbnailPlugin(IntSize(15, 15))` shows the *same* URL decoded very small first; it waits for the same download, so it hides only decode time and is not the low-res request of #27.
- **`ImageOptions(placeholderAspectRatio = 16f / 9f)`** keeps the space free before the load. Small, and worth copying: it removes layout jumps without a wrapper.
- **Plugins** for crossfade, circular reveal, blur, palette, zoom; an image gallery; previews only in the wrappers around other loaders (`previewPlaceholder`).
- **Region decoding** for zoom on Android, Apple (ImageIO) and desktop, not on the web.
- Weak: progressive loading is not real (`ProgressiveDecoder.kt` decodes the complete file several times, or leaves it to the UI to simulate it); hiding the UI is mapped to a level that does nothing (`Landscapist.kt:126-150`); GIF outside Android "may only show the first frame" (docs/landscapist/landscapist-image.md); as a layer over Coil it is one more place for bugs (skydoves/landscapist#1050, open: `ContentScale` is not passed on; landscapist#700: Ktor and OkHttp both pulled in).
- Its performance page had to take back "2.6x faster" (C5.2). A warning for our own marketing.

### B2.3 Kamel 1.1.0

- `onLoading(progress)` in `KamelImage`; `asyncPainterResource` with one key per data type; HTTP caching through Ktor's `HttpCache` with its own disk storage.
- Animated GIF on all platforms, by reading frames inside composition; on Android it copies the drawable to a bitmap every 16 ms. It moves, but it is expensive.
- XML vectors and SVG from a URL.
- Weak: caches count entries (100) and not bytes; no decode to size outside Android (Kamel-Media/Kamel#52, open, R4 C28); no way to get the bitmap (Kamel#46, open, R6); no AVIF (Kamel#221, open, C25); needs Ktor even for local images (Kamel#35).

### B2.4 Compose ImageLoader 1.10.0 (qdsfdhvh)

Dormant since 2025-05-31. Animated GIF on Skia targets, frames read inside `onDraw`; caches have to be configured by hand; Compose resources, Moko resources, nine-patch. One good idea: `retryIfDiskDecodeError = true` by default, which downloads again when cached bytes do not decode (`DecodeInterceptor.kt:27`). An open question from a user, qdsfdhvh/compose-imageloader#577: "How is it different from coil?" We must answer that one on the first screen of our README.

### B2.5 Glide 5.0.10

- **Request chain**: `thumbnail(RequestBuilder…)`, nested to any depth (`RequestBuilder.java:377`, `422`, `460`), and `error(RequestBuilder)` or `error(model)` (`:318`, `:345`). This is what keeps people on Glide (#27, #37).
- **Processed images on disk** with `DiskCacheStrategy.ALL / DATA / RESOURCE / AUTOMATIC`.
- **Safe size**: `WRAP_CONTENT` loads a square of the longest display side and logs why; original size is "extremely dangerous because original images may be much too large to fit in memory" (`CustomViewTarget.java:438-460`).
- **Restart on reconnect**: `RequestManager.java:745-748`.
- **List preloading**: `rememberGlidePreloadingData(data, preloadImageSize, numberOfItemsToPreload, fixedVisibleItemCount) { item, request -> … }` (Preload.kt:83-141). Works, but the size must be given and the request must be exactly the same as the visible one, or the work is wasted.
- `priority`, `timeout(ms)`, `signature`, `onlyRetrieveFromCache`, targets for widgets and notifications, gain maps kept through transformations.
- Weak: Compose support still beta (1.0.0-beta11, 2026-11-16) and most wanted there is what Coil has (glide#5125 painter, R25; glide#5117 stable version, R15; glide#5355 previews, R10); no HTTP revalidation (no ETag in its source); Java first; `FutureTarget` clearing by hand; "Is this library abandoned?" (glide#5472, January 2025).

### B2.6 Fresco 3.10.0

- **Real progressive JPEG** from the network (`setProgressiveRenderingEnabled(true)`), decoded scan by scan with a policy for which scans to show (docs/progressive-jpegs.md). The only one on Android.
- **Multiple URIs**: `setLowResImageRequest`, and `setFirstAvailableImageRequests`, which looks for all of them in memory, then on disk, then goes to the network (`AbstractDraweeControllerBuilder.java:143`, `160`).
- Memory cache for encoded bytes; several disk caches; EXIF thumbnail as an instant preview; downloads resumed from partial files (`PartialDiskCacheProducer.java`); tap to retry; a scale type of its own for placeholder, failure and actual image; focus point crop.
- **Debug overlay drawn on the image** (`LightweightDebugOverlayFactory2.kt`): a colour bar (green memory, yellow disk or encoded memory, red network, gray unknown), and on request origin, drawn size, image size, format, URI, scale type, HDR.
- Weak: large, native code, Views at heart, resizing by default only for JPEG. Its issue tracker cannot be searched through the API (422), so I have no figures on what its users want.

### B2.7 Picasso (deprecated)

Its README sends users to Coil. Still missed: `indicatorsEnabled` (coloured corner for the source; NewPipe removed that setting from its app because Coil has none, TeamNewPipe/NewPipe#11201), `StatsSnapshot` (#382), `pauseTag`/`resumeTag`, `stableKey`, `onlyScaleDown`.

### B2.8 Telephoto and ZoomImage: zoom as a layer

Telephoto (`ZoomableAsyncImage`) is the reference for gestures, and Coil's maintainer sends users there. Its zoom modifier runs on all platforms; **its tiles are Android only** (`saket/telephoto#9`, open, R12 C16, asks for multiplatform). ZoomImage works on all platforms and with four loaders, but outside Android its region decoder keeps the whole decoded image in memory (`SkiaRegionDecoder.kt`).

Telephoto opens the file a second time, from Coil's disk cache. These issues come from exactly that seam (all in saket/telephoto):

- snapshot missing, null or leaked: telephoto#13, telephoto#37, telephoto#69, telephoto#82, telephoto#90, telephoto#99, telephoto#106, telephoto#181 (open);
- cache disabled, or custom URI or encrypted data: telephoto#29, telephoto#50, telephoto#51;
- the format is not one for tiles: telephoto#31 (SVG), telephoto#83 (GIF), telephoto#118 (AVIF);
- the two decodes differ: telephoto#48 and telephoto#112 (EXIF), telephoto#131 (transformations ignored, open).

ZoomImage has the same class (panpf/zoomimage#49: authentication headers lost). **Region decoding should be a request to the loader, which owns the source, the orientation and the cache entry.**

### B2.9 Compose Multiplatform resources

`painterResource(Res.drawable.x)` is synchronous except on the web; `decodeToImageBitmap` reads JPEG, PNG, BMP and WebP; SVG throws on Android; `Res.getUri` gives a URI for a loader. No size, no cache limit, no network. Users expect the two worlds to meet: #2812 is the second most wanted feature of Coil.

### B2.10 Others

Google's `coil-gif` on Android uses `AnimatedImageDrawable`; third parties fill Coil's format gaps on Android: awxkee's avif-coder (118 stars), jxl-coder (98) and avif-coder-coil (45). For KMP, users in #2742 name qdsfdhvh/avif-kmp and AvifKit; I did not test them. appmattus/coil3 offers a `Decoder` for Netpbm, and an empty placeholder for HEIF (checked in its source); its author warns that a decoder of HEVC in pure Kotlin "would also raise HEVC patent questions" (appmattus/coil3#6) [single].

## B3. Apple

### B3.1 Nuke 14.0.2: the model to learn from

- **Everything identical is shared**, by a graph of jobs: two requests for one URL with different processors share the download and the decode (`isTaskCoalescingEnabled = true`, ImagePipeline+Configuration.swift:112).
- **Diagnostics** (`ImageTask.metrics`; Performance/performance-guide.md:162-290). A printed record that says where the time went:

```
ImageTask #2 "feed" · success · 140.9 ms · from network
image:       1350×900 · jpeg · 4.9 MB in memory
transfer:    317 KB
time:        network 93.6 ms (66%) · process 42.5 ms (30%) · cache 0.5 ms · decode 0.3 ms · queue 0.1 ms · other 3.8 ms (3%)
```

  Below it a tree of steps with cache keys, hit or miss, HTTP version, and "shared with #2" for joined work. Also as JSON, as signposts, by an environment variable without code change, and a `snapshot()` of running work.
- **Errors that explain themselves**: "Failed to decode image data … Received 60 bytes of text/html (HTTP 200) from …, starting with "<!DOCTYPE html>…"" and a table in the docs from message to remedy (Essentials/troubleshooting.md:7-48). It answers what fills the trackers of all loaders.
- **Animated images** (GIF, APNG, WebP, HEIC, AVIF): parsed once, a window of three frames, one pool for the app (5% of memory, at most 128 MB), one decoder for all views that show the same animation, frames at view size, 30 frames per second in Low Power Mode.
- Resumable downloads by default (`:144`); priority can change while a task runs; slots reserved for visible images (`reservedTaskCount`); `LazyImage.onDisappear(.lowerPriority)` instead of cancel; progressive decoding opt-in (`:118`), at most every 0.5 s.
- Documentation as a product: 11 migration guides, a troubleshooting page, performance guide, agent skills for migration, `llms.txt`.
- It brings no codecs: "The framework doesn't implement image codecs".

### B3.2 Kingfisher 8.17.2

Options as cases of one enum (`KingfisherOptionsInfo.swift`): `alternativeSources([Source])` (358; tried in order after a failure), `retryStrategy` (370; `DelayRetryStrategy` with fixed, growing or own delays, `NetworkRetryStrategy` waits for the network), `lowDataMode(Source?)` (386; a smaller source on expensive networks), `keepCurrentImageWhileLoading` (199), `fromMemoryCacheOrRefresh` (95), `memoryCacheExpiration` and `diskCacheExpiration` per image with extension on access (271-302), `respectCacheControl` (419), `loadDiskFileSynchronously` (241, against flicker), `preferHighDynamicRange` (476), `progressiveJPEG` (332), `downloadPriority` (84). `ImagePrefetcher` for lists.

### B3.3 SDWebImage 5.21.7

- `SDWebImageRefreshCached`: show the cached image, ask the server, replace when changed (`SDWebImageDefine.h:80`).
- `SDWebImageScaleDownLargeImages` with a limit in bytes (138, 339); thumbnail decode by pixel size (317).
- Progressive loading, animated images included (70). HDR decode (346). `DownloadDecryptor` (410).
- An animated player with rate, direction (reverse, bounce) and buffer size (`SDAnimatedImagePlayer.h:50-67`).
- **Coders as plugins**: WebP, HEIF, AVIF, JPEG XL, BPG, FLIF, SVG, PDF, Lottie. A proof that a loader with swappable codecs can live long.

### B3.4 SwiftUI `AsyncImage`

From iOS 27 it caches by HTTP rules and accepts a `URLRequest` and an own `URLSession` (https://developer.apple.com/documentation/swiftui/asyncimage.md). No documented downsampling, progress, retry or animation. The bar for a plain SwiftUI user is therefore still low.

## B4. Web and Flutter: ideas

- **Priority as a hint on the element**: `fetchpriority="high|low"` for the main picture; `loading="lazy"`; `decoding="async"` (https://developer.mozilla.org/en-US/docs/Web/HTML/Reference/Elements/img).
- **Right size from the server**: `srcset` and `sizes`; Next.js turns them into `loader({ src, width, quality })` with fixed width steps (`deviceSizes`, `imageSizes`) so that caches are hit (https://nextjs.org/docs/app/api-reference/components/image). For an app: a function from (URL, target size) to URL, with size steps. Google's bitmap page recommends size parameters for CDNs as well; Coil leaves it to an interceptor.
- **Reserve space**: width and height, or an aspect ratio, are required in Next.js, so nothing jumps. In Compose: an aspect ratio known before the load (from the server or a BlurHash) as a parameter.
- **Safety defaults in Next.js**: SVG and local IP addresses refused unless allowed, 50 MB maximum body, 3 redirects.
- **Flutter, cached_network_image**: `useOldImageOnUrlChange`, `progressIndicatorBuilder`, `maxWidthDiskCache` (stores a resized copy); its cache manager returns "the first result being the cached file and later optionally the downloaded file" (https://pub.dev/packages/flutter_cache_manager). **extended_image**: `retries = 3`, `timeLimit`, `cancelToken`, `loadStateChanged` with `reLoadImage()`.

## B5. Feature by library

**Legend**: *yes* = built in and on by default or one call away; *opt* = built in, must be switched on; *mod* = separate artifact of the same project; *part* = limited, see the text; *3rd* = only through somebody else's library; *no* = I looked and found nothing; *-* = does not apply; *?* = not checked. "Landscapist" means its own engine. "Flutter" means cached_network_image or extended_image. `AsyncImage` is SwiftUI's, as of iOS 27.

**Platforms of the KMP loaders**

| | Android | iOS | macOS native | Linux, tvOS | JVM desktop | js | wasmJs | Views |
|---|---|---|---|---|---|---|---|---|
| Coil 3.7 | yes | yes | yes | yes, without Compose | yes | yes | yes | yes |
| Sketch | yes | yes | yes | no | yes | yes | yes | yes |
| Landscapist | yes | yes | yes | no | yes | no | yes | no |
| Kamel | yes | yes | yes | no | yes | yes | yes | no |
| Compose ImageLoader | yes | yes | yes | no | yes | yes | yes | no |

**Features**

| Feature | Coil | Sketch | Landscapist | Kamel | Compose ImageLoader | Glide | Fresco | Picasso | Nuke | Kingfisher | SDWebImage | AsyncImage | Flutter |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| *Loading* | | | | | | | | | | | | | |
| Identical downloads shared | opt, experimental | yes | yes | no | no | yes | yes | yes | yes | yes | yes | ? | ? |
| Identical decodes shared | **no** | yes | yes | no | no | yes | yes | yes | yes | yes | yes | ? | ? |
| Small image from another URL first | **no** | yes | no | no | no | yes | yes | no | no | no | no | no | no |
| Another source after an error | **no** | no | no | no | no | yes | yes | no | no | yes | no | no | part |
| Show the cached one, then refresh | **no** | no | no | no | no | no | no | no | part | no | yes | no | yes |
| Download progress | **no** | yes | no | yes | no | no | yes | no | yes | yes | yes | no | yes |
| Retries by itself | **no** | no | opt | no | part | part, on reconnect | part, on tap | yes | part, on reconnect | opt | part | no | yes |
| Priorities | **no** | no | yes | no | no | yes | yes | yes | yes, also later | yes | yes | no | no |
| Helper to preload in lists | **no** | no | no | no | no | yes | part | part | yes | yes | yes | no | part |
| Resumes broken downloads | **no** | no | no | no | no | no | yes | no | yes | no | no | ? | no |
| Pause while scrolling | **no** | mod | no | no | no | yes | yes | yes | ? | ? | ? | no | ? |
| *Caching* | | | | | | | | | | | | | |
| Memory lookup before the first frame | part | part | yes | yes | ? | yes | yes | yes | yes | yes | yes | ? | yes |
| Processed image on disk | **no** | yes | no | no | no | yes | no | no | opt | yes | yes | no | part |
| HTTP revalidation (ETag, 304) | mod | no | no | yes | no | no | no | part | opt | part | opt | yes | yes |
| Maximum age per image | **no** | no | no | no | no | no | ? | no | part | yes | part | no | yes |
| Gives memory back when hidden | opt | part, half | no | no | no | part, half | opt | no | yes, to 10% | no | ? | ? | - |
| Reacts to iOS memory warnings | **no** | no | no | no | no | - | - | - | yes | yes | yes | ? | - |
| *Decoding* | | | | | | | | | | | | | |
| Decodes at shown size, Android | yes | yes | yes | opt | yes | yes | part | opt | - | - | - | - | part |
| Decodes at shown size, elsewhere | **web only** | no | desktop JPEG | no | no | - | - | - | opt | opt | opt | no | part |
| Good filter when shrinking, elsewhere | **web only** | no | desktop | no | no | - | - | - | yes | yes | yes | ? | ? |
| Limit on parallel decodes, elsewhere | **no** | yes, 4 | yes, 4 | no | no | - | - | - | yes | ? | yes | ? | ? |
| Progressive JPEG | **no** | no | no, simulated | no | no | no | opt | no | opt | opt | opt | ? | no |
| Animated GIF, Android | mod | mod | yes | mod | yes | yes | mod | no | - | - | - | - | yes |
| Animated GIF, elsewhere | **no** (draft) | mod | no | mod | yes | - | - | - | yes | yes | yes | no | yes |
| Animated WebP, elsewhere | **no** (draft) | mod | no | no | no | - | - | - | yes | 3rd | yes | no | yes |
| HEIC or AVIF on iOS | **no** | yes | no | no | no | - | - | - | yes | yes | yes | yes | ? |
| HEIC or AVIF on desktop, web | **no** | no | no | no | no | - | - | - | - | - | - | - | ? |
| JPEG XL | **no** (3rd, Android) | no | no | no | no | ? | no | no | part | ? | yes | ? | no |
| SVG | mod | mod | mod | mod | mod | no | no | no | 3rd | 3rd | mod | no | 3rd |
| Tiles for zoom | 3rd, Android | sister project | mod, not web | no | no | 3rd | no | no | no | no | no | no | no |
| HDR or gain maps | **no** | no | no | no | no | part | part | no | part | yes | yes | ? | ? |
| Video frame | Android | Android, Apple | no | no | Android | yes | yes | ? | mod | yes | ? | no | no |
| *Interface and tools* | | | | | | | | | | | | | |
| `Res.drawable` as model | **no** (URI) | mod | yes | yes | mod | - | - | - | - | - | - | - | - |
| Handle with restart on the composable | **no** | yes | no | no | no | no | part, on tap | no | yes | ? | ? | no | yes |
| Original size in the result | **no** | yes | yes | ? | ? | no | yes | no | ? | ? | ? | no | ? |
| BlurHash, ThumbHash | 3rd | mod, first | mod, both | no | no | ? | ? | no | ? | ? | ? | no | ? |
| Mark for the source on the image | **no** | yes | no | no | no | no | yes | yes | no | no | no | no | no |
| Time per step of a request | part | part | part | no | no | part, log | yes | part | **yes, best** | part | ? | no | no |
| Test artifact with a fake engine | **yes** | no | no | no | no | part | ? | no | ? | ? | ? | no | ? |
| IDE previews | yes | yes | no | no | no | no | ? | - | - | - | - | - | - |
| Guide for users of other loaders | Glide, Picasso | no | no | no | no | no | ? | no | no | ? | ? | - | - |

Notes on single cells:

- *Coil, AVIF on the web*: the browser decodes the pixels and could read AVIF, but Coil asks Skia for the size of everything that is not PNG, JPEG or WebP, and Skia refuses (SkiaImageDecoder.jsCommon.kt, `getOriginalSize`) [source].
- *Coil, memory lookup*: in `AsyncImage` it needs the size, so it happens in the layout pass; a report says that the first frame is empty (homebase-id/chat-kmp#2388).
- *Compose ImageLoader, retry*: only when cached bytes do not decode.
- *Kingfisher, HTTP*: honours `max-age` when `respectCacheControl` is on.
- *Nuke, refresh*: its docs describe how to do it by hand (Performance/Caching/cache-layers.md, "Serving Stale Images").
- *Landscapist, `ThumbnailPlugin`*: decodes the same URL very small first, after the same download.
- *Web*: browsers have lazy loading, priority, progressive JPEG, animation, revalidation, and sources by size; Next.js adds resizing on the server and a blur placeholder. They have no other source on error except by script.

**What the table says**

- Of the 32 rows under "Loading", "Caching" and "Decoding", 23 read *no* (two of them *web only*) in the Coil column. Almost all of them exist somewhere else. None is an invention; the invention would be **one library with all of them, the same on every platform**.
- Ten rows are empty for **all five** KMP loaders: another source after an error; the cached image first and then a refresh; a list preloading helper; resumed downloads; a maximum age per image; iOS memory warnings; progressive JPEG; HEIC or AVIF on desktop and web; JPEG XL; HDR. This is the free ground.

---

# Part C. Performance and trust

## C5. Published benchmarks

### C5.1 The table

Newest first. "Trust" is my judgement of method, not of the authors.

| Source | What was compared, how | Result | Trust, and why |
|---|---|---|---|
| **Landscapist, performance page and PRs skydoves/landscapist#986 and landscapist#988** (merged 2026-09-08 and 09) (`landscapist/docs/landscapist/performance-comparison.md`) | Landscapist against Coil 3.6.2. Android emulator with local images; JVM tests of engine, desktop decode and Compose allocations | See C5.2 | **Medium.** The author is a rival, but took back an earlier claim, published the harness, and reports where Coil wins. An emulator; one machine |
| **Lund University, master's thesis, 2026-06-18** (LU-CS-EX 2026-44), https://lup.lub.lu.se/student-papers/record/9245930/file/9245935.pdf | Coil **2.7.0** and Glide 4.16.0, defaults, Compose and Views, Macrobenchmark on a real device (APQ8096pro, 8 GB), local images larger than shown | Five alternating screens, 500 renders, mean time to full display after the first: Compose+Coil **715.4 ms**, Compose+Glide **258.0**, Views+Coil **625.1**, Views+Glide **192.5**. First renders 1,381 / 1,307 / 1,294 / 1,229. One screen only: 142.0 / 136.3 / 112.4 / 109.0 | **Medium to high** for what it says: *defaults, large local files, no size given*. Cause given by the authors: the shortest Coil call decoded and cached at original size; with a size, Coil behaved like Glide (checked only on an emulator). Limits: one device, means only, authors new to Kotlin, not Coil 3. The size rule is unchanged in Coil 3 (below) |
| MovieApp thesis, 2025, https://ejournal.raharja.ac.id/cerita/article/view/3818 [extract] | Glide, Picasso, Coil in one sample app | Load 432.7 ms Coil, 676.8 Glide, 705.7 Picasso; memory 368.9 / 399.4 / 513.7 MB | **Low.** Only the extract seen; whole-app memory; method unknown |
| Android Deep Dive blog, 2021-06-24, https://androiddeepdive.github.io/Team-Blog/2021/06/24/2021-06-24%20Image%20Loading%20and%20Caching%20Library%20Part%203/ | Pixel 4a, Android Studio profiler, average of 10 runs, versions not stated | *The same image 50 times*: Coil **350.8 MB** and 93.6% CPU, Glide 4.6 MB and 45.4%, Fresco 8.4 MB and 72.4%. Ten images of 2 to 10 MB: Coil 800 MB, Glide 270 to 303, Fresco 276 to 281 | **Low** for numbers, **high** for the effect: it is what decoding without sharing must do. Still true in Coil 3 [source] |
| Healthify, about 2021 (Medium) [extract] | Grid of images, 4G, 5 runs | "Glide is comparatively faster than Coil" for cached images | **Low** |
| Colin White, October 2020 (Medium) [extract] | Coil 1.0.0, Glide 4.10.0, Fresco 2.3.0, Picasso 2.8, Pixel 1 | Glide and Coil equal on network, Coil slightly ahead on files. Sizes 94.6 / 222.2 / 244.1 kB for Coil, Glide, Fresco | **Medium**, by Coil's author; six years old |
| ProAndroidDev, about 2019 [extract] | Coil 0.x, Glide, Picasso | Network list, average: Glide 395 ms, Picasso 474, Coil 588 | **Outdated** |

**What does not exist** (three searches, December 2026): a comparison of Coil 3.6 or 3.7 with Glide 5; anything for iOS or the web, or for the desktop apart from Landscapist's tests, except the single-app measurements in A2.2; anything that compares KMP loaders with Kingfisher or Nuke. Coil's own harness (internal/benchmark: `ScrollBenchmark`, frame timing, startup, a trace of `AsyncImagePainter.onRemembered`, 20 iterations) measures Coil alone; its published output is from March 2024 on a Pixel 3.

**The size rule behind the Lund result** [source]. Glide turns `WRAP_CONTENT` into a square of the longest display side. Coil turns `WRAP_CONTENT` and unbounded constraints into `Dimension.Undefined`, which means original size (ViewSizeResolver.kt ~86; coil-compose-core internal/utils.kt ~195-207), capped only by `maxBitmapSize`, 4096x4096, so up to 64 MiB for one image. Google's Compose page warns of it: "When a loader can't infer target bounds, it falls back to decoding the original full-size image." (https://developer.android.com/develop/ui/compose/graphics/images/optimization).

### C5.2 Landscapist against Coil 3.6.2 in detail

It is the only comparison with a current Coil, so the numbers are worth having. They are from the page as it stands and from landscapist#988, for which everything was measured again "after the harnesses were repaired". The page calls them "the shape of the difference rather than figures to quote".

| Measure | Landscapist | Coil 3.6.2 |
|---|---|---|
| *Android emulator, a fresh process for each loader, two to four runs* | | |
| 20 images, first one on screen | 138, 124 ms | **99, 98 ms** |
| 20 images, all on screen | 241, 246 ms | **166, 174 ms** |
| Memory of the process, added | 59.4, 59.5 MiB | **45.5, 33.0 MiB** |
| Decode 2000x1500 to 200x150 | 34 to 36.5 ms | **22.4 to 24.9 ms** |
| Allocated per such decode | 5.45 MiB | **1.84 MiB** |
| Allocated while scrolling 240 rows | 44 to 46 MiB | **18.5 MiB** |
| Decodes for the 154 rows shown | 136 | **78** |
| Frame timing, three runs | tie | tie |
| *Desktop JVM* | | |
| Memory hit, time | 958 ns | **792 ns** |
| Memory hit, allocated | **750 to 805 B** | 1.6 KiB |
| Load without cache | behind; no figure given now (22.1 µs in landscapist#986) | **ahead** (17.3 µs in landscapist#986) |
| 32 loads of one image at once | **1 fetch** | 32 fetches |
| Decode a 4000x3000 JPEG to 400x300 | **37.3 ms** | 45.8 ms |
| Compose, first frame of 20 images, allocated | **86.7 KiB** | 109.5 KiB |
| The same with a composable slot for the loaded state | 266.7 KiB | **147.8** with the painter, 548.8 with `SubcomposeAsyncImage` |

What to take from it:

- **Engine overhead is not where a new library wins.** A memory hit costs both less than a microsecond. Decoding, sharing and correct size are where the milliseconds and megabytes are.
- **On the desktop a decoder that scales while decoding gained only 18% in time** at a tenfold reduction, but it avoided a 48 MB raster. So the honest selling points are memory and quality. Any decoder of ours will be held against the 37 to 46 ms above for a 12-megapixel JPEG, and against about 23 ms for 3 megapixels on the Android emulator.
- **Neither way of keying the memory cache is right by itself.** Landscapist keys by size: 40 images at four sizes give three times Coil's entries and 1.27 times the bytes; one image asked for at fifteen sizes from 352 to 366 px gives eight entries against one, and 7.7 times the bytes. Coil keeps one entry per image, but may then draw a 96 px slot from a 720 px bitmap, "56 times the pixels to sample on every frame". For ours [inference]: show any cached size at once, accept one that is up to about twice too large, decode the right size when it is larger than that, and drop entries that a near one covers.
- Slots that need subcomposition cost five times the allocations of the plain image.
- Why Landscapist decodes 136 times where Coil decodes 78 was "not diagnosed" by its author.

### C5.3 Size

Measured on Maven Central on 2026-12-25, bytes, before R8. Coil 3.7.0 for a Compose app: core 481,818 + compose-core 141,035 + compose 14,040 + coil 8,748 + network-core 70,389 + OkHttp binding 25,164 = **741,194**. `coil-svg` 23,503, `coil-gif` 39,626, `coil-video` 21,283.

| Library | Bytes |
|---|---|
| Glide 5.0.10 | 729,611, Compose module 62,313 |
| Landscapist | core 387,234, image 128,508 |
| Sketch | core 786,577, compose-core 440,091 |
| Kamel | core 193,402, image 36,359 |
| Fresco | 1,163,224 for the parts a network image needs, as measured by Landscapist's page, mid 2026; I could not measure it, nor Picasso (server limit) |

After shrinking the differences are small: replacing Glide by Coil made one APK 64 KB smaller (codingismy11to7/siskin#257). For a library that carries its own codecs, the comparison will be made with this table, so **codecs must be separate artifacts or shrink away when unused**. Google Play now also asks apps with more than 10 MB of DEX to prove that their code is shrunk (A4.3).

### C5.4 What people actually compare

In the seven sources: load time, first and cached (6 of 7), memory (3), CPU (2), size of the library (2), frame timing (1), allocations (1). Method count disappeared after 2020. Nobody compares image quality, energy, or behaviour on a bad network. IMGDroid (ICSE 2021, https://o2lab.github.io/p/imgdroid.pdf) explains why defaults matter more than peak speed: in 1,000 Play apps of 2018 it found 5,471 image defects in 865 apps; 49% were decoding without resizing, 39% decoding on the UI thread, 6% decoding again without a cache.

### C5.5 A benchmark that will be believed

Landscapist had to withdraw "2.6x faster". Its author lists what had been wrong, and the list is the best guide I found (performance-comparison.md; landscapist#988):

- a fixed `Thread.sleep` ended the measurement for the rivals, a real callback the one for Landscapist;
- the "Coil" column ran Landscapist's wrapper around Coil, in an app that "had no Coil network fetcher at all";
- Landscapist's own column had eight plugins installed, so its fast path was never tested;
- the app opened on one of the tabs, which therefore loaded inside every measured block;
- the wait condition never matched, and the failure was ignored;
- the scroll list of 60 rows fitted in both caches, "and it measured nothing"; at 240 rows the caches evict;
- "whichever loader ran second in a process read as faster by more than the difference being measured", so each needs a fresh process;
- rows that never loaded were counted as cheap rows; now it counts what was loaded and what was fetched;
- hardware bitmaps decode slowly on an emulator's software GPU.

What follows for ours [inference from the above and from C5.1]:

1. In the repository, one command to run it, rivals pinned to their latest version, run again for each release, raw data published.
2. Real devices (one cheap Android phone, one iPhone), a desktop and a browser. Release build with shrinking, baseline profiles for all.
3. Every case twice: with the shortest call that the library's README shows, and with an explicit size. The first is what people write (C5.1).
4. Report: time to the first and to all images; frame time at 50, 90 and 99%; memory of the process **and** graphics memory, in the foreground and hidden (Google's metric); number of decodes and bytes fetched; shrunk size of code. And the one that nobody publishes: **error of the shown pixels against a correct area average**, since quality is where Coil fails outside Android.
5. Print the rows we lose.

## C6. Why teams switch, and what stops them

### C6.1 The evidence

Pull requests on GitHub whose title names both libraries: 94 with Glide and Coil, 27 with Picasso and Coil, nearly all towards Coil. I read about 30.

**Towards Coil**

| Project | When | Reason, and what was hard |
|---|---|---|
| codingismy11to7/siskin#257, Glide | 2026-10 | Glide keeps a bitmap until someone clears the target; "Coil returns a bitmap the caller simply owns." Hard: no center-crop transformation, merged downloads experimental, 404 cached by default, covers sharing OkHttp's five slots per host with API calls, snapshots that must stay open while copying |
| bitwarden/android#7465, Glide | 2026-10 | Glide could not be updated "due to API issues for quite some time now … a stagnant dependency" |
| dhis2/dhis2-android-capture-app#5389, Glide | 2026-12 | The app shipped two libraries; now one shared `ImageLoader` for Compose and Views |
| home-assistant/android#4911, Picasso | 2024-12 | Picasso is deprecated; share the app's OkHttp client, client certificates included |
| jellyfin/jellyfin-androidtv#2889, Glide | 2023-07 | Faster when scrolling fast |
| recloudstream/cloudstream#1368, Glide | 2024-10 | Smaller APK, one global instance |
| GetStream/stream-video-android#2010, Landscapist and Coil 2 | 2026-12 | "Coil 2, which is no longer developed"; Landscapist "only wrapped one call". Hard: "without [coil-network-okhttp] Coil 3 loads no URLs"; breaking change in their own API, because Coil's types were part of it; held at 3.4.0 by Kotlin 2.3 |
| frostwire/frostwire#1215, Picasso | 2025-10 | Crashes in Picasso 3 alpha. Hard: "Fix Coil 3.x API usage for Java compatibility"; had to add debouncing because fast changes cancelled every load |
| TeamNewPipe/NewPipe#11201 and NewPipe#13272, Picasso | 2024-07 to 2026-02 | Picasso is dead. Lost: "Remove the image indicator toggle from the settings as Coil does not have that functionality" |
| Wikipedia Android, https://phabricator.wikimedia.org/T391880, Glide | 2025-04 to 06 | No reason given |
| alvr/katana#1079, gabrielbmoro/MovieDB-App#256, ngapp-dev/Quottie-KMP#1, tiagodiasduarte/socialfood-mobile#19, Kamel | 2024-10 to 2026-07 | Kamel was the choice until Coil 3 supported KMP |

**Away from Coil**

| Project | When | Reason |
|---|---|---|
| DroidKaigi/conference-app-2023#258 (to Compose ImageLoader), alvr/katana#491 (to Kamel) | 2023 | Coil had no multiplatform version yet |
| lackary/omnihub#70 (to Sketch) | 2026-05 | BlurHash library crashed on iOS, desktop and web; Sketch has it built in, so fewer nested composables; "Consolidates image loading and placeholder logic into a single library" |
| ashipo/TheMetApp#10 (to Sketch and ZoomImage) | 2025-05 | Not stated |
| IacobIonut01/ReFra#1335, a gallery app (to Sketch) | 2026-10 | Not stated. One detail: `crossfade(0)`, accepted by Coil, crashed in Sketch |
| komi-store/komi-store#112 (to Landscapist's wrapper around Coil) | 2025-12 | "built-in support for loading indicators" |
| chrisjenx/pooltime#73 (never adopted) | 2026-12 | "**No Coil:** Coil's `coil-gif` is Android-only per its docs" |
| RevenueCat/purchases-android#2229 (hidden from its public API) | 2025-03 | A library should not leak an image loader; it broke mocking tools |
| A user in #37 (to Glide) | 2021-12 | Transforming placeholders |
| android/sunflower#798 (to Glide) | 2022-11 | Not stated; Google's sample, showing Glide's Compose module |

**The pattern.** People move when (1) the old library is dying or blocks an upgrade, (2) a platform or framework is missing, (3) two things become one. I found **no** pull request that names speed as the main reason to leave Coil, and none that left for one feature alone, except where the feature was visible to users (animated images, BlurHash). Most of these moves were one pull request by one person, so the first hour decides [inference].

### C6.2 The requirements that follow

| Requirement | Evidence |
|---|---|
| **Call sites that change by an import.** `AsyncImage(model, contentDescription, modifier, …)`, `rememberAsyncImagePainter`, `ImageView.load`, `ImageRequest.Builder` options, `Keyer`/`Mapper`/`Fetcher`/`Decoder`/`Interceptor` with the same meaning, down to `crossfade(0)` | #429 "went quite easy as the APIs are very similar"; ReFra#1335 |
| **A guide from Coil**, class by class, with the differences in behaviour named | Coil's own docs/migrating.md for Glide and Picasso; Nuke's 11 guides, one per major version; Sketch has none for Coil users and gets few movers |
| **Coexistence for a while**: one shared memory and disk cache, or an adapter, so that a big app can move screen by screen | Google: "Standardize on a single image loader per process"; dhis2-android-capture-app#5389, commons-app/apps-android-commons#6812 and apps-android-commons#6447 move two libraries at once (open) |
| **No forced toolchain jumps**: say which Kotlin, compileSdk, minSdk and Compose are needed, keep them low, support the last two Kotlin versions | A2.3: 14 projects; Kamel#115 |
| **Network included or impossible to forget** | #2634, stream-video-android#2010 |
| **Use the app's HTTP client**, and do not take its connection slots | home-assistant/android#4911, siskin#257, Kamel#35, landscapist#700 |
| **Our types must not need to appear in a library's public API** | purchases-android#2229, stream-video-android#2010 |
| **Java**: blocking calls and callbacks that work from Java | frostwire#1215; Coil's docs/java_compatibility.md lists what is not possible (transformations, fetchers and decoders cannot be written in Java) |
| **Tests and previews**: fake engine, Paparazzi and Roborazzi, `LocalInspectionMode` | Coil has all of it; no KMP rival has a fake engine, and only Sketch renders in previews; #1327, #1910, disc. #1715, glide#5355 |
| **Documents that coding agents can use**: `llms.txt`, a migration skill, errors that name the fix | 28 of the 56 app pull requests since May 2026 that this report cites carry the mark of a coding agent (found by search, so not a share of all apps). Google's skills tell agents to write Coil code (A3). Nuke ships `llms.txt`, `llms-full.txt` and a `nuke-migrate` skill |
| **Proof of life**: releases, changelog, more than one maintainer, fast answers | glide#5472 "Is this library abandoned?", glide#5117 (beta fear, R15), bitwarden/android#7465; Compose ImageLoader dormant |
| **Proof of speed**: a public, reproducible benchmark, honest about losses | Landscapist's retraction |
| **Stable API promise**: semantic versioning, binary compatibility checks, few `@Experimental` marks on what people need | siskin#257 on `DeDupe`; Coil's `ConcurrentRequestStrategy` still experimental after ten months |

**What would stop a team even if we are better**: Google's docs and agent skills name Coil; Coil is good enough on Android; a new library has no history; a single maintainer; a decoder in pure Kotlin raises the question of speed at once, and HEIC the question of HEVC patents (appmattus/coil3#6 [single]). So the first public must be **KMP teams with iOS and desktop targets**, who have the problems of A2.2 today, and not Android-only teams.


---

# Part D. Conclusions

## D7. What would make users say "clearly better than Coil"

### D7.1 The entry ticket: parity

None of this wins a user, but each missing item loses some. Everything here exists in Coil 3.7 today.

- `AsyncImage`, a painter for custom layouts, a composable with slots; `ImageView.load`, targets, blocking calls, results as bitmaps. Widgets and remote views through targets (40 issues mention them).
- `model = Any`; mapper, keyer, fetcher, decoder, interceptor, event listener; extras on the request.
- Memory cache and disk cache with keys that the app can read and set, and access to the cached file.
- OkHttp, Ktor 3 and Android's HttpEngine as thin bindings around **the app's own client**.
- Android: hardware bitmaps, EXIF rotation, video frames, `content:`, asset and resource URIs, vector drawables.
- SVG, GIF, animated WebP on Android.
- Android, iOS, macOS, tvOS, Linux, JVM, js, wasmJs.
- Fake engine for tests, previews, screenshot tests (#1327, #1910).
- Shrinking rules inside the artifacts, baseline profiles, BOM and version catalog.
- Recipes, FAQ and a migration guide; Coil has one for Glide and Picasso, ours must cover Coil (C6.2).

### D7.2 The ranked list

The rank is my judgement from three questions: how many independent groups show the need (Coil's users, app teams that built it themselves, rivals that have it, dates set by others), how hard it is for Coil to follow, and whether owned codecs make it possible or cheaper.

**Sets apart** = Coil does not have it and will not have it soon. **Table stakes** = users of other loaders already have it, or it is needed for daily use. Where a row has both, the text says which part is which.

| # | Feature or fix | Mark | Evidence for the demand | Can Coil follow? |
|---|---|---|---|---|
| 1 | **Decode at the size shown, with a correct filter, a limit on pixels and on parallel decodes, the same on iOS, desktop and web as on Android** | Sets apart | Seven apps rebuilt it in four months (A2.2a); +189 MB for one PNG on iOS, 1.5 against 96 MB with scaled JPEG decoding (A2.2); #2883, #2983, #2765. No KMP rival does it well (B1) | The filter and the limit within days. Decoding at size only for JPEG: Skia's codec scales nothing else while it decodes (comment in Landscapist's `SkiaJvmDecoder.desktop.kt:100`, which does it on the desktop) |
| 2 | **Animated images on every platform, the web included; GIF, WebP, APNG, AVIF** | Sets apart until Coil ships its draft, then table stakes | #2347 (R25, a $60 bounty), PR #2594 (R24), #3147 (APNG), #3715 (AVIF), 16 repositories (A2.2c); pooltime#73 rejected Coil for it; three KMP rivals have it in part | Draft for GIF and WebP; web "isn't ready to ship" |
| 3 | **A request that may deliver more than one image**: low-res first; other sources after an error; cached, then refreshed; keep the present image until the next is ready; placeholder and error through the same pipeline and transformations | Sets apart | #37 (R58, the most wanted open issue), #27 (R33), SO 68727567 (27,211 views), disc. #1175 (8 votes), #2138, #3473, purchases-android#4644, amethyst#4843. It is what keeps people on Glide (#27). Rivals have pieces, nobody has all | Very hard: "built around returning one drawable per request" |
| 4 | **Right size without thinking**: screen-bound when there are no bounds, never a request from an intrinsic pass, reload when the slot grows, the final image alone decides layout and scale, a known aspect ratio as parameter, a warning when a size is missing | Table stakes | The largest theme in the tracker: 198 issues, 82 since 2024. 715 against 258 ms (C5.1). #1866 (960 requests at once), #2984, #2349, #2186, #3196, the #2779 family; SO: 22 questions, 102,197 views | Single bugs yes, PRs are open. The original-size default is old behaviour that is hard to change |
| 5 | **HEIC and AVIF on every platform, JPEG XL as a module, with the same pixels everywhere** | HEIC and AVIF on iOS: table stakes. The rest sets apart | Seven projects in A2.2d met files that Skia cannot read, five of them HEIC photos on iOS; #2742 (R7), #2318, #2419, #1903; platform decoders fail or differ (#3000, #2808, #3406). No KMP loader reads them on desktop or web | Waits for Skia; HEIC "would be a large task" |
| 6 | **Identical running work shared by default, download and decode**, with cancellation that is safe for the others | Table stakes | All eight mature loaders I read; #1461 (R9, C16); 351 against 5 MB for one image shown 50 times (C5.1); 32 fetches against 1 (C5.2) | Downloads: yes, exists behind a switch. Decodes: no sign |
| 7 | **Memory that obeys Google's 2027 rules without settings**: cache of about two windows, emptied when hidden, shown images released and loaded again, process lifecycle watched, decodes cancelled. iOS memory warnings as well | Table stakes from 2027-02-15 on Android; iOS and shown images set apart | A4.3; #3705, #3718, pkmetski/riffle#1116, Metrolist#6245, #2765; expo/expo#51300 (8,710 to 329 KB) | Android cache: 3.8.0. Shown images and iOS: nothing seen |
| 8 | **A disk cache that behaves as people expect**: HTTP rules on by default; failures never stored for long; the old copy shown when a refresh fails, and offline on every platform; damaged bytes fetched again; a maximum age per image; keys that carry account and version | HTTP rules: table stakes. The rest sets apart | Permanent 404: six projects in three months; "Sam was shown Alex's posters"; podcastapp#9, KettuAI/android#467 (A2.4); 125 issues; #1920 (R5), #3348, #3376; SO: 24 questions, 79,739 views | Each part is possible; so far it is left to an own `CacheStrategy` |
| 9 | **Errors and records that explain themselves**: typed failures; a message that names the missing artifact or says "received text/html"; a timeline for each request; a coloured mark on the image for its source; counters | Sets apart | SO "image does not load": 27 questions, 75,561 views; #2634, #2832, #2445, #1989, #2580, #3056, #3191; #1456, #382, NewPipe#11201. Nuke 14 shows how (B3.1) | Mark refused as "opinionated" |
| 10 | **Calm toolchain**: low minimums, never raised in a minor version, the last two Kotlin versions, no tie to one Skiko build | Table stakes | 14 projects in seven months (A2.3); Kamel#115 (R11, C28); seven Skiko issues | It could, but does the opposite |
| 11 | **Retry and restart**: a state object with `restart()` on the composable; retry with growing delay; again on reconnect or on return to the app; never for "gone" or "not an image" | Table stakes | #132 (R17), #884 (R15, C20), #3196, Flow#2845, KettuAI/android#467. Sketch, Glide, Kingfisher, Nuke have parts | Leans against automatic retry; the painter inside `AsyncImage` stays closed |
| 12 | **The way over from Coil**: same names, a guide, a skill for agents, a shared cache for the time of the move, and our decoders as a module *for Coil* | Sets apart | C6. Sketch has the features, not the way over, and I found three movers. Seven apps already replace Coil's shrinking step. Google: "Standardize on a single image loader per process" | Does not apply |
| 13 | **Tiles and zoom inside the loader, on all platforms** | Sets apart | 17 Telephoto issues with one cause (B2.8); telephoto#9 (R12, C16); #1833, #3169, #3685 | Refused as "outside the scope" |
| 14 | **`Res.drawable.x` as model, placeholder and error** | Table stakes | #2812 (R55) and four related issues; all four KMP rivals have it | Yes, 2027 |
| 15 | **Processed images on disk**, exact size, in a format that decodes fast | Sets apart | aurora#67 (9 ms of work per cover, up to 200 ms seen), #1959, #2926, #2809, disc. #1733; Glide, Sketch, Kingfisher, SDWebImage | Refused: "adds complexity". For us it also hides the cost of decoding in Kotlin on every later start [inference] |
| 16 | **Preloading for lazy lists, and priorities**: visible first, a running preload is raised when its image becomes visible | Sets apart among KMP loaders | SO: 5 questions, 20,352 views; a recipe in docs/faq.md; Glide's `rememberGlidePreloadingData`, Nuke's `reservedTaskCount`. Few issues name priority (5) | Possible; not planned |
| 17 | **Download progress** | Table stakes | SO 68938351, #1232, disc. #1136 (3 votes); 232,689 views for two questions in the Glide tag; Sketch and Kamel have it | Refused |
| 18 | **Original size, format, orientation and EXIF in the result; header readable without decoding** | Table stakes, cheap | #1213 (R7, unanswered since 2022), #1078, #1890, #3174, #3725; Sketch and Landscapist have it | Refused for scope |
| 19 | **The bitmap, the bytes or the file in one call** | Table stakes | SO: 12 questions, 49,083 views; 268,893 views in the Glide tag; disc. #1508 (9 votes); dhis2-android-capture-app#5389 (map markers), siskin#257 | Has it, spread over recipes |
| 20 | **An extension contract that is hard to get wrong**: the computed target size handed over, decoder chosen by content and by how specific it is, defaults visible to plug-ins, source readable several times without leaks | Sets apart, for authors of extensions | kira-app#16, kira-app#17, mobile#5421 with PR #3723, telephoto#181 | Would break existing decoders |
| 21 | **Real progressive decoding** of JPEG, later of other formats | Sets apart; medium demand | #940 (R14); Fresco, Nuke, Kingfisher, SDWebImage. Helps only when the server stores progressive files | Only as an extension by somebody else |
| 22 | **One SVG renderer with the same result everywhere** | Sets apart; expensive | 99 issues, 45 since 2024; #3665, #2895, #3330, #3009, #2394; SO: 7 questions, 31,779 views | #3090 (Skia on Android) open; fonts: "this isn't something Coil can support" |
| 23 | **Size from the server**: a function from (address, pixels) to address, with fixed steps | Sets apart, cheap | Next.js `loader`; Google's bitmap page; app teams write it by hand (android-common#1144: 64, 256, 1024, 4096; siskin#257) | Interceptor |
| 24 | **A public benchmark that anyone can run** | Sets apart | One by a rival, on an emulator (C5.2); none on phones, iOS or the web | Has a harness for itself only |

**How to read the ranks.** Rows 1 to 5 are the reasons to switch. Rows 6 to 12 are the reasons to stay. If only one thing can be finished, it is row 1 together with 2 and 5: KMP teams are building these by hand right now, no rival offers them together, and they come from owning the codecs.

### D7.3 Details that others have already paid for

These come out of the evidence and need not be discovered again.

- **Shrinking** (chat-kmp#2688, Astra#36, aurora#67): reduce by area while decoding, or halve repeatedly, then finish with a Lanczos-class filter. A better filter in one step does not help at large ratios. Skia's 1/8 JPEG reduction differed by 7.8 of 255 on average, so check quality and not only speed. Decode very large images one at a time.
- **Animation**: the seven rules in A2.2c. Add one decoder for all views that show the same file, and one memory budget for the app (Nuke, B3.1).
- **Several images in one request** (from Sketch, Fresco, amethyst#4843, purchases-android#4644): low-res and full start together; the low-res is skipped when the full one is in memory or was already processed; it is cancelled when the full one arrives first, and stays when the full one fails (Sketch, `ThumbnailInterceptor.kt`); alternatives are looked up in memory first, then on disk, then on the network; only "gone" and server errors move on to the next source; the result says which source was shown.
- **Size** (A2.4): take it from the first bounded layout pass; treat zero as "wait, and say so"; treat unbounded as the longest side of the window.
- **Cache reuse** (Landscapist, C5.2): one pixel of tolerance, accept up to twice too large, show any size as placeholder.
- **Failures** (KettuAI/android#467, amethyst#4843): tell apart gone, unreachable, refused, too many requests, not an image, damaged, unsupported. Each needs another reaction.
- **Cancellation**: no exceptions with stack traces (#2932); a waiter that leaves must not block the others (#3562).

### D7.4 Defaults

In 1,000 apps the most frequent image defect was decoding without resizing (C5.4), which is what people get when they write the shortest call. So the defaults are features.

| Setting | Coil 3.7 | Proposal | Because of |
|---|---|---|---|
| Size without bounds | Original, up to 4096x4096, 64 MiB | Longest side of the window, and a log message | C5.1, B2.5 |
| Shrinking filter | Android: platform. Web: high. Elsewhere: nearest neighbour | One good filter everywhere | A2.2 |
| Parallel decodes | 4 on Android, no limit elsewhere | 2, or by number of cores, everywhere; very large images alone | A4.3, NuvioDesktop#1247, chat-kmp#2688 |
| Identical running requests | Each loads and decodes | Shared | B1 |
| Memory cache | 20% of: the memory class on Android (15% on low-RAM devices), the maximum heap on the JVM, a quarter of the physical memory on Apple (at most 1 GB), 512 MB on the web and Linux | Google's formula, about two windows, on every platform | A4.3; coil-core `contexts*.kt` |
| App hidden | Cache kept; a setting exists, 0.5 announced for 3.8.0 | Cache emptied, shown images released | A4.3 |
| HTTP cache rules | Ignored, unless an extra artifact is added | Followed; one switch to turn them off | A2.4, stremio-offline#744 |
| 404, 410 and some others | Written to disk, replayed for good | Remembered for minutes, in memory | A2.4 |
| A refresh fails (with HTTP rules on) | The request fails | Old copy shown and marked as old | A2.4 |
| Offline (with HTTP rules on) | Old copy used on Android only | On all platforms | A2.4 |
| `User-Agent` | Not sent | Sent, can be changed | #3191 |
| No network artifact | "Unable to create a fetcher that supports …" | The message names the line to add | #2634, stream-video-android#2010 |
| Animation frame delay of 10 ms or less | Corrected on Android for GIF, on older versions; no animation elsewhere | 100 ms for all formats, all platforms | A2.2c |

### D7.5 Attractive, but few people need it

| Feature | Evidence for low demand | Advice |
|---|---|---|
| HDR and gain maps | One real issue, no reactions (#2094) | Make the decoder's result able to carry wide colour, more than 8 bits and a gain map from the start, because that is hard to add later. Ship it when asked |
| BlurHash, ThumbHash | Two issues in Coil's tracker. But one app changed loader over it (omnihub#70) and another wrote its own (android-common#1144) | Small enough for an optional artifact. Do it |
| JPEG XL | Two issues, both closed; one app (tyba#477) | A module, not a headline |
| Pausing while scrolling | #580, #3202, no reactions | Limits and priorities make it unnecessary |
| Resumed downloads | No issue in Coil's tracker; Nuke and Fresco have it | Later. It helps with files of many megabytes |
| Smaller image on mobile data | No request found; Kingfisher and Sketch have it | A parameter of the size function (row 23) |
| Short MP4 as a GIF | #605 has R19, so people do want it, but it needs a video decoder | Document how to put a player behind a still frame |
| Video frames outside Android | #2943 | Module through the platform's API, later |
| Refresh by timer or file change | #3620, #2457, disc. #2747, disc. #3021 | `invalidate(key)` that updates images on screen |
| SwiftUI and UIKit entry | One discussion, without an answer (disc. #3332). `AsyncImage` in iOS 27 is still thin | Later; first Compose on iOS |
| Animated SVG, `.ico`, TIFF, Palette | 2, 1, 2 and 6 issues | Extensions |
| Gallery screen, image editor, MIME badge | No request found | No |

### D7.6 The first public version

For **KMP teams with iOS and desktop targets**. Android-only teams have a good loader, Google's recommendation and little pain. The first version needs D7.1 and the rows 1, 2, 4, 5 (HEIC and AVIF), 6, 7, 8, 10, 12 and 14 of D7.2, and row 24 to prove it. Row 3 must be in the design of the request and of the painter from the first day even if it ships later, because this is exactly what Coil cannot add now.

A user asked Compose ImageLoader "How is it different from coil?" (qdsfdhvh/compose-imageloader#577). An answer that the evidence supports: *the same calls as Coil; the same picture on every platform, at the size you show, moving if it moves; and it tells you why when it does not load.*

## D8. What sounds good, but I advise against

| Idea | Why not |
|---|---|
| **Our own decoders as the only path on Android, on principle** | Load time is what people compare first (C5.4). Landscapist's slower decode on Android (34 to 36 ms against 22 to 25) is the row that its own page has to explain. Choose by format and platform: ours where the platform is missing, wrong or cannot scale; the platform's where it is right and faster; a switch per request; measured for each release [inference] |
| **All codecs in one artifact, on by default** | App size is a stated reason to move (cloudstream#1368, siskin#257), and from 2027 Play looks at large, unshrunk DEX (A4.3). One small core, one artifact for each format, plus a BOM |
| **HEIC as a headline before a legal look** | A decoder for HEVC "would also raise HEVC patent questions" (appmattus/coil3#6) [single]. On Apple platforms and Android the system's decoder is the safe path |
| **A bitmap pool in the core** | Coil had one and removed it in 2.0: overhead, limits on the API, "error-prone" (CHANGELOG.md:831-836, #546). In Landscapist one exists and "nothing in the library ever puts one in". Reuse frames only inside the animation player |
| **An own HTTP client** | People move *because* they can use theirs: client certificates (home-assistant/android#4911), one login per account (android-common#1144, stremio-offline#744), own connection limits (siskin#257). Kamel's need for Ktor even for local images is a complaint (Kamel#35) |
| **Native libraries** (FFmpeg, libheif, dav1d) | They make "the same on every platform" much harder, above all on the web; they add size for each processor type; and pure Kotlin is what makes us different [inference] |
| **Pretended progressive loading** | Landscapist decodes the complete file several times or lets the UI simulate it. It starts after the download, so on a slow network nothing appears earlier, and it costs more decodes |
| **Subcomposition or plug-in composables as the normal way** | Five times the allocations (C5.2). In Landscapist, plug-ins without value equality made every image recompose (landscapist#988). Keep the rule of one composition per image, and offer slots as the second choice |
| **Features that differ silently by platform** | Kamel resizes on Android only; Coil limits decodes and notices "offline" on Android only; Sketch reads HEIF on iOS but not on desktop. Users find out in production. If a platform cannot do something, the type or a log message must say so |
| **All frames of an animation in memory** | 194 MB against 7.2 MB (A2.2c) |
| **A memory cache keyed by exact size alone** | Even with some tolerance, one image at fifteen nearly equal sizes took eight entries and 7.7 times the bytes (C5.2) |
| **Failures on disk** | A2.4 |
| **Finding components by service loader as the only way** | Images vanished only in shrunk desktop builds (#2902, #3183); Coil now ships keep rules for exactly these classes (proguard-rules.pro, since 3.6.0). A decoder that accepts everything hides the next one (kira-app#17). Register in code; discovery is a convenience |
| **Depending on internals of one Compose or Skiko version** | Seven Skiko issues in Coil's tracker (A2.3); each Compose release would force one of ours |
| **Blur, filters, effects, palettes in the core** | Coil is right to refuse them (#1350, #3249): Compose has modifiers for blur and shapes. Keep center crop (missed in siskin#257), circle, rounded corners, and the hook |
| **A layer over other loaders**, as Landscapist began | One more place for bugs (landscapist#1050) and doubled dependencies (landscapist#700). Decoders *for* Coil are a plug-in, not a layer |
| **New names for known things** | Moves are made by one person in one pull request (C6.1). Every renamed concept costs movers, and costs coding agents that know Coil by heart |
| **A speed claim before the benchmark** | Landscapist had to take back "2.6x faster" (C5.2). Claim memory and quality first; there app teams measured gaps of 30 to 60 times (A2.2) |

## D9. What I could not establish

- **Speed of current versions.** No comparison of Coil 3.6 or 3.7 with Glide 5, none on a real phone, none on iOS or the web. The Lund numbers are for Coil 2.7.0; that the same size rule still applies in Coil 3 I read in the source, but nobody has measured the time.
- **How many apps suffer** from the findings in A2.2 and A2.4. I found the reports by searching for symptoms. Nobody publishes how many KMP apps use Coil outside Android.
- **The causes** of #2765 (iOS crash with 500 images) and #2936 (flicker). Whether #2779 is fully fixed in 3.4.0; the only sign is one user's comment.
- **Real adoption** of the rivals. Stars are all I have; I found no public download figures.
- **What Fresco's users ask for**; its issues cannot be searched through the API.
- **Why** ReFra and TheMetApp chose Sketch, and why Google's Sunflower sample went to Glide in 2022. The pull requests do not say.
- **Release dates** of Coil's animated images outside Android and of `coil-compose-resources`. "2027" is my guess from open pull requests.
- **Older benchmarks** on Medium and ProAndroidDev: I saw only extracts, marked as such.
- **GIF on iOS**: one report says that Skia has no codec for it there (chef-mate#478); the build flags and four other apps say that it has.
- **Table cells marked "?"** in B5.
- **HEVC patents**: one developer's remark, not a legal opinion.

## D10. Where the material is

- Issue and pull request data: read from GitHub and Stack Overflow on 25 December 2026. The raw copies are not included.
