// Colossus TV, 26 December 2026. GPL-3.0.
package app.tiviate.ui.glass

import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
internal fun TabletBack(modifier: Modifier = Modifier, action: (() -> Unit)? = null) {
    val dispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    Pill("Back", Icons.AutoMirrored.Rounded.ArrowBack, small = true, modifier = modifier) {
        if (action != null) action() else dispatcher?.onBackPressed()
    }
}
