package com.ihe1b.downloader.ui.music

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ihe1b.downloader.R
import com.ihe1b.downloader.music.AccountState
import com.ihe1b.downloader.music.Detail
import com.ihe1b.downloader.music.HOME_CHIPS
import com.ihe1b.downloader.music.ItemKind
import com.ihe1b.downloader.music.MusicItem
import com.ihe1b.downloader.music.MusicLibrary
import com.ihe1b.downloader.music.MusicSection
import com.ihe1b.downloader.music.MusicUi
import com.ihe1b.downloader.music.PlayerUi
import com.ihe1b.downloader.music.SearchType
import com.ihe1b.downloader.ui.C
import com.ihe1b.downloader.ui.pressable
import java.util.Calendar

/** Everything the Music screens can ask for (wired in MainActivity). */
class MusicActions(
    val vm: com.ihe1b.downloader.music.MusicViewModel,
    val item: ItemActions,
    val onConnect: () -> Unit,
    val onDisconnect: () -> Unit,
)

@Composable
fun MusicScreen(ui: MusicUi, lib: MusicLibrary, player: PlayerUi, account: AccountState, a: MusicActions) {
    var addTarget by remember { mutableStateOf<MusicItem?>(null) }
    var askConnect by remember { mutableStateOf(false) }
    val actions = ItemActions(
        onPlay = a.item.onPlay, onOpen = a.item.onOpen, onQueue = a.item.onQueue, onLike = a.item.onLike, isLiked = a.item.isLiked,
        onAddToPlaylist = { addTarget = it }, onDownloadAudio = a.item.onDownloadAudio, onDownloadVideo = a.item.onDownloadVideo,
    )
    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding()) {
        val detail = ui.stack.lastOrNull()
        if (detail == null) {
            Header(ui, account, a, onConnect = { askConnect = true })
            AnimatedContent(ui.section, transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(120)) }, label = "music") { s ->
                when (s) {
                    MusicSection.HOME -> MusicHome(ui, lib, player, account, a, actions, onConnect = { askConnect = true })
                    MusicSection.EXPLORE -> MusicExplore(ui, lib, player, a, actions)
                    MusicSection.LIBRARY -> MusicLibraryScreen(lib, account, a, onConnect = { askConnect = true })
                }
            }
        } else if (detail == Detail.Library) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = C.Text, modifier = Modifier.size(44.dp).pressable { a.vm.back() }.padding(10.dp))
                Text(detail.title, color = C.Text, fontSize = 19.sp, fontWeight = FontWeight.Bold)
            }
            MusicLibraryScreen(lib, account, a, onConnect = { askConnect = true })
        } else {
            DetailScreen(detail, ui, lib, player, a, actions)
        }
    }
    MusicDialogs(addTarget, { addTarget = null }, askConnect, { askConnect = false }, lib, a)
}

/**
 * ihe1b Music as a section of the Home page (no lazy lists: Home scrolls as one page).
 * Lists, playlists, library and channels open full screen on top of Home via [MusicScreen].
 */
