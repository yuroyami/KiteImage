# The six studies

The [issues](https://github.com/yuroyami/KiteImage/issues/1) cite them as R1 to R6. Each one says at its start what was run, what was only read, and what is a guess.

| | File | Question |
|---|---|---|
| R1 | `coil-1-engine.md` | How does Coil turn a request into an image, and where does that break? |
| R2 | `coil-2-cache-network.md` | How do its memory cache, disk cache and network layer behave? |
| R3 | `coil-3-decode.md` | What does it decode, at which size, with which colours, on which platform? |
| R4 | `coil-4-ui.md` | How do its Compose and Android View layers work? |
| R5 | `coil-5-outside.md` | What do its users ask for, and what do its rivals do better? |
| R6 | `imagekodec-scout.md` | What can ImageKodec do, how fast, and what is missing for an image loader? |

**Versions.** Coil: commit `a03f872` (3.8.0-SNAPSHOT), and the published 3.7.0 for everything that was run. ImageKodec: commit `6acdf99` (0.5.0). KiteCanvas: commit `2eb9254` (0.4.0). All of 25 December 2026.

**`checks/`** has the programs behind every "Run" and "[ran]" in the studies, with their output where it was kept. They are small test programs, not a test suite: they need the published jars of the libraries on the class path. The test images of the benchmark are not included, `checks/imagekodec/harness/make-images.sh` makes them.

| Folder | Belongs to |
|---|---|
| `engine/` | R1 |
| `cache-network/` | R2 |
| `decode/` | R3 |
| `ui/` | R4: five display bugs of Coil 3.7.0 as tests that fail |
| `imagekodec/` | R6: `harness/` has the benchmarks, `modules/` the ones that ran inside a copy of ImageKodec, `results/` the raw numbers, `prototypes/` the patches that make PNG, lossless WebP and the area filter up to 3 times faster |
| `disk-format/` | the disk issue: formats for stored small copies |
| `web/` | the decoding issue: what decoding costs a web page |
| `size/` | the size table in issue 1: what Coil weighs in an Android app after shrinking |

Line numbers in the studies belong to the commits above.

**Other libraries that were read** (R5), with the commit:

| Library | Repository | Commit | Date |
|---|---|---|---|
| Glide | [bumptech/glide](https://github.com/bumptech/glide) | `c6dc3b5` | 2026-12-24 |
| Picasso | [square/picasso](https://github.com/square/picasso) | `525c524` | 2026-12-22 |
| Fresco | [facebook/fresco](https://github.com/facebook/fresco) | `ad857b3` | 2026-12-23 |
| Sketch | [panpf/sketch](https://github.com/panpf/sketch) | `e2df818` | 2026-09-27 |
| Landscapist | [skydoves/landscapist](https://github.com/skydoves/landscapist) | `44a34c4` | 2026-11-27 |
| Kamel | [Kamel-Media/Kamel](https://github.com/Kamel-Media/Kamel) | `c883744` | 2026-12-23 |
| Compose ImageLoader | [qdsfdhvh/compose-imageloader](https://github.com/qdsfdhvh/compose-imageloader) | `56469df` | 2025-05-31 |
| Telephoto | [saket/telephoto](https://github.com/saket/telephoto) | `db95a59` | 2026-12-22 |
| ZoomImage | [panpf/zoomimage](https://github.com/panpf/zoomimage) | `dc157db` | 2026-09-28 |
| Nuke | [kean/Nuke](https://github.com/kean/Nuke) | `e548f7a` | 2026-12-20 |
| Kingfisher | [onevcat/Kingfisher](https://github.com/onevcat/Kingfisher) | `d713714` | 2026-12-24 |
| SDWebImage | [SDWebImage/SDWebImage](https://github.com/SDWebImage/SDWebImage) | `c3ad5e1` | 2026-04-15 |
| SDWebImageSwiftUI | [SDWebImage/SDWebImageSwiftUI](https://github.com/SDWebImage/SDWebImageSwiftUI) | `d1f7b2b` | 2026-02-25 |
| cached_network_image | [Baseflow/flutter_cached_network_image](https://github.com/Baseflow/flutter_cached_network_image) | `01da336` | 2026-12-16 |
| extended_image | [fluttercandies/extended_image](https://github.com/fluttercandies/extended_image) | `e1be24b` | 2026-07-12 |
| Skiko | [JetBrains/skiko](https://github.com/JetBrains/skiko) | `070702e` | 2026-12-18 |
| Google's skills for coding agents | [android/skills](https://github.com/android/skills) | `c3391a1` | 2026-12-24 |
| appmattus coil3 transformations | [appmattus/coil3](https://github.com/appmattus/coil3) | `543ebf7` | 2026-11-02 |
