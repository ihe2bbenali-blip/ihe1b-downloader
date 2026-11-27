package com.ihe1b.downloader

import android.Manifest
import android.content.Intent
import android.graphics.Color as AColor
import android.os.Bundle
import android.view.Gravity
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.lifecycleScope
import com.ihe1b.downloader.ui.AppTheme
import com.ihe1b.downloader.ui.QuickPopup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The floating quick-download card. A see-through window at the bottom of the screen: the app the
 * user is in stays visible and usable around it (touches outside the card pass through), and the
 * card closes back to that app. No "draw over other apps" permission is needed.
 *
 * Opened by:
 * - Share → ihe1b Downloader, selecting a link → ihe1b Downloader, or the quick-settings tile.
 * Downloads go to [Engine]'s queue; [DownloadService] keeps them running after the card closes.
 */
class QuickDownloadActivity : ComponentActivity() {
    private var link by mutableStateOf<LinkPreview?>(null)
    private var thumb by mutableStateOf<ImageBitmap?>(null)
    private var checking by mutableStateOf(false)
    private var waitingForClipboard = false
    private var shown = false
    private var pendingMode: Mode? = null

    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        pendingMode?.let { startDownload(it) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AColor.TRANSPARENT),
        )
        // Touches outside our window go to the app underneath.
        window.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL)
        window.setDimAmount(0f)
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)

        val shared = when (intent?.action) {
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            Intent.ACTION_PROCESS_TEXT -> intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
            else -> null
        }
        val fromTile = intent?.getBooleanExtra(EXTRA_FROM_TILE, false) == true

        // Popup switched off in settings: open the full app as before.
        if (shared != null && !QuickPrefs.popupEnabled(this)) {
            openApp(shared)
            return
        }
        when {
            shared != null -> extractUrl(shared)?.let { setLink(it) }
            // The tile reads the clipboard only when copied-link detection is on; otherwise the
            // user taps "Paste link". Reading waits for window focus (Android 10+ rule).
            fromTile && QuickPrefs.clipboardDetect(this) -> { checking = true; waitingForClipboard = true }
        }
        showCard()
    }

    private fun showCard() {
        if (shown) return
        shown = true
        window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT)
        window.setGravity(Gravity.BOTTOM)
        val audioLabel = if (Engine.settings.audioM4a) "M4A" else "MP3"
        setContent {
            AppTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    QuickPopup(
                        link = link,
                        thumb = thumb,
                        audioLabel = audioLabel,
                        checking = checking,
                        onPick = ::onPick,
                        onDismiss = ::finish,
                        onPaste = {
                            val url = ClipboardReader.readLinkNow(this)
                            if (url == null) Toast.makeText(this, "No link copied", Toast.LENGTH_SHORT).show() else setLink(url)
                        },
                        onOpenApp = { openApp(null) },
                    )
                }
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus || !waitingForClipboard) return
        waitingForClipboard = false
        checking = false
        ClipboardReader.readLinkNow(this)?.let { setLink(it) }
    }

    private fun setLink(url: String) {
        link = LinkPreview(url, platformOf(url), null, null)
        // Title + thumbnail from oEmbed (fast, no yt-dlp); the card works without them.
        val o = oEmbedUrl(url) ?: return
        lifecycleScope.launch {
            val parsed = withContext(Dispatchers.IO) { Net.text(o)?.let { parseOEmbed(it) } } ?: return@launch
            if (link?.url != url) return@launch
            link = link?.copy(title = parsed.first, thumbUrl = parsed.second)
            parsed.second?.let { t -> thumb = withContext(Dispatchers.IO) { Net.bitmap(t, 240)?.asImageBitmap() } }
        }
    }

    private fun onPick(mode: Mode) {
        if (NotifPermission.shouldAsk(this)) {
            NotifPermission.markAsked(this)
            pendingMode = mode
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }
        startDownload(mode)
    }

    private fun startDownload(mode: Mode) {
        val p = link ?: run { finish(); return }
        val res = Engine.add(p.toRequest(mode))
        if (res == Engine.AddResult.ADDED || res == Engine.AddResult.RESUMED) DownloadService.start(this)
        Toast.makeText(this, Engine.addMessage(res, mode), Toast.LENGTH_SHORT).show()
        finish()
    }

    private fun openApp(text: String?) {
        val i = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (text != null) i.setAction(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        startActivity(i)
        finish()
    }

    override fun finish() {
        super.finish()
        @Suppress("DEPRECATION") overridePendingTransition(0, if (shown) android.R.anim.fade_out else 0)
    }

    companion object {
        const val EXTRA_FROM_TILE = "from_tile"
    }
}
