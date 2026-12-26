# Loader

`ImageLoader.default` works without setup. To change it, call `configure` once at the start of the app:

```kotlin
ImageLoader.configure {
    network { userAgent = "MyApp/1.0" }
    store { appName = "myapp" }
}
```

On a desktop system, set `appName`. It names the folder of the cache. On Android, pass the application: `ImageLoader.configure(context) { … }`. Without this call, KiteImage looks for the application by itself.

`ImageLoader { … }` makes a second loader with its own caches. Give it to a part of the UI with `LocalImageLoader`.

## What it can load

| Model | Platforms |
|---|---|
| `https:`, `http:`, `data:` and `file:` addresses, paths, `ByteArray` | all |
| `File`, `Path`, `URI`, `URL`, also inside a jar | JVM |
| `Uri`, `File`, `Bitmap`, `content:`, `file:///android_asset/…`, `R.drawable.photo` | Android |
| `NSURL`, `NSData` | iOS, macOS |
| `Res.drawable.photo` | all, with `kiteimage-compose-resources` |

Paths work where there is a file system, so not on the web.

Teach the loader your own types:

```kotlin
ImageLoader.configure { source<Song> { it.coverUrl } }

KiteImage(song, contentDescription = song.title)
```

## Requests

```kotlin
ImageRequest(url) {
    size(256, 256)
    header("Authorization", token, sensitive = true)
    transform(Grayscale)
}
```

A sensitive header is not sent to another host after a redirect, and it is not written into logs.

## Your own HTTP client

```kotlin
ImageLoader.configure { network { transport = KtorTransport(client) } }
```

Without it, the loader uses the client of the system: `java.net.http` on the JVM, `HttpURLConnection` on Android,
`NSURLSession` on Apple systems and `fetch` in the browser.

!!! note
    In a browser, a server must allow other sites to read its pictures (CORS). KiteImage cannot change that.

## Errors

`result.error` is an `ImageError`. Each kind has its own type, for example `ImageError.Http` with the status, or
`ImageError.NotAnImage` with the first bytes of the answer.

`result.trace` has every step with its time. `loader.explain(request)` tells what a load would do, without doing it.

## Servers

A server that loads addresses of its users must not open its own network to them:

```kotlin
val loader = ImageLoader {
    network { publicHostsOnly = true; maxDownloadBytes = 10.MB }
    memorySafe()
}
```

- `publicHostsOnly` refuses private and local addresses, also after a redirect. It works on the JVM and Android.
- `memorySafe` decodes with ImageKodec only. It is written in Kotlin, so a harmful file cannot reach native code.
