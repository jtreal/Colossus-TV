// Colossus TV, 26 December 2026. GPL-3.0.
package app.tiviate.ui.glass

import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import app.tiviate.ui.components.FocusSurface
import app.tiviate.ui.t

@Composable
internal fun TabletBack(modifier: Modifier = Modifier, action: (() -> Unit)? = null) {
    val dispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    FocusSurface(
        onClick = { if (action != null) action() else dispatcher?.onBackPressed() },
        modifier = modifier.size(48.dp).border(1.dp, Color.White.copy(alpha = .35f), CircleShape),
        shape = CircleShape,
        container = Color(0xcc102e68),
        focusedContainer = Color(0xff1563cb),
        scale = 1.04f,
    ) {
        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = t("Back"),
            modifier = Modifier.align(Alignment.Center).size(26.dp), tint = Color.White)
    }
}
