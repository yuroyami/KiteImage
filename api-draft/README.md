# The planned API

These files declare the public API that [the plan](https://github.com/yuroyami/KiteImage/issues/1) describes. There is no
implementation: every function body is `TODO()`. The files show that the names, types and defaults fit together.

| Folder | Contents | Module later |
|---|---|---|
| `src/core` | loader, request, sources, images, events, errors, caches, hooks, decoders, network, `ImageSlot` | `kiteimage-core` |
| `src/compose` | `KiteImage`, state, look, transitions, preloading, zoom | `kiteimage-compose`, `kiteimage-zoom` |
| `src/extras` | drawing, export, SVG, PDF, video, the test loader | the modules of the same names |
| `src/examples` | the examples from the plan | |

To compile it:

```bash
./kotlin build -p jvm -m api-draft
```

The module builds for the JVM only, because that is enough to check types. It leaves out the parts that need Android,
Apple or a browser: `toIcon()`, `RemoteViews`, Glance, `ImageView.load`, `UIImageView.load` and `useCacheStorage()`.
