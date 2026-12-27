package io.github.yuroyami.kiteimage.sample

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import io.github.yuroyami.kiteimage.ImageLoader
import io.github.yuroyami.kiteimage.compose.KiteImage
import io.github.yuroyami.kiteimage.compose.Look
import io.github.yuroyami.kiteimage.compose.Placeholder
import io.github.yuroyami.kiteimage.compose.PreloadImages
import io.github.yuroyami.kiteimage.configure

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 29) window.decorView.isForceDarkAllowed = false
        WindowCompat.enableEdgeToEdge(window)
        // The sample is always light, so the system icons are always dark.
        WindowCompat.getInsetsController(window, window.decorView).run {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }
        // The checks and the scroll measurement need a screen that stays on.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        ImageLoader.configure(this)
        // `adb shell am start -n …/.MainActivity --ei tab 3` opens a tab.
        val start = intent.getIntExtra("tab", 0)
        setContent { MaterialTheme { App(start) } }
    }
}

private val photos = (10..209).map { "https://picsum.photos/id/$it/400/400" }

@Composable
private fun App(start: Int) {
    var tab by remember { mutableStateOf(start) }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding()) {
            Row { for ((index, title) in listOf("Photos", "Formats", "Looks", "Checks").withIndex()) TextButton({ tab = index }) { Text(title) } }
            when (tab) { 0 -> Photos(); 1 -> Formats(); 2 -> Looks(); else -> ChecksTab() }
        }
    }
}

@Composable
private fun Photos() {
    val list = rememberLazyGridState()
    PreloadImages(list, photos, ahead = 12) { it }
    LazyVerticalGrid(GridCells.Fixed(3), state = list, contentPadding = PaddingValues(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        items(photos) { KiteImage(it, null, Modifier.fillMaxWidth(), contentScale = ContentScale.Crop, expectedAspectRatio = 1f, placeholder = Placeholder.Shimmer) }
    }
}

@Composable
private fun Formats() {
    LazyVerticalGrid(GridCells.Fixed(3), contentPadding = PaddingValues(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(assetNames) { name ->
            Column {
                KiteImage("file:///android_asset/$name", name, Modifier.size(110.dp))
                Text(name, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun Looks() {
    val photo = photos[12]
    Column(Modifier.padding(16.dp), Arrangement.spacedBy(16.dp)) {
        KiteImage(photo, null, Modifier.size(160.dp), contentScale = ContentScale.Crop, look = Look { shape = CircleShape; border(4.dp, Color(0xFF2F6FDE)) })
        KiteImage(photo, null, Modifier.size(160.dp), contentScale = ContentScale.Crop, look = Look { shape = RoundedCornerShape(24.dp); blur = 8.dp })
        KiteImage(R.drawable.photo, null, Modifier.size(160.dp))
    }
}

@Composable
private fun ChecksTab() {
    val lines = remember { mutableStateListOf<String>() }
    LaunchedEffect(Unit) { runChecks { lines += it } }
    LazyColumn(Modifier.padding(8.dp)) { items(lines) { Text(it, style = MaterialTheme.typography.bodySmall) } }
}