@Composable
fun MusicHomeSection(ui: MusicUi, lib: MusicLibrary, player: PlayerUi, account: AccountState, a: MusicActions) {
    var addTarget by remember { mutableStateOf<MusicItem?>(null) }
    var askConnect by remember { mutableStateOf(false) }
    val actions = ItemActions(
        onPlay = a.item.onPlay, onOpen = a.item.onOpen, onQueue = a.item.onQueue, onLike = a.item.onLike, isLiked = a.item.isLiked,
        onAddToPlaylist = { addTarget = it }, onDownloadAudio = a.item.onDownloadAudio, onDownloadVideo = a.item.onDownloadVideo,
    )
    val vm = a.vm
    androidx.compose.runtime.LaunchedEffect(Unit) { vm.loadChipOnce() }
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_music), null, tint = C.PurpleLight, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                "Music" + (account.identity?.name?.let { " · ${it.substringBefore(' ')}" } ?: ""),
                color = C.Text, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f),
            )
            SmallPill("Library") { vm.open(Detail.Library) }
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(HOME_CHIPS) { i, c -> ChipButton(c.label, ui.chip == i) { vm.loadChip(i) } }
        }
        Spacer(Modifier.height(10.dp))
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QuickTile("Liked songs", "${lib.liked.size}", Modifier.weight(1f)) { vm.open(Detail.LocalLiked) }
                QuickTile("My playlists", "${lib.playlists.size}", Modifier.weight(1f)) { vm.open(Detail.Playlists) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (account.connected) {
                    QuickTile("Liked on YouTube", "Your account", Modifier.weight(1f)) { vm.open(Detail.YtLiked) }
                    QuickTile("Subscriptions", "Your channels", Modifier.weight(1f)) { vm.open(Detail.Subscriptions) }
                } else {
                    QuickTile("Connect YouTube", "Likes & subscriptions", Modifier.weight(1f), accent = true) { askConnect = true }
                    QuickTile("Downloaded", "Play offline", Modifier.weight(1f)) { vm.open(Detail.Downloaded) }
                }
            }
        }
        if (lib.history.isNotEmpty()) {
            SectionTitle("Recently played", "See all") { vm.open(Detail.History) }
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                itemsIndexed(lib.history.take(15), key = { _, it -> it.id }) { i, it ->
                    Column(Modifier.width(130.dp).clickable { vm.play(lib.history, i) }) {
                        NetImage(it.artwork, Modifier.size(width = 130.dp, height = 130.dp))
                        Text(it.title, color = C.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                        if (it.channel.isNotBlank()) Text(it.channel, color = C.TextMute, fontSize = 12.sp, maxLines = 1)
                    }
                }
            }
        }
        SectionTitle(HOME_CHIPS[ui.chip].label)
        ui.chipList.items.forEach { it ->
            androidx.compose.runtime.key("c" + it.kind + it.id) {
                ItemRow(it, actions, playing = it.id == player.current?.id, onClick = {
                    if (it.playable) vm.play(ui.chipList.items, ui.chipList.items.indexOf(it)) else vm.openItem(it)
                })
            }
        }
        ListFooter(ui.chipList, "Nothing found", onRetry = { vm.loadChip(ui.chip) }, onMore = { vm.loadChip(ui.chip, more = true) })
    }
    MusicDialogs(addTarget, { addTarget = null }, askConnect, { askConnect = false }, lib, a)
}

