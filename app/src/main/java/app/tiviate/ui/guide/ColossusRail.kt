// Modified for Colossus TV on 2026-12-26. See NOTICE and LICENSE.
package app.tiviate.ui.guide

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import app.tiviate.ui.ColossusMark
import app.tiviate.ui.LocalNavigator
import app.tiviate.ui.Screen
import app.tiviate.ui.t
import app.tiviate.ui.theme.Tokens

/** The touch rail leaves focus with the EPG for viewers who connect a keyboard or a remote. */
@Composable
internal fun ColossusRail(
    favourite: Boolean, allowGroups: Boolean, kids: Boolean,
    onMenu: () -> Unit, onGroups: () -> Unit, onStars: () -> Unit,
) {
    val nav = LocalNavigator.current
    Column(Modifier.width(76.dp).fillMaxHeight().background(Color(0xff061442))
        .verticalScroll(rememberScrollState()).padding(vertical=14.dp).testTag("colossus_rail"),
        horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(5.dp)) {
        ColossusMark(Modifier.size(40.dp))
        Spacer(Modifier.height(9.dp))
        // A full-screen channel may itself have opened this guide. Do not send a touch user
        // straight back to the same stream when they are trying to leave playback.
        app.tiviate.ui.glass.TabletBack(Modifier.focusProperties { canFocus = false }.testTag("guide_exit")) {
            if (nav.current == Screen.Guide) {
                if (nav.previous == Screen.Player || !nav.canGoBack) nav.replaceAll(Screen.Home)
                else nav.back()
            }
        }
        RailKey(Icons.Rounded.Home, "Home", false) { nav.replaceAll(Screen.Home) }
        RailKey(Icons.Rounded.Menu, t("Menu"), false, onMenu)
        RailKey(Icons.Rounded.Search, t("Search"), false) { nav.push(Screen.Search) }
        RailKey(Icons.Rounded.LiveTv, t("Groups"), !favourite, onGroups)
        if(allowGroups) RailKey(Icons.Rounded.Star, t("Favourites"), favourite, onStars)
        if (!kids) {
            RailKey(Icons.Rounded.Tv, "TV Series", false) { nav.library(true) }
            RailKey(Icons.Rounded.Movie, t("Movies"), false) { nav.library(false) }
            RailKey(Icons.Rounded.Public, "Online Sources", false) { nav.push(Screen.OnlineSources) }
            RailKey(Icons.Rounded.GridView, t("Multi-view"), false) { nav.push(Screen.MultiView) }
            RailKey(Icons.Rounded.VideoLibrary, t("Recordings"), false) { nav.push(Screen.Recordings) }
            RailKey(Icons.Rounded.PlaylistAdd, t("Playlists"), false) {
                app.tiviate.ui.settings.settingsOpenSection("Playlists")
                nav.push(Screen.Settings)
            }
            RailKey(Icons.Rounded.Settings, t("Settings"), false) { nav.push(Screen.Settings) }
        }
    }
}

@Composable
private fun RailKey(icon: ImageVector, name: String, selected: Boolean, onClick: () -> Unit) {
    Column(Modifier.width(70.dp).heightIn(min=55.dp).clip(RoundedCornerShape(9.dp))
        .background(if(selected) Color(0xff184ea6) else Color.Transparent)
        .focusProperties { canFocus = false }.clickable(onClick=onClick).padding(vertical=6.dp),
        horizontalAlignment=Alignment.CenterHorizontally, verticalArrangement=Arrangement.Center) {
        Icon(icon, contentDescription=null, tint=if(selected) Color(0xff9ed0ff) else Tokens.TextSecondary,modifier=Modifier.size(23.dp))
        Text(name,Modifier.padding(top=3.dp),maxLines=2, textAlign=androidx.compose.ui.text.style.TextAlign.Center, overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            style=TextStyle(fontSize=10.5.sp, fontWeight=FontWeight.Medium, color=if(selected) Tokens.Text else Tokens.TextSecondary))
    }
}

@Composable
internal fun TimeJump(label: String, action: () -> Unit) {
    Box(Modifier.height(44.dp).widthIn(min=54.dp).clip(Tokens.SmallShape).background(Tokens.Surface)
        .focusProperties { canFocus=false }.clickable(onClick=action).padding(horizontal=13.dp), contentAlignment=Alignment.Center) {
        Text(label, maxLines=1, style=TextStyle(color=Tokens.Cyan,fontSize=13.sp,fontWeight=FontWeight.SemiBold))
    }
}
