# KiteImage

KiteImage is an image loader for Compose Multiplatform. One call shows a picture from the network, a file or a resource:

```kotlin
KiteImage("https://example.com/cat.jpg", contentDescription = "My cat")
```

![The sample app with a grid of photos](images/sample.webp)

Add `io.github.yuroyami:kiteimage:0.2.0` to your dependencies. The library is on Maven Central. You need Kotlin 2.5.0 or later in Gradle, or Kotlin Toolchain 0.15.0 or later.

## Where to go next

- [Compose](guide/compose.md) explains the composable, placeholders, animations and lists.
- [Caching](guide/caching.md) explains what is kept, for how long, and how to change it.
- [Loader](guide/loader.md) explains the settings, your own types, and errors.
- [Testing](guide/testing.md) shows how to test a screen with pictures.
