package io.github.yuroyami.kiteimage.compose.resources

import io.github.yuroyami.kiteimage.ImageLoaderBuilder
import io.github.yuroyami.kiteimage.ImageSource
import io.github.yuroyami.kiteimage.InternalKiteImageApi
import io.github.yuroyami.kiteimage.KiteImageModule
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.ResourceEnvironment
import org.jetbrains.compose.resources.getDrawableResourceBytes
import org.jetbrains.compose.resources.getSystemResourceEnvironment

/** Lets a loader read pictures such as `Res.drawable.photo`. A module registers itself, so you rarely call this. */
public fun ImageLoaderBuilder.composeResources() {
    source(DrawableResource::class) { resource -> sourceOf(resource) }
}

/** Runs [composeResources] for every loader. */
@InternalKiteImageApi
public class ComposeResourcesModule : KiteImageModule {
    override fun ImageLoaderBuilder.install() { composeResources() }
}

private val lock = SynchronizedObject()
private val numbers = HashMap<Pair<DrawableResource, ResourceEnvironment>, Int>()

/** The name of a resource is private, so each one gets a number. The dark or the French variant is another picture. */
@OptIn(ExperimentalResourceApi::class)
private fun sourceOf(resource: DrawableResource): ImageSource {
    val environment = getSystemResourceEnvironment()
    val number = synchronized(lock) { numbers.getOrPut(resource to environment) { numbers.size } }
    return ImageSource.Bytes("drawable:$number") { getDrawableResourceBytes(environment, resource) }
}
