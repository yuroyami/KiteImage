# Module kiteimage-core

The loader without any UI. Start with [io.github.yuroyami.kiteimage.ImageLoader].

- `ImageRequest` says what to load, and how.
- `ImageSlot` holds the behaviour of one place on the screen, for your own UI toolkit.
- `ImageEngine` and `HttpTransport` are the points where you connect a decoder or an HTTP client.
