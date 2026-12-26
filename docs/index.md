# KiteImage

KiteImage is an image loader for Compose Multiplatform. One call shows a picture from the network, a file or a resource:

```kotlin
KiteImage("https://example.com/cat.jpg", contentDescription = "My cat")
```

![The sample app with a grid of photos](images/sample.webp)

The library is not published to Maven Central yet. Version 0.2.0 will be the first one.

## Where to go next

- [Compose](guide/compose.md) explains the composable, placeholders, animations and lists.
- [Caching](guide/caching.md) explains what is kept, for how long, and how to change it.
- [Loader](guide/loader.md) explains the settings, your own types, and errors.
- [Testing](guide/testing.md) shows how to test a screen with pictures.