@Composable
private fun MusicDialogs(
    addTarget: MusicItem?, clearAdd: () -> Unit,
    askConnect: Boolean, clearConnect: () -> Unit,
    lib: MusicLibrary, a: MusicActions,
) {
    addTarget?.let { item ->
        AddToPlaylistDialog(
            item, lib.playlists,
            onPick = { a.vm.addToPlaylist(it, item); clearAdd() },
            onCreate = { a.vm.createPlaylist(it, item); clearAdd() },
            onDismiss = clearAdd,
        )
    }
    if (askConnect) {
        // Explain the access before Google's own screen opens.
        AlertDialog(
            onDismissRequest = clearConnect,
            containerColor = C.Surface,
            title = { Text("Connect YouTube", color = C.Text) },
            text = {
                Text(
                    "ihe1b will be able to READ your liked videos, subscriptions and playlists. It can't post, like or change anything.\n\nYou sign in on Google's own page. ihe1b never sees your password. You can disconnect any time.",
                    color = C.TextDim, fontSize = 14.sp,
                )
            },
            confirmButton = { TextButton(onClick = { clearConnect(); a.onConnect() }) { Text("Continue", color = C.PurpleLight) } },
            dismissButton = { TextButton(onClick = clearConnect) { Text("Not now", color = C.TextDim) } },
        )
    }
}
@Composable
private fun Header(ui: MusicUi, account: AccountState, a: MusicActions, onConnect: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.foundation.Image(painterResource(R.drawable.ic_logo), null, Modifier.size(width = 40.dp, height = 30.dp))
            Spacer(Modifier.width(6.dp))
            Text("Music", color = C.Text, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
            Spacer(Modifier.weight(1f))
            Icon(Icons.Filled.Search, "Search", tint = C.Text, modifier = Modifier.size(38.dp).pressable { a.vm.setSection(MusicSection.EXPLORE) }.padding(7.dp))
            Spacer(Modifier.width(4.dp))
            if (account.connected) {
                NetImage(account.identity?.avatar, Modifier.size(32.dp).pressable { a.vm.setSection(MusicSection.LIBRARY) }, round = true, placeholderIcon = R.drawable.ic_library)
            } else {
                Icon(Icons.Filled.Person, "Connect YouTube", tint = C.TextDim, modifier = Modifier.size(38.dp).pressable(onClick = onConnect).padding(7.dp))
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MusicSection.entries.forEach { s ->
                val label = when (s) { MusicSection.HOME -> "Home"; MusicSection.EXPLORE -> "Explore"; MusicSection.LIBRARY -> "Library" }
                Text(
                    label, color = if (ui.section == s) C.Text else C.TextMute, fontSize = 15.sp,
                    fontWeight = if (ui.section == s) FontWeight.Bold else FontWeight.Medium,
                    modifier = Modifier.pressable { a.vm.setSection(s) }.padding(vertical = 6.dp, horizontal = 4.dp),
                )
            }
        }
    }
}

private fun greeting(): String = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
    in 5..11 -> "Good morning"
    in 12..17 -> "Good afternoon"
    else -> "Good evening"
}

// ---- HOME ----------------------------------------------------------------------------------------

@Composable
private fun MusicHome(ui: MusicUi, lib: MusicLibrary, player: PlayerUi, account: AccountState, a: MusicActions, actions: ItemActions, onConnect: () -> Unit) {
    val vm = a.vm
    // First chip loads when Music is first opened, not at app start.
    androidx.compose.runtime.LaunchedEffect(Unit) { vm.loadChipOnce() }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 200.dp)) {
        item {
            Text(
                greeting() + (account.identity?.name?.let { ", ${it.substringBefore(' ')}" } ?: ""),
                color = C.Text, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(HOME_CHIPS) { i, c -> ChipButton(c.label, ui.chip == i) { vm.loadChip(i) } }
            }
        }
        item {
            SectionTitle("Quick access")
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    QuickTile("Liked songs", "${lib.liked.size}", Modifier.weight(1f)) { vm.open(Detail.LocalLiked) }
                    QuickTile("My playlists", "${lib.playlists.size}", Modifier.weight(1f)) { vm.open(Detail.Playlists) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (account.connected) {
                        QuickTile("Liked on YouTube", "Your account", Modifier.weight(1f)) { vm.open(Detail.YtLiked) }
                        QuickTile("Subscriptions", "Your channels", Modifier.weight(1f)) { vm.open(Detail.Subscriptions) }
                    } else {
                        QuickTile("Connect YouTube", "Likes & subscriptions", Modifier.weight(1f), accent = true, onClick = onConnect)
                        QuickTile("Downloaded", "Play offline", Modifier.weight(1f)) { vm.open(Detail.Downloaded) }
                    }
                }
            }
        }
        if (lib.history.isNotEmpty()) item {
            SectionTitle("Recently played", "See all") { vm.open(Detail.History) }
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                itemsIndexed(lib.history.take(15), key = { _, it -> it.id }) { i, it ->
                    Column(Modifier.width(140.dp).clickable { vm.play(lib.history, i) }) {
                        NetImage(it.artwork, Modifier.size(width = 140.dp, height = 140.dp))
                        Text(it.title, color = C.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                        if (it.channel.isNotBlank()) Text(it.channel, color = C.TextMute, fontSize = 12.sp, maxLines = 1)
                    }
                }
            }
        }
        item { SectionTitle(HOME_CHIPS[ui.chip].label) }
        items(ui.chipList.items, key = { "c" + it.kind + it.id }) { it ->
            ItemRow(it, actions, playing = it.id == player.current?.id, onClick = {
                if (it.playable) vm.play(ui.chipList.items, ui.chipList.items.indexOf(it)) else vm.openItem(it)
            })
        }
        item { ListFooter(ui.chipList, "Nothing found", onRetry = { vm.loadChip(ui.chip) }, onMore = { vm.loadChip(ui.chip, more = true) }) }
    }
}

