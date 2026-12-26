# Caching

KiteImage has two caches. The memory cache holds decoded pixels. The store holds the original files on disk. The web has no
store, because the browser has its own.

## Freshness

The loader follows the headers of the server, such as `Cache-Control` and `ETag`.

A stored file that is too old is still shown at once. The loader then asks the server in the background. If the server has a
new picture, it replaces the old one.

Change the rule for one host, or for one request:

```kotlin
ImageLoader.configure {
    cacheRule("avatars.example.com", CacheRule.AtLeast(1.hours))
}
```

To ask the server first, use `refresh()` in the request:

```kotlin
ImageRequest(url) { refresh() }
```

## Signed addresses

Some servers add a signature to each address, and the signature changes every hour. To the loader, that is a new picture each
time. Tell it which parts to ignore:

```kotlin
ImageLoader.configure { ignoreQuery(*SignedUrls.S3) }
```

## Private pictures

- Pictures that one user may see belong to an account: `ImageRequest(url) { account(user.id) }`. They are never shown to another account.
- `store { wrap(cipher) }` sends every file through your own `StoreCipher`, for example to encrypt it.
- `store { off() }` keeps nothing on disk.

## Limits

```kotlin
ImageLoader.configure {
    memory { windows = 4f }        // four windows full of pixels
    store { maxBytes = 200.MB }
}
```

The loader gives memory back when the system runs low, or while the app is hidden. A picture that is on the screen is never
removed.
