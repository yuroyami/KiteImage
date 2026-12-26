# Compose

## Size

The place decides the size. `KiteImage` measures itself first, and then the loader decodes only the pixels that are needed.

- When both sides are fixed, the picture is decoded for that size.
- When one side is open, for example the height in a column, the picture gives that side its length.
- When a place grows by more than 30 percent, a sharper picture is loaded. The old one stays until the new one is there.

A place with an open side has no height until the picture is known, so the content below it jumps. Give the shape if you know it:

```kotlin
KiteImage(photo.url, null, Modifier.fillMaxWidth(), expectedAspectRatio = photo.width.toFloat() / photo.height)
```

## Placeholders

| Placeholder | Shows |
|---|---|
| `Placeholder.None` | Nothing. This is the default |
| `Placeholder.Color(color)` | One color |
| `Placeholder.Shimmer` | A light that moves over a gray area |
| `Placeholder.Painter(painter)` | An icon in its own size, in the middle |
| `Placeholder.ThumbHash(bytes)` | A blurred preview that your server sent. It also reserves the right shape |
| `Placeholder.BlurHash(text)` | The same with the older format |

`error` takes a placeholder too. It stays when nothing could be loaded. Set defaults for the whole app with `LocalImageDefaults`:

```kotlin
CompositionLocalProvider(LocalImageDefaults provides ImageDefaults(placeholder = Placeholder.Shimmer)) { App() }
```

## A list and its detail page

The detail page can start with the small picture that is already in memory:

```kotlin
KiteImage(ImageRequest(photo.large) { preview(photo.small) }, photo.title)
```

`PreloadImages` downloads the next items before they come onto the screen:

```kotlin
val list = rememberLazyListState()
PreloadImages(list, photos) { it.url }
LazyColumn(state = list) { … }
```

Without a `size`, it only downloads the files. With a `size` in pixels, the pictures are ready in memory.

## Looks

A `Look` changes how a picture is drawn. It does not change the pixels, so all looks share one picture in the cache.

```kotlin
Look {
    shape = RoundedCornerShape(12.dp)
    focus = FocalPoint(0.5f, 0.2f) // keeps the face in view when the picture is cropped
    border(1.dp, Color.Gray)
}
```

!!! warning
    `blur` of a look needs Android 12 or newer. For older versions, change the pixels: `ImageRequest(url) { transform(Blur(12)) }`.

## Animations

Animations start by themselves. To control one, pass a `Playback`:

```kotlin
val playback = rememberPlayback()
KiteImage("https://example.com/party.gif", "A party", playback = playback)
Button({ playback.isPlaying = !playback.isPlaying }) { Text("Stop or play") }
```

Images with the same `Playback` move in step. When the user has switched off animations in the system, only the first frame
is shown.

## State and transitions

`rememberImageState()` tells you what an image does. It has the `phase`, the `image`, the `trace` and `reload()`.

`transition` decides how a new picture takes the place of the old one. The default is a short crossfade. A picture that is
in memory is shown without one.

`whenModelChanges = WhenModelChanges.KeepOld` keeps the old picture until the new one is ready.

## Painter

Prefer `KiteImage`. For an API that takes only a `Painter`, there is `rememberKiteImagePainter(url, size = IntSize(48, 48))`.
A painter does not know where it is drawn, so you give the size in pixels.

## Finding problems

`LocalImageDebug provides true` draws a frame around each picture:

- green: from memory
- blue: from disk, or from this device
- orange: from the network
- red: an error