@Composable
private fun QuickTile(title: String, sub: String, modifier: Modifier, accent: Boolean = false, onClick: () -> Unit) {
    Column(
        modifier.height(64.dp).pressable(onClick = onClick).clip(RoundedCornerShape(12.dp))
            .background(if (accent) Brush.horizontalGradient(listOf(C.PurpleDeep, C.Purple)) else Brush.horizontalGradient(listOf(C.SurfaceHi, C.Surface)))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(title, color = C.Text, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(sub, color = if (accent) C.Text.copy(alpha = 0.8f) else C.TextMute, fontSize = 12.sp, maxLines = 1)
    }
}

// ---- EXPLORE -------------------------------------------------------------------------------------

@Composable
private fun MusicExplore(ui: MusicUi, lib: MusicLibrary, player: PlayerUi, a: MusicActions, actions: ItemActions) {
    val vm = a.vm
    val focus = LocalFocusManager.current
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.padding(16.dp).fillMaxWidth().height(48.dp).clip(RoundedCornerShape(24.dp)).background(C.Surface).border(1.dp, C.Stroke, RoundedCornerShape(24.dp)).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Search, null, tint = C.TextDim, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(8.dp))
            Box(Modifier.weight(1f)) {
                if (ui.query.isEmpty()) Text("Songs, videos, artists", color = C.TextMute, fontSize = 15.sp)
                BasicTextField(
                    ui.query, vm::setQuery, singleLine = true, textStyle = TextStyle(color = C.Text, fontSize = 15.sp), cursorBrush = SolidColor(C.PurpleLight),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focus.clearFocus(); vm.search() }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (ui.query.isNotEmpty()) Icon(Icons.Filled.Close, "Clear", tint = C.TextMute, modifier = Modifier.size(20.dp).pressable { vm.setQuery("") })
        }
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SearchType.entries.forEach { t -> ChipButton(t.label, ui.type == t) { vm.setType(t) } }
        }
        Spacer(Modifier.height(6.dp))
        val showHistory = !ui.results.loaded && !ui.results.loading
        if (showHistory) {
            LazyColumn(contentPadding = PaddingValues(bottom = 200.dp)) {
                if (lib.searches.isNotEmpty()) item { SectionTitle("Recent searches", "Clear") { com.ihe1b.downloader.music.MusicStore.clearSearches() } }
                items(lib.searches) { q ->
                    Text(q, color = C.TextDim, fontSize = 15.sp, modifier = Modifier.fillMaxWidth().clickable { vm.setQuery(q); vm.search() }.padding(horizontal = 16.dp, vertical = 12.dp))
                }
                if (lib.searches.isEmpty()) item {
                    Text("Search YouTube without an account.", color = C.TextMute, fontSize = 14.sp, modifier = Modifier.padding(16.dp))
                }
            }
        } else {
            ItemList(
                ui.results.items, actions, player.current?.id,
                footer = { ListFooter(ui.results, "No results", onRetry = { vm.search() }, onMore = { vm.search(more = true) }) },
            )
        }
    }
}

// ---- LIBRARY -------------------------------------------------------------------------------------

