package io.github.yuroyami.kiteimage

/** Marks the builders of KiteImage, so that a nested block cannot call the outer builder by accident. */
@DslMarker
public annotation class KiteImageDsl

/** Used between the modules of KiteImage. It can change in every version. */
@RequiresOptIn("This API is used between the modules of KiteImage and can change in every version.")
@Retention(AnnotationRetention.BINARY)
public annotation class InternalKiteImageApi
