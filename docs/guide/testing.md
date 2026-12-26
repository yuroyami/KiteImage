# Testing

`kiteimage-test` has a loader with fixed answers. It needs no network and no decoder.

```kotlin
val loader = FakeImageLoader {
    on("https://example.com/cat.jpg") returns solid(0xFFFF0000, 100, 100)
    on("https://example.com/gone.jpg") fails ImageError.NetworkDisabled()
    on("https://example.com/slow.jpg").staysLoading()
}

composeRule.setContent {
    CompositionLocalProvider(LocalImageLoader provides loader) { MyScreen() }
}
```

Any other model gives a gray picture. `loader.requests` lists what the screen asked for.

A fake picture is there in the first frame, so a screenshot test needs no waiting.