@Composable
private fun MusicLibraryScreen(lib: MusicLibrary, account: AccountState, a: MusicActions, onConnect: () -> Unit) {
    val vm = a.vm
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 200.dp)) {
        item {
            Column(Modifier.padding(16.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(C.Surface).padding(14.dp)) {
                if (account.connected) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        NetImage(account.identity?.avatar, Modifier.size(40.dp), round = true, placeholderIcon = R.drawable.ic_library)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(account.identity?.name ?: "YouTube account", color = C.Text, fontWeight = FontWeight.Bold)
                            Text("Connected · read-only", color = Color(0xFF4ADE80), fontSize = 12.sp)
                        }
                    }
                    account.error?.let { Text(it, color = Color(0xFFF87171), fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp)) }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SmallPill(if (account.error != null) "Reconnect" else "Switch account", primary = account.error != null, onClick = onConnect)
                        SmallPill("Disconnect", onClick = a.onDisconnect)
                    }
                } else {
                    Text("Connect YouTube Account", color = C.Text, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text("See your liked videos, subscriptions and playlists.", color = C.TextMute, fontSize = 13.sp)
                    account.error?.let { Text(it, color = Color(0xFFF87171), fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp)) }
                    Spacer(Modifier.height(10.dp))
                    SmallPill(if (account.busy) "Connecting…" else "Connect YouTube Account", primary = true, onClick = onConnect)
                }
            }
        }
        item { SectionTitle("On this phone") }
        item { LibraryRow("Liked songs", "${lib.liked.size} songs") { vm.open(Detail.LocalLiked) } }
        item { LibraryRow("My playlists", "${lib.playlists.size} playlists") { vm.open(Detail.Playlists) } }
        item { LibraryRow("Recently played", "${lib.history.size} items") { vm.open(Detail.History) } }
        item { LibraryRow("Downloaded", "Play offline, also with the screen off") { vm.open(Detail.Downloaded) } }
        if (account.connected) {
            item { SectionTitle("YouTube") }
            item { LibraryRow("Liked videos", "From your YouTube account") { vm.open(Detail.YtLiked) } }
            item { LibraryRow("Subscriptions", "Channels you follow") { vm.open(Detail.Subscriptions) } }
            item { LibraryRow("YouTube playlists", "Your playlists on YouTube") { vm.open(Detail.YtPlaylists) } }
        }
    }
}

@Composable
private fun LibraryRow(title: String, sub: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(46.dp).clip(RoundedCornerShape(10.dp)).background(Brush.linearGradient(listOf(C.PurpleDeep, C.Purple))), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Favorite, null, tint = Color.White, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, color = C.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(sub, color = C.TextMute, fontSize = 12.sp)
        }
    }
}

// ---- DETAIL SCREENS ------------------------------------------------------------------------------

