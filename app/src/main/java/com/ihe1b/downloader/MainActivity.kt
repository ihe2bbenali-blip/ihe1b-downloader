package com.ihe1b.downloader

import android.Manifest
import android.app.StatusBarManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color as AColor
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ihe1b.downloader.ui.AccountActions
import com.ihe1b.downloader.ui.AccountScreen
import com.ihe1b.downloader.ui.AppTheme
import com.ihe1b.downloader.ui.BottomBar
import com.ihe1b.downloader.ui.C
import com.ihe1b.downloader.ui.DownloadsActions
import com.ihe1b.downloader.ui.DownloadsScreen
import com.ihe1b.downloader.ui.HomeActions
import com.ihe1b.downloader.ui.HomeScreen
import com.ihe1b.downloader.ui.LibraryScreen
import com.ihe1b.downloader.ui.QuickPopup
import com.ihe1b.downloader.ui.Toast

class MainActivity : ComponentActivity() {
    private val vm: DownloadViewModel by viewModels()
    private val music: com.ihe1b.downloader.music.MusicViewModel by viewModels()
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    /** Google's own consent screen for "Connect YouTube" (official authorization flow). */
    private val googleConsent = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        lifecycleScope.launch { report(music.finishConnect(result.data)) }
    }

    /** Android's own account list (no permission needed): pick any Google account, or add one. */
    private val chooseAccount = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val name = result.data?.getStringExtra(android.accounts.AccountManager.KEY_ACCOUNT_NAME)
        if (result.resultCode != RESULT_OK || name == null) return@registerForActivityResult
        val type = result.data?.getStringExtra(android.accounts.AccountManager.KEY_ACCOUNT_TYPE) ?: "com.google"
        connectWith(android.accounts.Account(name, type))
    }

    private fun connectYouTube() {
        val pick = android.accounts.AccountManager.newChooseAccountIntent(
            null, null, arrayOf("com.google"), "Choose the YouTube account for ihe1b", null, null, null,
        )
        runCatching { chooseAccount.launch(pick) }.onFailure { connectWith(null) } // no chooser: let Google pick
    }

    private fun connectWith(account: android.accounts.Account?) {
        lifecycleScope.launch {
            when (val step = music.connect(account)) {
                is com.ihe1b.downloader.music.ConnectStep.ShowGoogleScreen ->
                    googleConsent.launch(androidx.activity.result.IntentSenderRequest.Builder(step.sender).build())
                else -> report(step)
            }
        }
    }

    private fun report(step: com.ihe1b.downloader.music.ConnectStep) = when (step) {
        com.ihe1b.downloader.music.ConnectStep.Done -> { music.toast("YouTube account connected"); music.loadDetail(reset = true) }
        is com.ihe1b.downloader.music.ConnectStep.Failed -> music.toast(step.message)
        else -> Unit
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AColor.TRANSPARENT),
        )
        if (savedInstanceState == null) handleIntent(intent)
        val versionName = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull().orEmpty()

        val home = HomeActions(
            onQuery = vm::setQuery,
            onSearch = vm::search,
            onPaste = ::pasteFromClipboard,
            onTile = { mode -> askNotificationsOnce(); vm.downloadFromTiles(mode) },
            onDownload = { r -> askNotificationsOnce(); vm.download(r) },
            onPause = vm::pause,
            onResume = vm::resume,
            onCancel = vm::cancel,
            onSeeDownloads = { vm.setTab(Tab.DOWNLOADS) },
            onFavorites = { music.open(com.ihe1b.downloader.music.Detail.LocalLiked) },
            onToggleFavorite = vm::toggleFavorite,
            onOpen = ::open,
            onRetry = vm::retry,
            onDismissOutcome = vm::dismissOutcome,
            onDetails = { vm.setTab(Tab.SETTINGS) },
            onPremium = { vm.toast("All features are free") },
            onSettings = { vm.setTab(Tab.SETTINGS) },
            onPlay = { list, i ->
                val items = list.map {
                    com.ihe1b.downloader.music.MusicItem(
                        id = it.id, kind = com.ihe1b.downloader.music.ItemKind.VIDEO,
                        title = it.title, channel = it.channel, duration = it.duration, thumb = it.thumbUrl,
                    )
                }
                askNotificationsOnce()
                music.play(items, i)
            },
        )
        val downloads = DownloadsActions(
            onOpen = ::open,
            onRemoveHistory = vm::removeHistory,
            onPause = vm::pause,
            onResume = vm::resume,
            onCancel = vm::cancel,
            onPauseAll = vm::pauseAll,
            onResumeAll = vm::resumeAll,
        )
        val settings = AccountActions(
            onQuality = vm::setQuality,
            onAudioM4a = vm::setAudioM4a,
            onNightly = vm::setNightly,
            onUpdateEngine = vm::updateEngine,
            onPopup = vm::setPopupEnabled,
            onClipboard = vm::setClipboardDetect,
            onAddTile = ::addQuickTile,
            onCopy = ::copy,
            onClearLogs = vm::clearDiagnostics,
        )

        val musicActions = com.ihe1b.downloader.ui.music.MusicActions(
            vm = music,
            item = com.ihe1b.downloader.ui.music.ItemActions(
                onPlay = { music.play(listOf(it), 0) },
                onOpen = { music.openItem(it) },
                onQueue = { music.addToQueue(it) },
                onLike = { music.toggleLike(it) },
                isLiked = { com.ihe1b.downloader.music.MusicStore.isLiked(it) },
                onAddToPlaylist = {},
                onDownloadAudio = { askNotificationsOnce(); music.download(it, Mode.AUDIO) },
                onDownloadVideo = { askNotificationsOnce(); music.download(it, Mode.VIDEO) },
            ),
            onConnect = ::connectYouTube,
            onDisconnect = { music.disconnect() },
        )

        setContent {
            val s by vm.state.collectAsStateWithLifecycle()
            val mu by music.ui.collectAsStateWithLifecycle()
            val lib by music.library.collectAsStateWithLifecycle()
            val player by music.player.collectAsStateWithLifecycle()
            val account by music.account.collectAsStateWithLifecycle()
            var addFromPlayer by remember { mutableStateOf(false) }
            val busy = s.tasks.any { it.state == TaskState.RUNNING }
            LaunchedEffect(busy) { // keep the screen on while a download runs with the app open
                if (busy) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
            // Search results: fetch the top songs' audio ahead, so a tap plays almost at once.
            LaunchedEffect(s.results) { if (s.results.isNotEmpty()) com.ihe1b.downloader.music.YtCatalog.prefetch(s.results.take(2).map { it.id }) }
            BackHandler(enabled = s.tab != Tab.HOME) { vm.setTab(Tab.HOME) }
            // Inside Music: back closes the player / goes up one screen first (declared later = higher priority).
            BackHandler(enabled = mu.playerOpen || (s.tab == Tab.HOME && mu.stack.isNotEmpty())) { music.back() }

            AppTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Box(Modifier.fillMaxSize().background(C.Bg)) {
                        AnimatedContent(
                            targetState = s.tab,
                            transitionSpec = {
                                val dir = if (targetState.ordinal > initialState.ordinal) 1 else -1
                                (fadeIn(tween(260)) + slideInHorizontally(tween(300)) { it / 10 * dir }) togetherWith fadeOut(tween(140))
                            },
                            label = "tabs",
                        ) { tab ->
                            when (tab) {
                                Tab.HOME -> Box(Modifier.fillMaxSize()) {
                                    val playingUrl = player.current?.takeIf { it.kind == com.ihe1b.downloader.music.ItemKind.VIDEO }?.url
                                    Box(Modifier.statusBarsPadding()) {
                                        HomeScreen(s, home, playingUrl) {
                                            com.ihe1b.downloader.ui.music.MusicHomeSection(mu, lib, player, account, musicActions)
                                        }
                                    }
                                    // Music lists / playlists / library open full screen over Home.
                                    if (mu.stack.isNotEmpty()) com.ihe1b.downloader.ui.music.MusicScreen(mu, lib, player, account, musicActions)
                                }
                                Tab.DOWNLOADS -> DownloadsScreen(s, downloads)
                                Tab.SETTINGS -> AccountScreen(s, versionName, settings)
                            }
                        }
                        Toast(
                            s.message, vm::clearMessage,
                            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 96.dp),
                        )
                        Toast(
                            mu.message, music::clearMessage,
                            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 160.dp),
                        )
                        // Mini player on every tab while something is loaded.
                        if (player.current != null && !mu.playerOpen) {
                            com.ihe1b.downloader.ui.music.MiniPlayer(
                                player, onOpen = { music.openPlayer(true) },
                                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 92.dp),
                            )
                        }
                        BottomBar(s.tab, { t -> if (t == Tab.HOME) music.goHome(); vm.setTab(t) }, Modifier.align(Alignment.BottomCenter))

                        if (mu.playerOpen && player.current != null) {
                            val cur = player.current!!
                            com.ihe1b.downloader.ui.music.PlayerScreen(
                                player,
                                liked = lib.liked.any { it.id == cur.id },
                                onClose = { music.openPlayer(false) },
                                onLike = { music.toggleLike(cur) },
                                onAddToPlaylist = { addFromPlayer = true },
                                onDownload = { m -> askNotificationsOnce(); music.download(cur, m) },
                                audioStatus = downloadStatus(s.tasks, s.history, cur.url, Mode.AUDIO),
                                videoStatus = downloadStatus(s.tasks, s.history, cur.url, Mode.VIDEO),
                            )
                            if (addFromPlayer) com.ihe1b.downloader.ui.music.AddToPlaylistDialog(
                                cur, lib.playlists,
                                onPick = { music.addToPlaylist(it, cur); addFromPlayer = false },
                                onCreate = { music.createPlaylist(it, cur); addFromPlayer = false },
                                onDismiss = { addFromPlayer = false },
                            )
                        }

                        // A copied video link found when the app opened: same floating popup as outside the app.
                        val offer = s.clipOffer
                        if (offer != null) {
                            BackHandler { vm.dismissClipOffer() }
                            key(offer.url) {
                                QuickPopup(
                                    link = offer,
                                    thumb = s.thumbs[offer.thumbUrl],
                                    audioLabel = if (s.settings.audioM4a) "M4A" else "MP3",
                                    onPick = { mode -> askNotificationsOnce(); vm.downloadClipOffer(mode) },
                                    onDismiss = vm::dismissClipOffer,
                                    scrim = true,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * Android lets an app read the clipboard only while it has focus, so this is where a copied
     * link is noticed (opening the app or coming back to it). Each clip is looked at once.
     */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && vm.state.value.clipboardDetect) vm.onClipboardText(ClipboardReader.readNewLink(this))
    }

    /** Android 13+ can add the quick-settings tile with one tap; older versions: manual steps. */
    private fun addQuickTile() {
        if (Build.VERSION.SDK_INT >= 33) {
            val sbm = getSystemService(StatusBarManager::class.java)
            sbm.requestAddTileService(
                ComponentName(this, QuickTileService::class.java),
                getString(R.string.tile_label),
                Icon.createWithResource(this, R.drawable.ic_download),
                mainExecutor,
            ) { result ->
                when (result) {
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> vm.toast("Tile added")
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> vm.toast("Tile already added")
                    else -> Unit
                }
            }
        } else {
            vm.toast("Open Quick Settings, tap Edit, and drag the ihe1b tile up")
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND) vm.onShared(intent.getStringExtra(Intent.EXTRA_TEXT))
        if (intent?.getBooleanExtra(Notifier.EXTRA_OPEN_DOWNLOADS, false) == true) vm.setTab(Tab.DOWNLOADS)
        if (intent?.getBooleanExtra(com.ihe1b.downloader.music.MusicService.EXTRA_OPEN_MUSIC, false) == true) {
            vm.setTab(Tab.HOME); music.openPlayer(true)
        }
    }

    /** Android 13+: ask once so the progress notification can show (downloads work either way). */
    private fun askNotificationsOnce() {
        if (!NotifPermission.shouldAsk(this)) return
        NotifPermission.markAsked(this)
        askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun pasteFromClipboard() {
        val url = ClipboardReader.readLinkNow(this)
        if (url == null) { vm.toast("No link copied"); return }
        vm.dismissClipOffer()
        vm.setTab(Tab.HOME)
        vm.setQuery(url)
        vm.search()
    }

    private fun copy(text: String) {
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("IHE1B log", text))
        ClipboardReader.markSeen(this) // our own copy must not come back as a "copied link" popup
        vm.toast("Copied")
    }

    /** Plays a downloaded file inside ihe1b (works offline); the other downloads follow as the queue. */
    private fun open(item: SavedItem) {
        val all = music.downloadedItems()
        val i = vm.state.value.history.indexOfFirst { it.uri == item.uri }
        if (i < 0 || all.isEmpty()) { vm.toast("Can't open this file. It may have been deleted."); return }
        music.play(all, i)
        music.openPlayer(true)
    }
}
