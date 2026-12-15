package app.reelbox

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

val TABS: List<Pair<String, ImageVector>> = listOf("Home" to Icons.Filled.Home, "Library" to Icons.Filled.VideoLibrary, "Settings" to Icons.Filled.Settings)

/* Each design composes its own app shell around the same content */
@Composable
fun Shell(d: Design, tab: Int, onTab: (Int) -> Unit, content: @Composable () -> Unit) {
    when (d.nav) {
        Nav.Bar -> Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) { content() }
            NavigationBar { TABS.forEachIndexed { i, (l, ic) -> NavigationBarItem(tab == i, { onTab(i) }, { Icon(ic, null) }, label = { Text(l) }) } }
        }
        Nav.Expressive -> Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) { content() }
            ShortNavigationBar { TABS.forEachIndexed { i, (l, ic) -> ShortNavigationBarItem(tab == i, { onTab(i) }, { Icon(ic, null) }, { Text(l) }) } }
        }
        Nav.Minimal -> Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) { content() }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            NavigationBar(containerColor = MaterialTheme.colorScheme.background, tonalElevation = 0.dp) {
                TABS.forEachIndexed { i, (l, ic) -> NavigationBarItem(tab == i, { onTab(i) }, { Icon(ic, l) }, alwaysShowLabel = false) }
            }
        }
        Nav.Tabs -> Box(Modifier.fillMaxSize()) { content(); TopTabs(d, tab, onTab) }
        Nav.Rail -> if (LocalConfiguration.current.screenWidthDp >= 600) Row(Modifier.fillMaxSize()) {
            NavigationRail(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                Spacer(Modifier.weight(1f))
                TABS.forEachIndexed { i, (l, ic) -> NavigationRailItem(tab == i, { onTab(i) }, { Icon(ic, null) }, label = { Text(l) }) }
                Spacer(Modifier.weight(1f))
            }
            Box(Modifier.weight(1f)) { content() }
        } else Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) { content() }
            Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer).navigationBarsPadding()) {
                TABS.forEachIndexed { i, (l, ic) ->
                    val on = tab == i
                    val tint = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    Column(Modifier.weight(1f).clickable { onTab(i) }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.fillMaxWidth().height(3.dp).background(if (on) MaterialTheme.colorScheme.primary else Color.Transparent))
                        Icon(ic, null, Modifier.padding(top = 8.dp), tint = tint)
                        Text(l, Modifier.padding(bottom = 8.dp), color = tint, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
        Nav.Header -> Column(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxWidth().background(Color(0xFF161616)).statusBarsPadding()) {
                Text("Reelsbox", Modifier.padding(16.dp, 12.dp, 16.dp, 4.dp), color = Color.White, style = MaterialTheme.typography.titleMedium)
                Row(Modifier.padding(horizontal = 8.dp)) {
                    TABS.forEachIndexed { i, (l, _) ->
                        Column(Modifier.clickable { onTab(i) }.padding(horizontal = 8.dp)) {
                            Text(l, Modifier.padding(vertical = 10.dp), color = Color.White.copy(alpha = if (tab == i) 1f else .6f), style = MaterialTheme.typography.labelLarge)
                            Box(Modifier.height(3.dp).fillMaxWidth().background(if (tab == i) Color(0xFF4589FF) else Color.Transparent))
                        }
                    }
                }
            }
            Box(Modifier.weight(1f)) { content() }
        }
        Nav.Floating -> Box(Modifier.fillMaxSize()) {
            content()
            Surface(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 32.dp, vertical = 12.dp),
                shape = RoundedCornerShape(32.dp), color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = .94f), shadowElevation = 8.dp,
                border = BorderStroke(.5.dp, MaterialTheme.colorScheme.outlineVariant)) {
                Row(Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                    TABS.forEachIndexed { i, (l, ic) ->
                        val tint = if (tab == i) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(24.dp)).clickable { onTab(i) }.padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(ic, null, tint = tint)
                            Text(l, color = tint, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TopTabs(d: Design, tab: Int, onTab: (Int) -> Unit) {
    val onVideo = tab == 0
    val ink = if (onVideo) Color.White else MaterialTheme.colorScheme.onSurface
    val bg = if (onVideo) Color.Transparent else MaterialTheme.colorScheme.background
    Row(Modifier.fillMaxWidth().background(bg).statusBarsPadding().height(48.dp).padding(horizontal = 16.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        TABS.forEachIndexed { i, (label, _) ->
            val on = tab == i
            val text = if (d.id == "swiss") label.uppercase() else label
            if (d.id == "geist") {
                Box(Modifier.clip(MaterialTheme.shapes.small).border(1.dp, if (on) ink else ink.copy(alpha = .25f), MaterialTheme.shapes.small).clickable { onTab(i) }.padding(horizontal = 12.dp, vertical = 6.dp)) {
                    Text(text, color = if (on) ink else ink.copy(alpha = .6f), style = MaterialTheme.typography.labelLarge)
                }
            } else {
                Column(Modifier.clickable { onTab(i) }.padding(vertical = 6.dp)) {
                    Text(text, color = if (on) ink else ink.copy(alpha = .55f), style = MaterialTheme.typography.labelLarge)
                    Box(Modifier.padding(top = 4.dp).height(2.dp).fillMaxWidth().background(if (on) ink else Color.Transparent))
                }
            }
        }
    }
}

/* Browsing is also per design: grid, captioned columns, or a table */
@Composable
@OptIn(ExperimentalFoundationApi::class)
fun LibraryList(shown: List<Video>, d: Design, picked: Set<Long>, hold: (Video) -> Unit, open: (Video) -> Unit) {
    when (d.browse) {
        Browse.Grid -> LazyVerticalGrid(GridCells.Fixed(3), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(shown, key = { it.id }) { v -> VideoCell(v, v.id in picked, { hold(v) }) { open(v) } }
        }
        Browse.Captioned -> LazyVerticalGrid(GridCells.Fixed(2), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            items(shown, key = { it.id }) { v ->
                Column(Modifier.background(if (v.id in picked) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent).combinedClickable(onLongClick = { hold(v) }, onClick = { open(v) })) {
                    Thumbnail(v, Modifier.fillMaxWidth().aspectRatio(.8f).clip(MaterialTheme.shapes.small))
                    Text(v.name, Modifier.padding(top = 6.dp), maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                    Text(v.source.uppercase(), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        Browse.Table -> LazyColumn {
            items(shown, key = { it.id }) { v ->
                Row(Modifier.fillMaxWidth().background(if (v.id in picked) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent).combinedClickable(onLongClick = { hold(v) }, onClick = { open(v) }).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Thumbnail(v, Modifier.size(44.dp).clip(MaterialTheme.shapes.extraSmall))
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(v.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                        Text(v.source, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                    }
                    Text("${v.size / 1_000_000} MB", fontFamily = if (d.mono) FontFamily.Monospace else null, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
}

@Composable
fun Preview(d: Design, dark: Boolean) {
    val c = d.scheme(dark)
    val shape = RoundedCornerShape(10.dp)
    Box(Modifier.size(56.dp, 100.dp).clip(shape).background(c.background).border(1.dp, c.outline.copy(alpha = .6f), shape)) {
        Box(Modifier.align(Alignment.Center).size(30.dp, 44.dp).clip(RoundedCornerShape(2.dp)).background(c.surfaceContainer))
        fun Modifier.line(w: Int, on: Boolean) = this.size(w.dp, 2.dp).background(if (on) c.primary else c.onSurfaceVariant)
        when (d.nav) {
            Nav.Bar, Nav.Expressive -> Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(16.dp).background(c.surfaceContainer)) { Box(Modifier.align(Alignment.Center).size(18.dp, 7.dp).clip(CircleShape).background(c.secondaryContainer)) }
            Nav.Minimal -> Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) { Box(Modifier.fillMaxWidth().height(1.dp).background(c.outline)); Box(Modifier.align(Alignment.CenterHorizontally).padding(vertical = 6.dp).size(4.dp).clip(CircleShape).background(c.primary)) }
            Nav.Tabs -> Row(Modifier.padding(6.dp), Arrangement.spacedBy(4.dp)) { Box(Modifier.line(10, true)); Box(Modifier.line(10, false)); Box(Modifier.line(10, false)) }
            Nav.Rail -> Box(Modifier.align(Alignment.CenterStart).fillMaxHeight().width(8.dp).background(c.surfaceContainer))
            Nav.Header -> Box(Modifier.fillMaxWidth().height(16.dp).background(Color(0xFF161616))) { Box(Modifier.align(Alignment.BottomStart).padding(start = 4.dp).size(12.dp, 2.dp).background(Color(0xFF4589FF))) }
            Nav.Floating -> Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp).size(40.dp, 12.dp).clip(CircleShape).background(c.surfaceContainer).border(.5.dp, c.outline, CircleShape))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DesignPicker(store: Store, close: () -> Unit) {
    val dark = when (store.get("mode", "Dark")) { "Light" -> false; "System" -> isSystemInDarkTheme(); else -> true }
    val current = store.get("design", "m3")
    ModalBottomSheet(close) {
        LazyColumn {
            item { Text("Design", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.titleLarge) }
            items(DESIGNS, key = { it.id }) { d ->
                Row(Modifier.fillMaxWidth().clickable { store.set("design", d.id) }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Preview(d, dark)
                    Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                        Text(if (d.id == "m3") d.name else "${d.name}  (beta)", style = MaterialTheme.typography.titleMedium)
                        Text(d.note, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                    RadioButton(current == d.id, { store.set("design", d.id) })
                }
            }
        }
    }
}