@Composable
private fun DetailScreen(d: Detail, ui: MusicUi, lib: MusicLibrary, player: PlayerUi, a: MusicActions, actions: ItemActions) {
    val vm = a.vm
    var confirmDelete by remember { mutableStateOf(false) }
    var rename by remember { mutableStateOf(false) }
    val local = (d as? Detail.Local)?.let { l -> lib.playlists.firstOrNull { it.id == l.playlistId } }
    val title = local?.name ?: d.title
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = C.Text, modifier = Modifier.size(44.dp).pressable { vm.back() }.padding(10.dp))
            Text(title, color = C.Text, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        }
        val items: List<MusicItem> = when (d) {
            Detail.LocalLiked -> lib.liked
            Detail.History -> lib.history
            Detail.Downloaded -> remember(d) { vm.downloadedItems() }
            is Detail.Local -> local?.items ?: emptyList()
            Detail.Playlists -> emptyList()
            else -> ui.detailList.items
        }
        if (d == Detail.Playlists) {
            PlaylistsList(lib, vm)
            return@Column
        }
        // Play / shuffle bar for playable lists.
        val playable = items.filter { it.playable }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 200.dp)) {
            if (playable.isNotEmpty() || local != null) item {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (playable.isNotEmpty()) {
                        SmallPill("Play", primary = true) { vm.play(playable, 0) }
                        SmallPill("Shuffle") { vm.play(playable, 0, shuffle = true) }
                    }
                    if (d == Detail.History && items.isNotEmpty()) SmallPill("Clear") { com.ihe1b.downloader.music.MusicStore.clearHistory() }
                    if (local != null) {
                        SmallPill("Rename") { rename = true }
                        SmallPill("Delete") { confirmDelete = true }
                    }
                }
            }
            itemsIndexed(items, key = { _, it -> it.kind.name + it.id }) { i, item ->
                val extra = buildList {
                    if (d == Detail.History) add("Remove from history" to { com.ihe1b.downloader.music.MusicStore.removeHistory(item.id) })
                    if (local != null) {
                        if (i > 0) add("Move up" to { com.ihe1b.downloader.music.MusicStore.moveInPlaylist(local.id, i, i - 1) })
                        if (i < items.lastIndex) add("Move down" to { com.ihe1b.downloader.music.MusicStore.moveInPlaylist(local.id, i, i + 1) })
                        add("Use as cover" to { com.ihe1b.downloader.music.MusicStore.setCover(local.id, item.id) })
                        add("Remove from playlist" to { com.ihe1b.downloader.music.MusicStore.removeFromPlaylist(local.id, item.id) })
                    }
                }
                ItemRow(item, actions, playing = item.id == player.current?.id, extra = extra, onClick = {
                    if (item.playable) vm.play(items, i) else vm.openItem(item)
                })
            }
            item {
                val empty = when (d) {
                    Detail.LocalLiked -> "No liked songs yet. Tap ⋮ > Like on any song."
                    Detail.History -> "Nothing played yet."
                    Detail.Downloaded -> "No downloads yet."
                    is Detail.Local -> "This playlist is empty. Tap ⋮ > Add to playlist on any song."
                    else -> "Nothing here"
                }
                val isLocal = d is Detail.Local || d == Detail.LocalLiked || d == Detail.History || d == Detail.Downloaded
                if (isLocal) {
                    if (items.isEmpty()) Text(empty, color = C.TextMute, fontSize = 14.sp, modifier = Modifier.padding(20.dp))
                } else {
                    ListFooter(ui.detailList, empty, onRetry = { vm.loadDetail(reset = true) }, onMore = { vm.loadDetail() }, onReconnect = a.onConnect)
                }
            }
        }
    }
    if (confirmDelete && local != null) {
        ConfirmDialog("Delete playlist?", "\"${local.name}\" will be deleted from this phone. The songs stay on YouTube.", "Delete",
            onConfirm = { confirmDelete = false; vm.deletePlaylist(local.id) }, onDismiss = { confirmDelete = false })
    }
    if (rename && local != null) {
        NameDialog("Rename playlist", local.name, onDone = { com.ihe1b.downloader.music.MusicStore.renamePlaylist(local.id, it); rename = false }, onDismiss = { rename = false })
    }
}

@Composable
private fun PlaylistsList(lib: MusicLibrary, vm: com.ihe1b.downloader.music.MusicViewModel) {
    var create by remember { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 200.dp)) {
        item { Row(Modifier.padding(16.dp)) { SmallPill("New playlist", primary = true) { create = true } } }
        items(lib.playlists, key = { it.id }) { p ->
            Row(Modifier.fillMaxWidth().clickable { vm.open(Detail.Local(p.id)) }.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                NetImage(p.cover, Modifier.size(56.dp))
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(p.name, color = C.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text("${p.items.size} songs · on this phone", color = C.TextMute, fontSize = 12.sp)
                }
            }
        }
        if (lib.playlists.isEmpty()) item { Text("No playlists yet.", color = C.TextMute, modifier = Modifier.padding(16.dp)) }
    }
    if (create) NameDialog("New playlist", "", onDone = { vm.createPlaylist(it, null); create = false }, onDismiss = { create = false })
}
