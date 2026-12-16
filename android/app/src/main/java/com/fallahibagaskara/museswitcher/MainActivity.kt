package com.fallahibagaskara.museswitcher

import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.net.Uri
import android.Manifest
import android.content.pm.PackageManager
import android.database.Cursor
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.widget.Button
import android.text.Editable
import android.text.TextWatcher
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.provider.OpenableColumns
import android.view.inputmethod.EditorInfo as ImeInfo
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Single-activity app: dashboard, account WebViews, account management,
 * cookie tutorial, group chats. Screens are built programmatically (Ui.kt)
 * and swapped into one container; group-chat WebViews live in a layer
 * behind the UI while a round runs, attached at real size so Chromium
 * does not throttle them.
 */
class MainActivity : Activity() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var ui: Ui
    private lateinit var store: AppStore
    private lateinit var webViews: WebViewManager
    private lateinit var engine: GroupEngine

    private lateinit var webLayer: FrameLayout
    private lateinit var uiLayer: FrameLayout

    private sealed class Screen {
        object Dashboard : Screen()
        object AddAccount : Screen()
        object Manage : Screen()
        object Tutorial : Screen()
        object ProxyTutorial : Screen()
        data class Proxy(val id: String) : Screen()
        object Groups : Screen()
        object Teams : Screen()
        object Help : Screen()
        data class Account(val id: String) : Screen()
        data class Thread(val groupId: String) : Screen()
        data class GroupSettings(val groupId: String?) : Screen() // null = new
        data class TeamThread(val groupId: String) : Screen()
        data class TeamSettings(val groupId: String?) : Screen() // null = new
        data class TaskBoard(val groupId: String) : Screen()
    }

    private var screen: Screen = Screen.Dashboard
    private var manageSelected = mutableSetOf<String>()
    // Thread screen pieces kept across streaming updates, so the composer
    // draft and scroll position are never rebuilt under the user.
    private var threadMessages: LinearLayout? = null
    private var threadScroll: ScrollView? = null
    private var threadComposer: EditText? = null
    private var threadChips: LinearLayout? = null
    private var threadActions: LinearLayout? = null
    // Team room pieces kept across streaming updates, same anti-reset
    // rule as the group thread: the composer is never rebuilt.
    private var teamMessages: LinearLayout? = null
    private var teamScroll: ScrollView? = null
    private var teamComposer: EditText? = null
    private var teamActions: LinearLayout? = null
    private var teamReplyBar: LinearLayout? = null
    private var teamPendingBar: LinearLayout? = null
    private var teamMentionBar: LinearLayout? = null
    private var teamPinnedBar: LinearLayout? = null
    private var teamReplyToId: String? = null
    private var teamReplyGroupId: String? = null
    private val teamPendingFiles = mutableListOf<TeamAttachment>()
    private var teamPendingGroupId: String? = null
    private val drafts = mutableMapOf<String, String>()
    private var taskFilter: String = "all"
    private var pendingAvatarProfile: TeamMemberProfile? = null
    private var pendingAvatarGroupId: String? = null
    private var avatarRefresh: (() -> Unit)? = null
    private val chipTargets = mutableSetOf<String>()
    private var chipAuto = false
    private var chipGroupId: String? = null

    private var pendingExport: String? = null
    /** Where the proxy tutorial returns to (proxy form or add-account). */
    private var proxyTutorialReturn: Screen = Screen.Manage
    private var webFileCallback: ValueCallback<Array<Uri>>? = null
    // Login popup overlay (window.open / target=_blank, BUG 2): the layer and
    // the one popup currently shown in it, if any.
    private var popupLayer: FrameLayout? = null
    private var activePopupAccountId: String? = null
    private var activePopupView: WebView? = null
    // Anti-phishing host labels (auth-flow containment keeps unknown IdP
    // hosts in-app, so the current host is always on screen): one in the
    // popup bar, one under the account bar. Host only, never a full URL.
    private var popupHostLabel: TextView? = null
    private var accountHostLabel: TextView? = null
    private var accountHostAccountId: String? = null
    // Update check (UpdateCheck.kt): cached banner state, the
    // DownloadManager completion receiver, and the round-trip to the
    // "install unknown apps" setting. mainReady guards onResume when
    // onCreate stopped at the blocking WebView screen.
    private var mainReady = false
    private var currentVersion: String? = null
    private var updateInfo: UpdateInfo? = null
    private var updateDownloading = false
    // Manual "Check for updates" row: in-flight flag (loading state
    // + anti double-tap), the last result line shown under the
    // button, and the version a manual check resurfaced after it
    // had been dismissed with Later. The override is in-memory
    // only: the dismissal stays in prefs, so the automatic banner
    // keeps hiding that version on later opens, but the banner the
    // user just asked for is not taken away again by the
    // once-a-day check on the next onResume.
    private var updateChecking = false
    private var updateCheckMessage: String? = null
    private var manualUpdateOverride: String? = null
    private var accountSearchQuery: String = ""
    // Window width the dashboard cards were sized for; rotation /
    // split-screen does not recreate the activity (configChanges),
    // so a width change rebuilds the dashboard (see below).
    private var dashboardWidthDp: Int = 0
    private var updateCheckButton: Button? = null
    private var updateCheckStatus: TextView? = null
    private var updateReceiver: BroadcastReceiver? = null
    private var updateReceiverRegistered = false
    // Foreground auto-approve watcher: accounts whose hidden pages are
    // mounted behind the UI right now (max 4, rotating every 60s).
    private var aaWatchedIds: List<String> = emptyList()
    private var aaRotation = 0
    private var aaTickCount = 0
    private var awaitingInstallPermission = false
    private var updateAfterPermission: UpdateInfo? = null
    private var activityResumed = false

    companion object {
        private const val REQ_IMPORT_FILE = 41
        private const val REQ_EXPORT_FILE = 42
        private const val REQ_WEB_FILE = 43
        private const val REQ_TEAM_FILE = 44
        private const val REQ_TEAM_AVATAR = 45
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Lang.init(this)
        ui = Ui(this)
        store = AppStore(this)

        if (!WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            setContentView(blockingScreen())
            return
        }
        // Finish last process's account deletions BEFORE touching any
        // profile: deleteProfile is only clean for untouched profiles.
        val pending = store.pendingProfileDeletions()
        if (pending.isNotEmpty()) {
            val remaining = mutableListOf<String>()
            for (id in pending) {
                try {
                    ProfileStore.getInstance().deleteProfile(id)
                } catch (e: IllegalStateException) {
                    remaining.add(id) // try again next startup
                } catch (e: Exception) { /* gone or unknown: drop it */ }
            }
            store.setPendingProfileDeletions(remaining)
        }

        webViews = WebViewManager(this, store, Scripts(this), scope)
        webViews.quota = QuotaService(store, scope) { refreshSoft() }
        engine = GroupEngine(store, webViews, scope) { refreshSoft() }
        engine.onMountChanged = { syncWebLayer() }
        webViews.protectedIds = {
            val ids = mutableSetOf<String>()
            (screen as? Screen.Account)?.let { ids.add(it.id) }
            // Watched auto-approve accounts stay cached (foreground
            // hidden pages; the background service has its own views).
            ids.addAll(aaWatchedIds)
            store.accounts.forEach { acc ->
                val v = webViews.existing(acc.id)
                if (v != null && engine.mountedWebViews.any { it === v }) ids.add(acc.id)
            }
            ids
        }
        webViews.onRendererGone = { id ->
            if ((screen as? Screen.Account)?.id == id) {
                toast("That account's page was reclaimed by Android. Reopening it…")
                show(Screen.Account(id))
            }
        }
        webViews.fileChooserHandler = { callback, params -> openWebFileChooser(callback, params) }
        webViews.onPopupOpened = { accountId, popup -> showPopup(accountId, popup) }
        webViews.onPopupClosed = { accountId, popup -> hidePopup(accountId, popup) }
        webViews.onHostChanged = { accountId, view, host ->
            if (view === activePopupView) {
                popupHostLabel?.text = host?.let { "Sign in \u00b7 $it" } ?: "Sign in"
            } else if (accountId == accountHostAccountId) {
                val acc = store.account(accountId)
                val route = acc?.proxy?.takeIf { it.isActive }?.let {
                    " \u00b7 proxy ${it.type.label} ${it.host}:${it.port}"
                } ?: " \u00b7 direct"
                accountHostLabel?.text = (host ?: "") + route
            }
        }

        webLayer = FrameLayout(this)
        uiLayer = FrameLayout(this)
        popupLayer = FrameLayout(this).apply { visibility = View.GONE }
        val root = FrameLayout(this)
        root.setBackgroundColor(ui.bg)
        root.addView(webLayer, FrameLayout.LayoutParams(ui.match, ui.match))
        root.addView(uiLayer, FrameLayout.LayoutParams(ui.match, ui.match))
        root.addView(popupLayer, FrameLayout.LayoutParams(ui.match, ui.match))
        setContentView(root)
        // Update banner from the cached check (no network yet), then
        // the once-a-day check itself. A pending update download from
        // a previous process is picked up again here; one for a
        // version that is no longer newer (update already installed)
        // is forgotten instead of offering the old .apk again.
        currentVersion = UpdateCheck.installedVersion(this)
        updateInfo = UpdateCheck.cachedInfo(this)
        val pendingId = UpdateCheck.pendingDownloadId(this)
        if (pendingId != -1L) {
            val pendingVersion = UpdateCheck.pendingDownloadVersion(this)
            if (pendingVersion == null ||
                !UpdateCheck.isNewer(pendingVersion, currentVersion)
            ) {
                UpdateCheck.clearPendingDownload(this)
            } else {
                registerUpdateReceiver()
                val status = downloadStatus(pendingId)
                updateDownloading = status == DownloadManager.STATUS_PENDING ||
                    status == DownloadManager.STATUS_RUNNING ||
                    status == DownloadManager.STATUS_PAUSED
            }
        }
        mainReady = true
        show(Screen.Dashboard)
        maybeCheckForUpdate()
        // Foreground auto-approve watcher tick: keep hidden pages for
        // ON accounts mounted behind the UI (dashboard included, no
        // need to open each chat), scan them natively every 5s, and
        // collect clicks into the audit log.
        scope.launch {
            while (true) {
                delay(5000)
                aaTickCount++
                if (aaTickCount % 12 == 0) aaRotation++ // rotate / 60s
                refreshAutoApproveWatch()
                val onScreenId = (screen as? Screen.Account)?.id
                for (id in webViews.liveIds()) {
                    val acc = store.account(id)
                    if (acc?.autoApprove == true) {
                        webViews.scanAutoApprove(id, hidden = id != onScreenId)
                    }
                    webViews.drainAutoApproveLog(id)
                    if (id == onScreenId) {
                        AutoApproveService.saveLastUrl(
                            this@MainActivity, id, webViews.existing(id)?.url)
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        activityResumed = true
        if (!mainReady) return
        handleUpdateResume()
        // Cheap when not due: UpdateCheck returns without network
        // traffic unless a day has passed since the last attempt.
        maybeCheckForUpdate()
    }

    override fun onPause() {
        activityResumed = false
        super.onPause()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // The manifest keeps the activity across rotation/split-screen
        // (WebViews must not reload), but the dashboard's swipe-card
        // widths are computed from the window width at build time.
        // Rebuild only the dashboard when that width changed, so a
        // landscape-sized card never sits clipped in portrait (or
        // vice versa). Other screens (forms, WebViews) are untouched;
        // the account search query survives in its field.
        if (mainReady && screen == Screen.Dashboard &&
            newConfig.screenWidthDp > 0 &&
            newConfig.screenWidthDp != dashboardWidthDp
        ) {
            show(Screen.Dashboard)
        }
    }

    override fun onDestroy() {
        updateReceiver?.let { receiver ->
            if (updateReceiverRegistered) {
                try { unregisterReceiver(receiver) } catch (e: Exception) { }
            }
        }
        updateReceiver = null
        updateReceiverRegistered = false
        scope.cancel()
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        // A login popup closes first; only then does Back mean "leave the page".
        val popupId = activePopupAccountId
        if (popupId != null) { webViews.closePopup(popupId); return }
        when (val s = screen) {
            Screen.Dashboard -> super.onBackPressed()
            is Screen.Account -> {
                val view = webViews.existing(s.id)
                if (view != null && view.canGoBack()) view.goBack() else show(Screen.Dashboard)
            }
            is Screen.Thread -> show(Screen.Groups)
            Screen.Teams -> show(Screen.Dashboard)
            Screen.Help -> show(Screen.Dashboard)
            is Screen.TeamThread -> show(Screen.Teams)
            is Screen.TaskBoard -> show(Screen.TeamThread(s.groupId))
            is Screen.TeamSettings ->
                if (s.groupId != null) show(Screen.TeamThread(s.groupId))
                else show(Screen.Teams)
            is Screen.GroupSettings ->
                if (s.groupId != null) show(Screen.Thread(s.groupId)) else show(Screen.Groups)
            Screen.Tutorial -> show(Screen.AddAccount)
            is Screen.Proxy -> show(Screen.Manage)
            Screen.ProxyTutorial -> show(proxyTutorialReturn)
            else -> show(Screen.Dashboard)
        }
    }

    // ---- Blocking screen: no multi-profile, no app (never cookie-swap) ----

    private fun blockingScreen(): View {
        val pkg = WebViewCompat.getCurrentWebViewPackage(this)
        val version = pkg?.versionName ?: "unknown"
        val name = pkg?.packageName ?: "unknown"
        return ui.page(
            ui.spacer(48),
            ui.title("WebView update needed"),
            ui.spacer(14),
            ui.label(
                "Muse Switcher keeps every account in its own isolated browser " +
                    "profile, which needs the Multi-Profile API in a current " +
                    "Android System WebView. This device's WebView does not " +
                    "support it, and the app will not fall back to swapping " +
                    "cookies — that is exactly how logins get mixed up."
            ),
            ui.spacer(14),
            ui.cardView(ui.column(
                ui.mutedLabel("Current WebView package"),
                ui.label(name, 15f, ui.text, true),
                ui.spacer(6),
                ui.mutedLabel("Version"),
                ui.label(version, 15f, ui.text, true)
            )),
            ui.spacer(18),
            ui.button("Update Android System WebView", primary = true) {
                try {
                    startActivity(Intent(Intent.ACTION_VIEW,
                        Uri.parse("market://details?id=com.google.android.webview")))
                } catch (e: Exception) {
                    try {
                        startActivity(Intent(Intent.ACTION_VIEW,
                            Uri.parse("https://play.google.com/store/apps/details?id=com.google.android.webview")))
                    } catch (e2: Exception) { toast("No store or browser found on this device.") }
                }
            },
            ui.spacer(12),
            ui.mutedLabel(
                "On some phones WebView comes from Chrome instead — update Chrome " +
                    "if the store says WebView is already current. Emulators need a " +
                    "recent Google APIs / Play system image; old images ship an old " +
                    "WebView. Then reopen Muse Switcher."
            )
        )
    }

    // ---- Screen plumbing ----

    private fun show(sIn: Screen) {
        var s = sIn
        // Android's proxy is process-wide (WebViewManager): opening
        // an account whose route differs while a group round runs
        // would either switch the proxy under the round or load this
        // account through the round's proxy. Refuse honestly instead;
        // same-route accounts open normally.
        if (s is Screen.Account && ::engine.isInitialized && engine.isRunning) {
            val acc = store.account(s.id)
            val applied = webViews.appliedProxyKey()
            if (acc != null && applied != null &&
                webViews.effectiveProxyKey(acc) != applied
            ) {
                alert("Group round running",
                    "A group chat round is running through a different proxy route. " +
                        "Android applies one proxy to the whole app at a time, so this " +
                        "account cannot open until the round finishes (or you cancel it) " +
                        "\u2014 opening it now would send it through the wrong proxy.")
                s = Screen.Dashboard
            }
        }
        screen = s
        threadMessages = null; threadScroll = null; threadComposer = null
        threadChips = null; threadActions = null
        teamMessages = null; teamScroll = null; teamComposer = null
        teamActions = null; teamReplyBar = null; teamPendingBar = null
        teamMentionBar = null; teamPinnedBar = null
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        uiLayer.removeAllViews()
        val view = when (s) {
            Screen.Dashboard -> dashboardScreen()
            Screen.AddAccount -> addAccountScreen()
            Screen.Manage -> manageScreen()
            Screen.Tutorial -> tutorialScreen()
            Screen.ProxyTutorial -> proxyTutorialScreen()
            is Screen.Proxy -> proxyScreen(s.id)
            Screen.Groups -> groupsScreen()
            Screen.Teams -> teamsScreen()
            Screen.Help -> helpScreen()
            is Screen.TeamThread -> teamThreadScreen(s.groupId)
            is Screen.TeamSettings -> teamSettingsScreen(s.groupId)
            is Screen.TaskBoard -> taskBoardScreen(s.groupId)
            is Screen.Account -> accountScreen(s.id)
            is Screen.Thread -> threadScreen(s.groupId)
            is Screen.GroupSettings -> groupSettingsScreen(s.groupId)
        }
        uiLayer.addView(view, FrameLayout.LayoutParams(ui.match, ui.match))
        refreshAutoApproveWatch()
        syncWebLayer()
    }

    /**
     * Foreground watcher: mount hidden pages (behind the UI, in
     * webLayer) for auto-approve accounts so approvals are clicked
     * from the dashboard / another account, without opening each
     * chat. Max 4 at a time; when more are ON the batch rotates
     * every 60 seconds (aaRotation, advanced by the tick loop).
     *
     * Android's proxy is process-wide, so only accounts sharing one
     * route can be watched together: with an account on screen that
     * is its route (other-route accounts are paused, never fetched
     * through the wrong proxy); on the dashboard the batch is one
     * route group at a time and the proxy is applied (awaited)
     * before any page in the batch loads. Existing pages are never
     * navigated or reloaded here; a never-opened account loads
     * muse.ai root, whose global Approvals panel the hidden watcher
     * opens itself. Group rounds own the route while they run, so
     * the watcher does not create pages or switch proxy then.
     */
    private fun refreshAutoApproveWatch() {
        if (!::webViews.isInitialized || !::engine.isInitialized) return
        val aa = store.accounts.filter { it.autoApprove }
        if (aa.isEmpty()) {
            if (aaWatchedIds.isNotEmpty()) { aaWatchedIds = emptyList(); syncWebLayer() }
            return
        }
        if (engine.isRunning) return
        val onScreenId = (screen as? Screen.Account)?.id
        val onScreen = onScreenId?.let { store.account(it) }
        val batch: List<MuseAccount> = if (onScreen != null) {
            val key = webViews.effectiveProxyKey(onScreen)
            aa.filter { webViews.effectiveProxyKey(it) == key }.take(4)
        } else {
            // Route groups in account order, chunked to 4; rotate.
            val groups = aa.groupBy { webViews.effectiveProxyKey(it) }
                .values.flatMap { it.chunked(4) }
            groups[aaRotation % groups.size]
        }
        val batchIds = batch.map { it.id }
        // Pause ON accounts outside the batch (wrong route / rotated
        // out) so their pages cannot fetch through another route;
        // resume the batch. The on-screen page is never paused.
        for (acc in aa) {
            val v = webViews.existing(acc.id) ?: continue
            if (acc.id == onScreenId) continue
            try {
                if (acc.id in batchIds) v.onResume() else v.onPause()
            } catch (e: Exception) { }
        }
        if (batchIds == aaWatchedIds &&
            batch.all { webViews.existing(it.id) != null }) {
            syncWebLayer()
            return
        }
        aaWatchedIds = batchIds
        if (onScreen != null) {
            // Route already applied for the on-screen account; batch
            // shares it, so creating pages cannot leak routes.
            batch.forEach { webViews.webView(it) }
            syncWebLayer()
        } else {
            val first = batch.firstOrNull() ?: return
            scope.launch {
                if (webViews.prepareProxyFor(first)) {
                    // Still the wanted batch and still no account open?
                    if (aaWatchedIds == batchIds && screen !is Screen.Account) {
                        batch.forEach { webViews.webView(it) }
                        syncWebLayer()
                    }
                }
            }
        }
    }

    /** Streaming/quota updates: patch the thread in place, redraw simple screens. */
    private fun refreshSoft() {
        when (val s = screen) {
            is Screen.Thread -> updateThread(s.groupId)
            is Screen.TeamThread -> updateTeamThread(s.groupId)
            is Screen.TaskBoard ->
                if (engine.isRunning && engine.runningGroupId == s.groupId) {
                    show(Screen.TaskBoard(s.groupId))
                }
            Screen.Dashboard -> if (!engine.isRunning) show(Screen.Dashboard)
            else -> { }
        }
        if (engine.isRunning) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun syncWebLayer() {
        // Group waves and hidden auto-approve watcher pages stay
        // attached behind the UI; the account on screen owns its
        // WebView in the UI layer instead.
        val onScreen = (screen as? Screen.Account)?.let { webViews.existing(it.id) }
        val watched = aaWatchedIds.mapNotNull { webViews.existing(it) }
        val wanted = (engine.mountedWebViews + watched)
            .distinct().filter { it !== onScreen }
        val current = (0 until webLayer.childCount).map { webLayer.getChildAt(it) }
        for (child in current) if (wanted.none { it === child }) webLayer.removeView(child)
        for (view in wanted) {
            if (view.parent !== webLayer) {
                (view.parent as? ViewGroup)?.removeView(view)
                webLayer.addView(view, FrameLayout.LayoutParams(ui.match, ui.match))
            }
            view.visibility = View.VISIBLE
        }
    }

    // ---- Login popup (window.open / target=_blank), same-profile ----

    private fun showPopup(accountId: String, popup: WebView) {
        val layer = popupLayer ?: return
        // One popup visible at a time; a replaced popup is destroyed by the
        // manager, which calls hidePopup first, so detach anything stale.
        layer.removeAllViews()
        activePopupAccountId = accountId
        activePopupView = popup
        (popup.parent as? ViewGroup)?.removeView(popup)

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(ui.card)
            setPadding(ui.dp(10), ui.dp(8), ui.dp(10), ui.dp(8))
        }
        val hostLabel = ui.label("Sign in", 16f, ui.text, true)
        popupHostLabel = hostLabel
        bar.addView(hostLabel, ui.lp(0, weight = 1f))
        bar.addView(ui.button(L("Close", "Tutup", "关闭")) { webViews.closePopup(accountId) }, ui.lp(ui.wrap))

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(ui.bg)
        }
        col.addView(bar, LinearLayout.LayoutParams(ui.match, ui.wrap))
        col.addView(popup, LinearLayout.LayoutParams(ui.match, 0, 1f))
        layer.addView(col, FrameLayout.LayoutParams(ui.match, ui.match))
        layer.visibility = View.VISIBLE
    }

    private fun hidePopup(accountId: String, popup: WebView) {
        if (activePopupView !== popup) return
        activePopupAccountId = null
        activePopupView = null
        popupHostLabel = null
        popupLayer?.removeAllViews()
        popupLayer?.visibility = View.GONE
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    private fun alert(title: String, message: String) {
        AlertDialog.Builder(this).setTitle(title).setMessage(message)
            .setPositiveButton("OK", null).show()
    }

    private fun confirm(title: String, message: String, action: String, onYes: () -> Unit) {
        AlertDialog.Builder(this).setTitle(title).setMessage(message)
            .setNegativeButton(L("Cancel", "Batal", "取消"), null)
            .setPositiveButton(action) { _, _ -> onYes() }
            .show()
    }

    private fun header(title: String, back: (() -> Unit)? = null): View {
        val row = ui.row()
        if (back != null) {
            row.addView(ui.button(L("‹ Back", "‹ Kembali", "‹ 返回")) { back() }, ui.lp(ui.wrap, end = 10))
        }
        row.addView(ui.title(title, 21f), ui.lp(0, weight = 1f))
        return row
    }

    // ---- Dashboard ----

    private fun quotaRows(acc: MuseAccount): View {
        val snap = store.quota[acc.id]
        val col = ui.column()
        if (snap == null) {
            // iOS quotaSection, unchecked: tinted box, "Open to check quota · last opened …".
            val box = ui.row()
            box.background = ui.rounded(ui.line, 12)
            box.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10))
            box.addView(ui.mutedLabel("◉", 15f))
            val text = if (webViews.quota.isRefreshing(acc.id)) "Checking quota…"
            else "Open to check quota" + (acc.lastOpenedAt?.let { " · last opened " + ui.relativeTime(it) } ?: "")
            box.addView(ui.mutedLabel(text, 15f), ui.lp(0, weight = 1f, start = 8))
            col.addView(box)
            return col
        }
        // One QuotaMeter per row, like iOS Theme.QuotaMeter: label + "% left"
        // on top, the bar under it, then value + subtext as a caption.
        fun addRow(label: String?, value: String?, sub: String?, remaining: Int?) {
            if (label == null && value == null) return
            val r = ui.row()
            r.addView(ui.label(label ?: "Quota", 15f, ui.text, true), ui.lp(0, weight = 1f))
            if (remaining != null) {
                r.addView(ui.label("$remaining% left", 15f, ui.quotaColor(remaining), true))
            } else if (!value.isNullOrEmpty()) {
                r.addView(ui.label(value, 15f, ui.text, true))
            }
            col.addView(r)
            if (remaining != null) {
                col.addView(ui.spacer(6)); col.addView(ui.quotaBar(remaining))
            }
            val detail = listOfNotNull(
                if (remaining != null) value?.takeIf { it.isNotBlank() } else null,
                sub?.takeIf { it.isNotBlank() }
            ).joinToString(" · ")
            if (detail.isNotEmpty()) {
                col.addView(ui.spacer(6)); col.addView(ui.mutedLabel(detail, 12f))
            }
            col.addView(ui.spacer(12))
        }
        addRow(snap.planLabel, snap.planValue, snap.planSubtext, snap.planRemainingPercent)
        addRow(snap.extraLabel, snap.extraValue, snap.extraSubtext, snap.extraRemainingPercent)
        col.addView(ui.mutedLabel(
            "◷ " + (if (webViews.quota.isRefreshing(acc.id)) "Refreshing… · " else "") +
                "Checked " + ui.relativeTime(snap.checkedAt), 12f
        ))
        return col
    }

    private fun dashboardScreen(): View {
        val col = ui.column()
        // iOS navigation title + "+" toolbar button.
        val titleRow = ui.row()
        titleRow.addView(ui.title("Muse Switcher", 27f), ui.lp(0, weight = 1f))
        titleRow.addView(ui.button("+", primary = true) { show(Screen.AddAccount) }, ui.lp(ui.wrap))
        col.addView(titleRow)
        col.addView(ui.spacer(16))

        // Update banner: only when a strictly newer release is known
        // and that version was not dismissed with Later. With 1.7.6
        // installed and v1.7.5 the latest release, updateInfo is null
        // and nothing is drawn here.
        updateInfo?.let { info ->
            col.addView(updateBanner(info))
            col.addView(ui.spacer(16))
        }

        // Fixed dashboard order: summary, Check for updates, Group
        // Chats, search, swipeable account cards, Backup, then
        // Auto-approve. Feature sections are static full-width cards;
        // only account cards swipe sideways. Their inners are created
        // here and populated below, then attached in display order.
        // Account cards are narrower than the window (page padding
        // 18dp a side), so one shows in full and the next peeks in.
        val configWidthDp = resources.configuration.screenWidthDp
        dashboardWidthDp = configWidthDp
        val screenDp = if (configWidthDp > 0) configWidthDp.toFloat()
        else resources.displayMetrics.widthPixels /
            resources.displayMetrics.density
        val carouselCardWidth = ui.dp(
            minOf(340f, (screenDp - 72f).coerceAtLeast(220f)).toInt())
        val autoApproveInner = ui.column()
        val groupChatsInner = ui.column()
        val backupInner = ui.column()

        // ---- Group Chats card (iOS DashboardView.groupChatsCard) ----
        // Static full-width card under Check for updates.
        groupChatsInner.addView(ui.label(L("Group Chats", "Chat grup", "群聊"), 17f, ui.text, true))
        groupChatsInner.addView(ui.spacer(12))
        val gcRow = ui.row()
        gcRow.addView(ui.gradientTile("👥", 52, 22f))
        gcRow.addView(
            ui.mutedLabel(L("Your groups, with @mentions, roles, review and A2A relay.", "Grup kamu, dengan @mention, peran, review, dan A2A relay.", "你的群组，支持 @提及、角色、评审和 A2A 接力。"), 15f),
            ui.lp(0, weight = 1f, start = 14))
        gcRow.addView(ui.label("›", 22f, ui.muted))
        groupChatsInner.addView(gcRow)

        if (store.accounts.isEmpty()) {
            // iOS emptyState.
            val empty = ui.column()
            empty.gravity = Gravity.CENTER_HORIZONTAL
            empty.addView(ui.gradientTile("👥", 84, 34f, 42))
            empty.addView(ui.spacer(16))
            empty.addView(ui.label(L("No accounts yet", "Belum ada akun", "还没有账号"), 20f, ui.text, true))
            empty.addView(ui.spacer(6))
            val desc = ui.mutedLabel(
                "Add your first Muse account and switch between accounts without logging in again. " +
                    "Each one keeps its own isolated session, with the real desktop muse.ai.", 15f)
            desc.gravity = Gravity.CENTER
            empty.addView(desc)
            empty.addView(ui.spacer(16))
            empty.addView(ui.button(L("+ Add account", "+ Tambah akun", "+ 添加账号"), primary = true) { show(Screen.AddAccount) }, ui.lp(ui.match))
            empty.addView(ui.spacer(8))
            empty.addView(ui.textButton(L("Import a backup instead", "Impor cadangan saja", "改为导入备份")) { pickImportFile() })
            col.addView(ui.cardView(empty))
            col.addView(ui.spacer(24))
        } else {
            // ---- Summary card (iOS DashboardView.summaryCard) ----
            val n = store.accounts.size
            val heroInner = ui.column()
            val headRow = ui.row()
            val headCol = ui.column()
            headCol.addView(ui.whiteLabel(if (n == 1) "1 account" else "$n accounts", 20f, bold = true))
            headCol.addView(ui.spacer(2))
            val loggedIn = store.accounts.count { it.cookies.isNotEmpty() }
            val checked = store.accounts.count { store.quota[it.id] != null }
            headCol.addView(ui.whiteLabel("$loggedIn logged in · $checked quota checked", 15f, alpha = 217))
            headRow.addView(headCol, ui.lp(0, weight = 1f))
            if (webViews.liveIds().isNotEmpty()) {
                val refreshing = store.accounts.any { webViews.quota.isRefreshing(it.id) }
                val pill = ui.ghostPillButton(if (refreshing) "↻ Refreshing…" else "↻ Quota") { refreshLiveQuota() }
                if (refreshing) { pill.isEnabled = false; pill.alpha = 0.6f }
                headRow.addView(pill)
            }
            heroInner.addView(headRow)
            heroInner.addView(ui.spacer(14))
            heroInner.addView(ui.dividerWhite())
            heroInner.addView(ui.spacer(14))
            val best = store.accounts.mapNotNull { acc ->
                store.quota[acc.id]?.planRemainingPercent?.let { acc to it }
            }.maxByOrNull { it.second }
            if (best != null) {
                val r = ui.row()
                r.addView(ui.ghostCircle("⚡", 36, 16f))
                val bestCol = ui.column()
                bestCol.addView(ui.whiteLabel(L("Most quota left", "Kuota tersisa terbanyak", "剩余额度最多"), 12f, alpha = 217, bold = true))
                bestCol.addView(ui.spacer(1))
                bestCol.addView(ui.whiteLabel("${best.first.name} — ${best.second}% left", 17f, bold = true))
                r.addView(bestCol, ui.lp(0, weight = 1f, start = 12))
                r.addView(ui.whitePillButton(L("Open", "Buka", "打开")) { show(Screen.Account(best.first.id)) })
                heroInner.addView(r)
            } else {
                val r = ui.row()
                r.addView(ui.whiteLabel("◉", 15f, alpha = 230))
                r.addView(ui.whiteLabel(
                    "Open an account and its quota will show up here.", 15f, alpha = 230),
                    ui.lp(0, weight = 1f, start = 8))
                heroInner.addView(r)
            }
            col.addView(ui.heroCard(heroInner))
            col.addView(ui.spacer(24))
        }

        // Check for updates: static full-width row (the update banner
        // itself stays at the top when shown).
        addUpdatesSection(col)
        col.addView(ui.spacer(24))

        // Team chat: static full-width card above Group Chats.
        val teamInner = ui.column()
        teamInner.addView(ui.label(
            L("Team chat", "Chat tim", "团队聊天"), 17f, ui.text, true))
        teamInner.addView(ui.spacer(12))
        val teamRow = ui.row()
        teamRow.addView(ui.gradientTile("👥", 52, 22f))
        val teamCount = store.groups.count { it.isTeam }
        val openTasks = store.groups.filter { it.isTeam }
            .sumOf { g -> g.tasks.count { it.status != "done" && it.status != "cancelled" } }
        teamRow.addView(
            ui.mutedLabel(
                if (teamCount == 0) L(
                    "One room, an orchestrator, and a task board for your agents.",
                    "Satu ruang, satu orkestrator, dan papan tugas buat agent kamu.",
                    "一个房间、一位协调者和一块任务板，管理你的 Agent。")
                else L(
                    "$teamCount team(s) · $openTasks open task(s)",
                    "$teamCount tim · $openTasks tugas terbuka",
                    "$teamCount 个团队 · $openTasks 个未完成任务"),
                15f),
            ui.lp(0, weight = 1f, start = 14))
        teamRow.addView(ui.label("›", 22f, ui.muted))
        teamInner.addView(teamRow)
        col.addView(ui.cardView(teamInner) { show(Screen.Teams) })
        col.addView(ui.spacer(24))

        // Group Chats: static full-width card.
        col.addView(ui.cardView(groupChatsInner) { show(Screen.Groups) })
        col.addView(ui.spacer(24))

        if (store.accounts.isNotEmpty()) {
            val n = store.accounts.size
            // ---- Accounts header (iOS DashboardView.accountsSection) ----
            val accHead = ui.row()
            accHead.addView(ui.label(L("Accounts", "Akun", "账号"), 17f, ui.text, true))
            val accountsCountPill = ui.countPill("$n")
            accHead.addView(accountsCountPill, ui.lp(ui.wrap, start = 8))
            // Height must be an explicit 0, never WRAP_CONTENT: spacer() is a
            // plain View, and a plain View measured AT_MOST takes the whole
            // spec size (View.getDefaultSize), so lp(0, weight = 1f) — whose
            // height defaults to WRAP_CONTENT — inflated this row to all the
            // height left in the viewport whenever the dashboard content was
            // shorter than the screen (fillViewport remeasure), pushing the
            // account cards below the fold with no scroll range. With two
            // accounts the content exceeded the viewport, no remeasure
            // happened, and the cards appeared — the reported bug.
            accHead.addView(ui.spacer(0), ui.lp(0, 0, weight = 1f))
            accHead.addView(ui.textButton(L("Manage", "Kelola", "管理")) { manageSelected.clear(); show(Screen.Manage) })
            col.addView(accHead)
            col.addView(ui.spacer(12))

            // Account cards swipe sideways: one card in full, the
            // next peeking in. Search (above
            // the row) filters them by name or email, case-insensitive,
            // in place — visibility toggles only, no dashboard rebuild,
            // so focus and keyboard stay put. Display only: account
            // data and order are untouched, Manage/reorder unchanged.
            val accountsRow = ui.row()
            accountsRow.gravity = Gravity.TOP
            accountsRow.clipChildren = false
            val accountsCarousel = HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                clipToPadding = false
                clipChildren = false
                setPadding(0, ui.dp(4), 0, ui.dp(4))
                addView(accountsRow)
            }
            val accountCardViews = mutableListOf<Pair<View, String>>()
            val noSearchResults = ui.mutedLabel("", 14f)
            noSearchResults.visibility = View.GONE
            val noSearchSpacer = ui.spacer(12)
            noSearchSpacer.visibility = View.GONE
            fun applyAccountSearch() {
                val query = accountSearchQuery.trim().lowercase()
                var shown = 0
                for ((card, haystack) in accountCardViews) {
                    val match = query.isEmpty() || haystack.contains(query)
                    card.visibility = if (match) View.VISIBLE else View.GONE
                    if (match) shown++
                }
                accountsCountPill.text =
                    if (shown == n) "$n" else "$shown of $n"
                if (shown == 0 && query.isNotEmpty()) {
                    noSearchResults.text =
                        "No accounts match \"${accountSearchQuery.trim()}\". " +
                            "Try a different name or email, or clear the search " +
                            "to see all $n accounts."
                    noSearchResults.visibility = View.VISIBLE
                    noSearchSpacer.visibility = View.VISIBLE
                } else {
                    noSearchResults.visibility = View.GONE
                    noSearchSpacer.visibility = View.GONE
                }
                // Back to the first match: a filtered row must never
                // sit scrolled past its end showing blank space.
                accountsCarousel.post { accountsCarousel.scrollTo(0, 0) }
            }
            val searchRow = ui.row()
            val searchInput = ui.input(L("Search accounts by name or email", "Cari akun berdasarkan nama atau email", "按名称或邮箱搜索账号"), accountSearchQuery)
            searchInput.imeOptions = EditorInfo.IME_ACTION_SEARCH
            searchInput.setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                    val imm = getSystemService(Context.INPUT_METHOD_SERVICE)
                        as InputMethodManager
                    imm.hideSoftInputFromWindow(searchInput.windowToken, 0)
                    searchInput.clearFocus()
                    true
                } else false
            }
            searchInput.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    accountSearchQuery = s?.toString() ?: ""
                    applyAccountSearch()
                }
            })
            searchRow.addView(searchInput, ui.lp(0, weight = 1f))
            searchRow.addView(ui.button("✕") {
                searchInput.setText("")
            }, ui.lp(ui.wrap, start = 8))
            col.addView(searchRow)
            col.addView(ui.spacer(12))
            col.addView(noSearchResults)
            col.addView(noSearchSpacer)
            col.addView(accountsCarousel)

            for (acc in store.accounts) {
                val inner = ui.column()
                val r = ui.row()
                r.addView(ui.avatar(acc.name, acc.colorHex, 52))
                val names = ui.column()
                names.addView(ui.label(acc.name, 17f, ui.text, true))
                names.addView(ui.mutedLabel(
                    acc.email ?: if (acc.cookies.isNotEmpty()) L("Logged in", "Sudah masuk", "已登录") else L("Not logged in", "Belum masuk", "未登录"), 15f))
                acc.proxy?.let { proxy ->
                    names.addView(ui.spacer(4))
                    names.addView(ui.badge(proxy.badgeText, proxy.enabled),
                        ui.lp(ui.wrap))
                }
                r.addView(names, ui.lp(0, weight = 1f, start = 12))
                if (webViews.quota.isRefreshing(acc.id)) {
                    r.addView(ui.mutedLabel("…", 17f))
                } else {
                    r.addView(ui.label("›", 22f, ui.muted))
                }
                inner.addView(r)
                if (acc.autoApprove) {
                    inner.addView(ui.spacer(8))
                    inner.addView(ui.label(
                        "🛡 Auto-approve ${acc.autoApproveModeLabel} — tool Allow buttons are clicked automatically",
                        13f, ui.warn, true))
                }
                inner.addView(ui.spacer(14))
                inner.addView(quotaRows(acc))
                val accountCard = ui.cardView(inner) { show(Screen.Account(acc.id)) }
                accountCard.layoutParams = LinearLayout.LayoutParams(
                    carouselCardWidth, ViewGroup.LayoutParams.MATCH_PARENT
                ).apply { marginEnd = ui.dp(12) }
                accountCard.contentDescription = acc.name
                // Long-press opens the same Manage screen as the
                // Manage button (rename / reorder / proxy / delete);
                // a plain tap still opens the account.
                accountCard.setOnLongClickListener {
                    manageSelected.clear(); show(Screen.Manage); true
                }
                accountsRow.addView(accountCard)
                accountCardViews.add(Pair(
                    accountCard,
                    (acc.name + " " + (acc.email ?: "")).lowercase()))
            }
            applyAccountSearch()
        }

        // ---- Auto-approve audit (populated here, attached last) ----
        val aaInner = autoApproveInner
        aaInner.addView(ui.label(L("Auto-approve", "Auto-approve", "自动批准"), 17f, ui.text, true))
        aaInner.addView(ui.spacer(12))
        aaInner.addView(ui.mutedLabel(
            "Off by default, per account (Manage accounts): Filtered clicks one-time “Allow” " +
                "buttons but keeps payment, sending email/messages to people, delete-purpose, " +
                "password/security and “Always allow” cards manual — publish/post/upload/schedule " +
                "content is allowed. Full clicks every standard one-time “Allow”/“Approve” card " +
                "whatever the task, payment/delete/password included; only “Always allow” is never " +
                "clicked. While the app is in front, up to 4 auto-approve accounts are watched in " +
                "hidden pages (rotating every 60 seconds when more are on), so you do not need to " +
                "open each chat. The setting is local to this phone and is not included in cookie backups.", 13f))
        aaInner.addView(ui.spacer(10))
        val bgOn = AutoApproveService.isEnabled(this)
        val aaAccounts = store.accounts.filter { it.autoApprove }
        aaInner.addView(ui.label(
            if (bgOn) "🌙 Background mode ON — approvals keep working with the app closed"
            else "🌙 Background mode OFF", 14f, if (bgOn) ui.warn else ui.text, true))
        aaInner.addView(ui.spacer(4))
        aaInner.addView(ui.mutedLabel(
            "Keeps the pages of auto-approve accounts alive in a foreground service " +
                "(persistent notification, Stop button included), so approvals are clicked " +
                "while you are away — even after closing the app from recents. It loads the " +
                "muse.ai home page and opens the Approvals panel itself. Accounts with an active " +
                "proxy are skipped in background mode (Android proxy is app-wide; their " +
                "page is never fetched direct). Max ${AutoApproveService.MAX_ACCOUNTS} accounts. " +
                "Uses some battery while on.", 13f))
        aaInner.addView(ui.spacer(8))
        aaInner.addView(ui.button(
            if (bgOn) "Turn off background mode" else "Turn on background mode"
        ) { toggleBackgroundAutoApprove() }, ui.lp(ui.match))
        if (aaAccounts.isEmpty()) {
            aaInner.addView(ui.spacer(6))
            aaInner.addView(ui.mutedLabel(
                "No account has auto-approve on yet — turn it on per account in Manage first.", 13f))
        }
        if (store.autoApproveLog.isEmpty()) {
            aaInner.addView(ui.spacer(8))
            aaInner.addView(ui.mutedLabel("No auto-approvals logged yet.", 13f))
        } else {
            val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
            for (entry in store.autoApproveLog.takeLast(10).reversed()) {
                aaInner.addView(ui.spacer(8))
                aaInner.addView(ui.label(
                    "🛡 ${entry.accountName} · “${entry.label}” · ${fmt.format(Date(entry.at))}",
                    13f, ui.text))
            }
        }

        // ---- Backup (iOS DashboardView.backupSection; Android's dialog covers export + import) ----
        // Static full-width card above Auto-approve.
        val bkInner = backupInner
        bkInner.addView(ui.label(L("Backup", "Cadangan", "备份"), 17f, ui.text, true))
        bkInner.addView(ui.spacer(12))
        val bkRow = ui.row()
        bkRow.addView(ui.colorTile("⇪", "#007AFF", 36, 18f, 9))
        val bkCol = ui.column()
        bkCol.addView(ui.label(L("Export / Import backup", "Ekspor / Impor cadangan", "导出 / 导入备份"), 15f, ui.text, true))
        bkCol.addView(ui.mutedLabel(L("Plain cookies backup (JSON)", "Cadangan cookie polos (JSON)", "明文 Cookie 备份（JSON）"), 12f))
        bkRow.addView(bkCol, ui.lp(0, weight = 1f, start = 12))
        bkRow.addView(ui.label("›", 22f, ui.muted))
        bkInner.addView(bkRow)
        bkInner.addView(ui.spacer(8))
        bkInner.addView(ui.mutedLabel(
            "The backup file is unprotected — treat it like a password. It uses the same format as the Mac app, " +
                "so you can move accounts between devices. Proxy settings and passwords are not included.", 12f))

        // Backup, then Auto-approve last: both static full-width.
        // (With no accounts, Group Chats already added the 24dp gap.)
        if (store.accounts.isNotEmpty()) col.addView(ui.spacer(24))
        col.addView(ui.cardView(backupInner) { backupMenu() })
        col.addView(ui.spacer(24))
        col.addView(ui.cardView(autoApproveInner))

        col.addView(ui.spacer(24))
        val langInner = ui.column()
        langInner.addView(ui.label(
            L("Language", "Bahasa", "语言"), 17f, ui.text, true))
        langInner.addView(ui.spacer(6))
        langInner.addView(ui.mutedLabel(L(
            "Follows the system by default. English, Bahasa Indonesia, and Simplified Chinese switch immediately.",
            "Ikuti sistem secara bawaan. English, Bahasa Indonesia, dan 简体中文 berganti langsung.",
            "默认跟随系统。English、Bahasa Indonesia 和简体中文立即切换。"), 13f))
        langInner.addView(ui.spacer(10))
        val langRow = ui.row()
        val langOptions = listOf(
            "auto" to L("Auto (System)", "Ikuti sistem", "跟随系统"),
            Lang.EN to "English",
            Lang.ID to "Bahasa Indonesia",
            Lang.ZH to "简体中文"
        )
        for ((value, label) in langOptions) {
            langRow.addView(ui.chip(label, Lang.pref(this) == value) {
                Lang.set(this, value)
                show(Screen.Dashboard)
            }, ui.lp(ui.wrap, end = 6))
        }
        langInner.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(langRow)
        })
        langInner.addView(ui.spacer(12))
        langInner.addView(ui.button(
            L("Help", "Bantuan", "帮助"), primary = true) {
            show(Screen.Help)
        }, ui.lp(ui.match))
        col.addView(ui.cardView(langInner))

        col.addView(ui.spacer(12))
        col.addView(ui.mutedLabel(
            "Muse Switcher ${currentVersion ?: ""} · Android", 11f))
        val page = ui.column(col)
        page.setPadding(ui.dp(18), ui.dp(18), ui.dp(18), ui.dp(32))
        return ui.scroll(page)
    }

    // ---- Update check banner, download, install (UpdateCheck.kt) ----

    private fun updateBanner(info: UpdateInfo): View {
        val inner = ui.column()
        inner.addView(ui.label("Update v${info.version} available", 17f, ui.text, true))
        inner.addView(ui.spacer(4))
        inner.addView(ui.mutedLabel(
            "You have v${currentVersion ?: "?"}." +
                if (info.apkUrl != null) {
                    " Tap Update to download the Android .apk from GitHub Releases " +
                        "and install it over this copy \u2014 your accounts stay on this phone."
                } else {
                    " No .apk was found in that release, so Update opens the release page instead."
                }, 13f))
        inner.addView(ui.spacer(10))
        val row = ui.row()
        val updateButton = ui.button(
            if (updateDownloading) "Downloading\u2026" else "Update",
            primary = true
        ) { startUpdate(info) }
        if (updateDownloading) {
            updateButton.isEnabled = false
            updateButton.alpha = 0.6f
        }
        row.addView(updateButton, ui.lp(0, weight = 1f, end = 8))
        row.addView(ui.button("Later") { dismissUpdate(info) }, ui.lp(0, weight = 1f))
        inner.addView(row)
        return ui.cardView(inner)
    }

    /** Once-a-day check; redraws the dashboard only if the banner changed. */
    private fun maybeCheckForUpdate() {
        scope.launch {
            val before = updateInfo
            UpdateCheck.checkIfDue(this@MainActivity)
            val after = UpdateCheck.cachedInfo(this@MainActivity)
            // cachedInfo hides a dismissed version; a banner the
            // user resurfaced with a manual check stays until they
            // dismiss it again or a different version takes over.
            val override = manualUpdateOverride
            if (after == null && override != null &&
                before?.version == override &&
                UpdateCheck.isNewer(override, currentVersion)
            ) {
                return@launch
            }
            if (after?.version != override) manualUpdateOverride = null
            updateInfo = after
            if (after != before && screen == Screen.Dashboard) show(Screen.Dashboard)
        }
    }

    /**
     * "Updates" heading + manual-check card as its own full-width
     * row on the dashboard. Deliberately outside the swipeable
     * cards row: this one never moves sideways.
     */
    private fun addUpdatesSection(col: LinearLayout) {
        col.addView(ui.label(L("Updates", "Pembaruan", "更新"), 17f, ui.text, true))
        col.addView(ui.spacer(8))
        col.addView(updateCheckCard())
    }

    /**
     * Dashboard "Check for updates" card: installed version, the
     * button, and the last manual result. The button/status views
     * are kept in fields so a check can update them in place —
     * rebuilding the whole dashboard would reset the scroll
     * position and take this row (and its result) off screen.
     */
    private fun updateCheckCard(): View {
        // Compact single row: tile, title + installed version, and
        // the check button beside them (full width, so the button
        // text never squeezes the labels off the card). The result
        // line appears under the row only when there is one.
        val inner = ui.column()
        val row = ui.row()
        row.addView(ui.colorTile("↻", "#34C759", 36, 18f, 9))
        val textCol = ui.column()
        textCol.addView(ui.label(L("Check for updates", "Cek pembaruan", "检查更新"), 15f, ui.text, true))
        textCol.addView(ui.mutedLabel(
            "Installed version v${currentVersion ?: "?"}", 12f))
        row.addView(textCol, ui.lp(0, weight = 1f, start = 12))
        val button = ui.button(
            if (updateChecking) "Checking…" else "Check"
        ) { manualCheckForUpdate() }
        if (updateChecking) {
            button.isEnabled = false
            button.alpha = 0.6f
        }
        updateCheckButton = button
        row.addView(button, ui.lp(ui.wrap, start = 12))
        inner.addView(row)
        val status = ui.mutedLabel(updateCheckMessage ?: "", 13f)
        status.visibility =
            if (updateCheckMessage.isNullOrEmpty()) View.GONE else View.VISIBLE
        updateCheckStatus = status
        inner.addView(status, ui.lp(ui.match, top = 8))
        return ui.cardView(inner)
    }

    /** Refreshes the check row in place (no dashboard rebuild). */
    private fun refreshUpdateCheckRow() {
        updateCheckButton?.let { button ->
            button.text = if (updateChecking) "Checking…" else "Check"
            button.isEnabled = !updateChecking
            button.alpha = if (updateChecking) 0.6f else 1f
        }
        updateCheckStatus?.let { status ->
            status.text = updateCheckMessage ?: ""
            status.visibility =
                if (updateCheckMessage.isNullOrEmpty()) View.GONE else View.VISIBLE
        }
    }

    /**
     * Manual check: bypasses the once-a-day throttle (same public
     * GitHub endpoint, no token/cookies/account proxy — see
     * UpdateCheck). A newer release shows the existing banner at
     * the top of the dashboard, including a version previously
     * dismissed with Later; its Update button follows the existing
     * download/install flow. Up-to-date and failure are reported
     * on the row itself (and by toast if the user navigated away
     * while the check ran).
     */
    private fun manualCheckForUpdate() {
        if (updateChecking) return
        updateChecking = true
        updateCheckMessage = null
        refreshUpdateCheckRow()
        scope.launch {
            try {
                when (val result = UpdateCheck.checkNow(this@MainActivity)) {
                    is UpdateCheck.ManualResult.UpdateAvailable -> {
                        updateInfo = result.info
                        manualUpdateOverride = result.info.version
                        updateCheckMessage =
                            "Update v${result.info.version} available — see the banner above."
                        toast("Update v${result.info.version} available")
                        // The banner lives at the top: rebuild so it
                        // is actually on screen.
                        if (screen == Screen.Dashboard) show(Screen.Dashboard)
                    }
                    UpdateCheck.ManualResult.UpToDate -> {
                        updateInfo = null
                        manualUpdateOverride = null
                        updateCheckMessage =
                            "You're on the latest version (v${currentVersion ?: "?"})"
                        if (screen != Screen.Dashboard) toast(updateCheckMessage!!)
                    }
                    UpdateCheck.ManualResult.Failed -> {
                        updateCheckMessage =
                            "Couldn't check for updates. Check your connection and try again."
                        if (screen != Screen.Dashboard) toast(updateCheckMessage!!)
                    }
                    UpdateCheck.ManualResult.Busy -> {
                        updateCheckMessage =
                            "A check is already in progress — try again in a moment."
                    }
                }
            } finally {
                updateChecking = false
                if (screen == Screen.Dashboard) refreshUpdateCheckRow()
            }
        }
    }

    private fun dismissUpdate(info: UpdateInfo) {
        // Later also stops an in-flight update download: dismissing
        // the version and then being offered its installer anyway
        // would contradict the tap.
        val pendingId = UpdateCheck.pendingDownloadId(this)
        if (pendingId != -1L) {
            try {
                (getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager)
                    .remove(pendingId)
            } catch (e: Exception) { }
            UpdateCheck.clearPendingDownload(this)
        }
        updateDownloading = false
        UpdateCheck.dismiss(this, info.version)
        if (manualUpdateOverride == info.version) manualUpdateOverride = null
        if (updateInfo?.version == info.version) updateInfo = null
        toast("Update v${info.version} hidden. The next version will show again.")
        if (screen == Screen.Dashboard) show(Screen.Dashboard)
    }

    private fun canInstallPackages(): Boolean =
        packageManager.canRequestPackageInstalls()

    private fun startUpdate(info: UpdateInfo) {
        // A download from an earlier tap (or a previous process) may
        // already be running or finished: reuse it, never queue the
        // same .apk twice.
        val pendingId = UpdateCheck.pendingDownloadId(this)
        if (pendingId != -1L) {
            when (downloadStatus(pendingId)) {
                DownloadManager.STATUS_SUCCESSFUL -> {
                    tryInstallDownloaded(pendingId, info)
                    return
                }
                DownloadManager.STATUS_PENDING,
                DownloadManager.STATUS_RUNNING,
                DownloadManager.STATUS_PAUSED -> {
                    updateDownloading = true
                    toast("Update v${info.version} is already downloading\u2026")
                    if (screen == Screen.Dashboard) show(Screen.Dashboard)
                    return
                }
                else -> {
                    UpdateCheck.clearPendingDownload(this)
                    updateDownloading = false
                }
            }
        }
        if (info.apkUrl == null) {
            openReleasePage(info)
            return
        }
        // Ask for the install permission before downloading, so the
        // user is not left holding an .apk Android will not install.
        // It is checked again at install time in case it was revoked
        // while the download ran.
        if (!canInstallPackages()) {
            requestInstallPermission(info, afterDownload = false)
            return
        }
        startUpdateDownload(info)
    }

    /**
     * Android 8+ "install unknown apps" is per app: send the user to
     * this app's setting and continue automatically on return
     * (handleUpdateResume) once it is granted.
     */
    private fun requestInstallPermission(info: UpdateInfo, afterDownload: Boolean) {
        confirm(
            "Allow installing updates?",
            "Android asks once per app before it may install an update. " +
                "On the next screen, allow Muse Switcher to install unknown apps, " +
                "then come back \u2014 the update continues from here. " +
                "Your accounts are not touched.",
            "Open setting"
        ) {
            awaitingInstallPermission = true
            updateAfterPermission = if (afterDownload) null else info
            try {
                startActivity(Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:$packageName")))
            } catch (e: Exception) {
                awaitingInstallPermission = false
                updateAfterPermission = null
                toast("Could not open that setting \u2014 opening the release page instead.")
                openReleasePage(info)
            }
        }
    }

    private fun startUpdateDownload(info: UpdateInfo) {
        val url = info.apkUrl
        if (url == null) {
            openReleasePage(info)
            return
        }
        registerUpdateReceiver()
        try {
            val fileName = info.apkName ?: "MuseSwitcher-${info.version}.apk"
            // DownloadManager is a system process fetching direct: it
            // does not use the WebView ProxyController account proxy,
            // and no account cookies are attached \u2014 this is a
            // public GitHub asset. Same public Downloads destination
            // as chat downloads, no storage permission needed.
            val request = DownloadManager.Request(Uri.parse(url))
                .setTitle(fileName)
                .setDescription("Muse Switcher update v${info.version}")
                .setNotificationVisibility(
                    DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(
                    Environment.DIRECTORY_DOWNLOADS, fileName)
                .setMimeType(UpdateCheck.APK_MIME)
            request.addRequestHeader("User-Agent", "MuseSwitcher-Android")
            val manager =
                getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val id = manager.enqueue(request)
            UpdateCheck.setPendingDownload(this, id, info.version)
            updateDownloading = true
            Log.d(UpdateCheck.TAG,
                "decision=update-download-started version=${info.version}")
            toast("Downloading update v${info.version}\u2026")
            if (screen == Screen.Dashboard) show(Screen.Dashboard)
        } catch (e: Exception) {
            updateDownloading = false
            toast("Update download could not start \u2014 opening the release page.")
            openReleasePage(info)
        }
    }

    private fun registerUpdateReceiver() {
        if (updateReceiverRegistered) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                val id = intent?.getLongExtra(
                    DownloadManager.EXTRA_DOWNLOAD_ID, -1L) ?: -1L
                if (id != -1L) handleUpdateDownloadFinished(id)
            }
        }
        updateReceiver = receiver
        val filter = IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE)
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                // DownloadManager broadcasts from the system process,
                // so the receiver must be exported on Android 13+.
                // A spoofed broadcast gains nothing: the handler only
                // trusts DownloadManager's own status query and the
                // pending id this app recorded.
                registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                registerReceiver(receiver, filter)
            }
            updateReceiverRegistered = true
        } catch (e: Exception) {
            // Registration refused: handleUpdateResume still notices
            // the finished download when the user returns to the app.
            updateReceiver = null
            updateReceiverRegistered = false
        }
    }

    private fun downloadStatus(id: Long): Int? = try {
        val manager = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val cursor: Cursor? = manager.query(
            DownloadManager.Query().setFilterById(id))
        cursor?.use {
            if (it.moveToFirst()) {
                it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            } else {
                null
            }
        }
    } catch (e: Exception) {
        null
    }

    private fun handleUpdateDownloadFinished(id: Long) {
        if (id != UpdateCheck.pendingDownloadId(this)) return
        if (!activityResumed) {
            // Finished while the user is in another app: do not pop
            // the installer (or a dialog/browser) from the
            // background. The pending id stays recorded and
            // handleUpdateResume offers the installer on return.
            // A failed download is forgotten and the banner's
            // Update button retries; anything still running (only
            // reachable via a spoofed broadcast) is left alone.
            val status = downloadStatus(id)
            if (status == DownloadManager.STATUS_FAILED || status == null) {
                UpdateCheck.clearPendingDownload(this)
                updateDownloading = false
            } else if (status == DownloadManager.STATUS_SUCCESSFUL) {
                updateDownloading = false
            }
            return
        }
        when (downloadStatus(id)) {
            DownloadManager.STATUS_SUCCESSFUL -> {
                updateDownloading = false
                val info = updateInfo
                if (info != null) {
                    tryInstallDownloaded(id, info)
                } else {
                    // Banner state is gone (dismissed or already
                    // updated): do not offer an installer for it.
                    UpdateCheck.clearPendingDownload(this)
                }
            }
            DownloadManager.STATUS_PENDING,
            DownloadManager.STATUS_RUNNING,
            DownloadManager.STATUS_PAUSED -> updateDownloading = true
            else -> {
                // FAILED, or the download vanished (removed in the
                // Downloads app): fall back to the release page.
                UpdateCheck.clearPendingDownload(this)
                updateDownloading = false
                toast("Update download failed \u2014 opening the release page.")
                if (screen == Screen.Dashboard) show(Screen.Dashboard)
                updateInfo?.let { openReleasePage(it) }
            }
        }
    }

    private fun tryInstallDownloaded(id: Long, info: UpdateInfo) {
        if (!canInstallPackages()) {
            // Keep the pending download: granting the permission and
            // coming back installs this file, no re-download.
            requestInstallPermission(info, afterDownload = true)
            return
        }
        val manager = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val uri = try {
            manager.getUriForDownloadedFile(id)
        } catch (e: Exception) {
            null
        }
        // Claim before opening anything, so the receiver and the
        // on-resume recovery cannot both open the installer, and so
        // cancelling the installer does not re-offer it on resume.
        if (!UpdateCheck.claimPendingDownload(this, id)) return
        updateDownloading = false
        if (screen == Screen.Dashboard) show(Screen.Dashboard)
        if (uri == null) {
            toast("Downloaded update could not be opened \u2014 opening the release page.")
            openReleasePage(info)
            return
        }
        try {
            // content:// URI from DownloadManager plus the read grant
            // is what the package installer needs on modern Android;
            // installing over this copy keeps accounts and settings
            // (same applicationId, same release signing key).
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, UpdateCheck.APK_MIME)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            Log.d(UpdateCheck.TAG,
                "decision=update-install-opened version=${info.version}")
            startActivity(intent)
        } catch (e: Exception) {
            toast("Could not open the installer \u2014 opening the release page.")
            openReleasePage(info)
        }
    }

    /**
     * Returning to the app: continue an update that was waiting on
     * the install permission, or notice a download that finished
     * while the app was closed (the receiver dies with the process,
     * the pending download id in preferences does not).
     */
    private fun handleUpdateResume() {
        if (awaitingInstallPermission) {
            awaitingInstallPermission = false
            val next = updateAfterPermission
            updateAfterPermission = null
            if (canInstallPackages()) {
                if (next != null) {
                    startUpdateDownload(next)
                    return
                }
                val pendingId = UpdateCheck.pendingDownloadId(this)
                val info = updateInfo
                if (pendingId != -1L && info != null &&
                    downloadStatus(pendingId) == DownloadManager.STATUS_SUCCESSFUL
                ) {
                    tryInstallDownloaded(pendingId, info)
                    return
                }
            } else {
                toast("Install permission not granted yet. Tap Update again when ready.")
                return
            }
        }
        val pendingId = UpdateCheck.pendingDownloadId(this)
        if (pendingId == -1L) return
        when (downloadStatus(pendingId)) {
            DownloadManager.STATUS_SUCCESSFUL -> {
                updateDownloading = false
                val info = updateInfo
                if (info != null) tryInstallDownloaded(pendingId, info)
                else UpdateCheck.clearPendingDownload(this)
            }
            DownloadManager.STATUS_PENDING,
            DownloadManager.STATUS_RUNNING,
            DownloadManager.STATUS_PAUSED -> {
                registerUpdateReceiver()
                updateDownloading = true
            }
            else -> {
                UpdateCheck.clearPendingDownload(this)
                updateDownloading = false
            }
        }
    }

    private fun openReleasePage(info: UpdateInfo) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(info.releaseUrl)))
        } catch (e: Exception) {
            toast("No browser found. Release page: ${info.releaseUrl}")
        }
    }

    private fun toggleBackgroundAutoApprove() {
        if (AutoApproveService.isEnabled(this)) {
            AutoApproveService.stop(this)
            toast("Background auto-approve off.")
            show(Screen.Dashboard)
            return
        }
        if (store.accounts.none { it.autoApprove }) {
            toast("Turn on auto-approve for at least one account first (Manage accounts).")
            return
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 51)
        }
        AutoApproveService.start(this)
        toast("Background auto-approve on. A persistent notification shows it is running.")
        // Battery optimisation can still kill the service on some phones.
        val pm = getSystemService(PowerManager::class.java)
        if (pm != null && !pm.isIgnoringBatteryOptimizations(packageName)) {
            confirm(
                "Allow unrestricted battery?",
                "Android may stop background auto-approve to save battery. " +
                    "Allow Muse Switcher to ignore battery optimisation so approvals " +
                    "keep working while you are away?",
                "Open setting"
            ) {
                try {
                    startActivity(Intent(
                        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:$packageName")))
                } catch (e: Exception) {
                    toast("Could not open the battery setting on this phone.")
                }
            }
        }
        show(Screen.Dashboard)
    }

    private fun refreshLiveQuota() {
        // Only live WebViews, like iOS: the dashboard never opens pages itself.
        val live = webViews.liveIds()
        if (live.isEmpty()) {
            toast("No account page is open yet. Open an account once and its quota fills in.")
            return
        }
        // Android's proxy is app-wide: refreshing an account whose
        // page is not on its own route would fetch its quota through
        // another account's proxy. Skip those honestly instead.
        // Draining the auto-approve log is local-only, so it still
        // runs for every live account, skipped or not.
        var skipped = 0
        for (id in live) {
            webViews.drainAutoApproveLog(id)
            if (webViews.proxyRouteReady(id)) {
                webViews.existing(id)?.let { webViews.quota.refresh(id, it, force = true) }
            } else skipped++
        }
        if (skipped > 0) {
            toast("$skipped account(s) skipped: open the account to refresh its quota " +
                "through its own proxy.")
        }
        show(Screen.Dashboard)
    }

    // ---- Account WebView + quick switch ----

    private fun accountScreen(id: String): View {
        val acc = store.account(id) ?: return dashboardScreen()
        acc.lastOpenedAt = System.currentTimeMillis(); store.saveAccounts()
        val view = webViews.webView(acc)
        try { view.onResume() } catch (e: Exception) { }
        (view.parent as? ViewGroup)?.removeView(view)

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(ui.card)
            setPadding(ui.dp(10), ui.dp(8), ui.dp(10), ui.dp(8))
        }
        bar.addView(ui.button("‹") { show(Screen.Dashboard) }, ui.lp(ui.wrap, end = 8))
        val snap = store.quota[acc.id]
        val pillText = acc.name + (snap?.planRemainingPercent?.let { " · $it%" } ?: "") + "  ▾"
        bar.addView(ui.chip(pillText, true) { quickSwitch(acc.id) }, ui.lp(0, weight = 1f, end = 8))
        bar.addView(ui.button("↻") {
            // Make sure this account's route is the applied one
            // before its page fetches quota through it.
            scope.launch {
                if (webViews.prepareProxyFor(acc)) {
                    webViews.quota.refresh(acc.id, view, force = true)
                }
            }
            toast("Checking quota…")
        }, ui.lp(ui.wrap, end = 8))
        bar.addView(ui.button("⌂") { view.loadUrl(WebViewManager.MUSE_URL) }, ui.lp(ui.wrap))

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(ui.bg)
        }
        col.addView(bar, LinearLayout.LayoutParams(ui.match, ui.wrap))
        // Current host, always visible: a contained sign-in may be on an
        // IdP host inside this view, and the user must see which one.
        val routeText = acc.proxy?.takeIf { it.isActive }?.let {
            " \u00b7 proxy ${it.type.label} ${it.host}:${it.port}"
        } ?: " \u00b7 direct"
        val hostLabel = ui.mutedLabel(
            (view.url?.let { Uri.parse(it).host } ?: "muse.ai") + routeText, 11f)
        hostLabel.setPadding(ui.dp(12), ui.dp(2), ui.dp(12), ui.dp(4))
        hostLabel.setBackgroundColor(ui.card)
        accountHostLabel = hostLabel
        accountHostAccountId = acc.id
        col.addView(hostLabel, LinearLayout.LayoutParams(ui.match, ui.wrap))
        col.addView(view, LinearLayout.LayoutParams(ui.match, 0, 1f))
        return col
    }

    private fun quickSwitch(currentId: String) {
        val names = store.accounts.map { acc ->
            val q = store.quota[acc.id]?.planRemainingPercent?.let { " · $it% left" } ?: ""
            (if (acc.id == currentId) "● " else "") + acc.name + q
        }.toTypedArray()
        AlertDialog.Builder(this).setTitle("Switch account")
            .setItems(names) { _, which -> show(Screen.Account(store.accounts[which].id)) }
            .setNegativeButton(L("Cancel", "Batal", "取消"), null).show()
    }

    // ---- Add account ----

    private fun addAccountScreen(): View {
        val nameInput = ui.input("Account name (e.g. Main, Work 2)")
        val emailInput = ui.input("Email (optional, only a label)")
        val proxyInput = ui.input("Proxy (optional) protocol://user:pass@host:port")
        val cookieInput = ui.input("Paste cookies…", multiline = true, minLines = 5)

        // Optional dedicated proxy, desktop create-account parity:
        // set it here and even the first sign-in uses it. Returns
        // (settings, password), (null, null) for an empty field, or
        // null after alerting when the text does not parse.
        fun parsedProxy(): Pair<AccountProxySettings?, String?>? {
            val text = proxyInput.text.toString().trim()
            if (text.isEmpty()) return null to null
            val parsed = ProxyLogic.parse(text)
            if (parsed == null) {
                alert("Proxy address not recognised",
                    "Use protocol://user:pass@host:port (protocol is http or socks5) " +
                        "or host:port:user:pass \u2014 or clear the field to use your " +
                        "normal connection. The proxy tutorial shows examples.")
                return null
            }
            return parsed.first to parsed.second
        }
        fun withProxy(acc: MuseAccount, parsed: Pair<AccountProxySettings?, String?>) {
            val settings = parsed.first ?: return
            val password = parsed.second
            if (!password.isNullOrEmpty()) {
                settings.passwordCipher = ProxyPasswordCrypto.encrypt(password)
            }
            acc.proxy = settings
        }

        fun named(): String? {
            val n = nameInput.text.toString().trim()
            if (n.isEmpty()) { toast("Give the account a name first."); return null }
            if (store.accounts.any { it.name.equals(n, true) }) {
                toast("An account with that name already exists."); return null
            }
            return n
        }

        val col = ui.column()
        col.addView(header("Add account") { show(Screen.Dashboard) })
        col.addView(ui.spacer(16))
        col.addView(nameInput); col.addView(ui.spacer(10)); col.addView(emailInput)
        col.addView(ui.spacer(10)); col.addView(proxyInput)
        col.addView(ui.spacer(6))
        col.addView(ui.mutedLabel(
            "Optional dedicated proxy for this account only. Leave empty for your normal " +
                "connection. Never use a free proxy for a logged-in account.", 12f))
        col.addView(ui.spacer(6))
        col.addView(ui.button("How do I get a proxy?") {
            proxyTutorialReturn = Screen.AddAccount
            show(Screen.ProxyTutorial)
        }, ui.lp(ui.match))
        col.addView(ui.spacer(20))
        col.addView(ui.label("Sign in here", 16f, ui.text, true))
        col.addView(ui.spacer(6))
        col.addView(ui.mutedLabel("After creating the account, muse.ai opens in its own isolated view. Sign in once — your session is saved automatically."))
        col.addView(ui.spacer(10))
        col.addView(ui.button("Create and sign in", primary = true) {
            val n = named() ?: return@button
            val parsed = parsedProxy() ?: return@button
            val acc = MuseAccount(
                name = n, email = emailInput.text.toString().trim().ifEmpty { null },
                colorHex = accountPalette[store.accounts.size % accountPalette.size]
            )
            withProxy(acc, parsed)
            store.accounts.add(acc); store.saveAccounts()
            // The user explicitly asked to sign in: arm auth-flow
            // containment so the login's first hop stays in-app whatever
            // IdP host muse.ai sends it to.
            webViews.armAuthFlow(acc.id)
            show(Screen.Account(acc.id))
        })
        col.addView(ui.spacer(24))
        col.addView(ui.label("Or import cookies", 16f, ui.text, true))
        col.addView(ui.spacer(6))
        col.addView(ui.mutedLabel("JSON array, Netscape cookies.txt, or a raw name=value; header. Cookies are your login — never send them to anyone."))
        col.addView(ui.spacer(10))
        col.addView(cookieInput)
        col.addView(ui.spacer(10))
        col.addView(ui.button("Import cookies", primary = true) {
            val n = named() ?: return@button
            val cookies = CookieLogic.parseCookieInput(cookieInput.text.toString())
            if (cookies.isEmpty()) {
                alert("No cookies found",
                    "That text did not contain cookies in JSON, Netscape, or raw header form. The tutorial shows exactly what to copy.")
                return@button
            }
            val parsed = parsedProxy() ?: return@button
            createImportedAccount(
                n, emailInput.text.toString().trim().ifEmpty { null }, cookies, parsed)
        })
        col.addView(ui.spacer(10))
        val r = ui.row()
        r.addView(ui.button("Choose a file…") { pickImportFile() }, ui.lp(0, weight = 1f, end = 8))
        r.addView(ui.button("How do I get cookies?") { show(Screen.Tutorial) }, ui.lp(0, weight = 1f))
        col.addView(r)
        col.addView(ui.spacer(10))
        col.addView(ui.mutedLabel("A file can be a Muse Switcher plain backup (all accounts, duplicates skipped) or one account's cookies."))
        val page = ui.column(col)
        page.setPadding(ui.dp(18), ui.dp(18), ui.dp(18), ui.dp(32))
        return ui.scroll(page)
    }

    private fun createImportedAccount(
        name: String, email: String?, cookies: List<StoredCookie>,
        proxy: Pair<AccountProxySettings?, String?> = null to null
    ) {
        val acc = MuseAccount(
            name = name, email = email,
            colorHex = accountPalette[store.accounts.size % accountPalette.size],
            cookies = cookies.toMutableList()
        )
        proxy.first?.let { settings ->
            if (!proxy.second.isNullOrEmpty()) {
                settings.passwordCipher = ProxyPasswordCrypto.encrypt(proxy.second!!)
            }
            acc.proxy = settings
        }
        store.accounts.add(acc); store.saveAccounts()
        scope.launch {
            val report = webViews.importCookies(acc.id, cookies)
            alert("Account added", report.summary() +
                if (report.accepted == 0) "\n\nNothing usable was imported — the cookies may be expired. Copy fresh ones or sign in here once."
                else "\n\nOpening the account now.")
            if (report.accepted > 0) show(Screen.Account(acc.id)) else show(Screen.Dashboard)
        }
    }

    // ---- Manage: rename, reorder, multi-select delete ----

    private fun manageScreen(): View {
        val col = ui.column()
        col.addView(header("Manage accounts") { show(Screen.Dashboard) })
        col.addView(ui.spacer(8))
        col.addView(ui.mutedLabel("Rename, set a dedicated proxy, move accounts up or down, or tick several and delete them together. Deleting wipes that account's isolated profile on this phone; the Muse account itself is untouched."))
        col.addView(ui.spacer(14))
        val top = ui.row()
        top.addView(ui.button(if (manageSelected.size == store.accounts.size && store.accounts.isNotEmpty()) "Select none" else "Select all") {
            manageSelected = if (manageSelected.size == store.accounts.size) mutableSetOf()
            else store.accounts.map { it.id }.toMutableSet()
            show(Screen.Manage)
        }, ui.lp(0, weight = 1f, end = 8))
        top.addView(ui.button("Delete selected (${manageSelected.size})", dangerBtn = true) {
            if (manageSelected.isEmpty()) { toast("Tick at least one account first."); return@button }
            val names = store.accounts.filter { it.id in manageSelected }.joinToString(", ") { it.name }
            confirm("Delete ${manageSelected.size} account(s)?",
                "$names\n\nTheir saved sessions on this phone are wiped. The Muse accounts and chats themselves stay. This cannot be undone.",
                "Delete") { deleteAccounts(manageSelected.toSet()) }
        }, ui.lp(0, weight = 1f))
        col.addView(top)
        col.addView(ui.spacer(14))

        store.accounts.forEachIndexed { index, acc ->
            val inner = ui.column()
            val r = ui.row()
            val box = ui.check("", acc.id in manageSelected)
            box.setOnCheckedChangeListener { _, checked ->
                if (checked) manageSelected.add(acc.id) else manageSelected.remove(acc.id)
            }
            r.addView(box)
            r.addView(ui.avatar(acc.name, acc.colorHex, 38))
            val nameCol = ui.column()
            nameCol.addView(ui.label("  ${acc.name}", 16f, ui.text, true))
            acc.proxy?.let { proxy ->
                nameCol.addView(ui.badge(proxy.badgeText, proxy.enabled), ui.lp(ui.wrap, start = 6, top = 3))
            }
            r.addView(nameCol, ui.lp(0, weight = 1f))
            r.addView(ui.button("↑") { moveAccount(index, -1) }, ui.lp(ui.wrap, end = 6))
            r.addView(ui.button("↓") { moveAccount(index, 1) }, ui.lp(ui.wrap))
            inner.addView(r)
            inner.addView(ui.spacer(8))
            if (acc.autoApprove) {
                inner.addView(ui.spacer(8))
                inner.addView(ui.label(
                    "🛡 Auto-approve ${acc.autoApproveModeLabel}", 13f, ui.warn, true))
            }
            inner.addView(ui.spacer(8))
            inner.addView(ui.button(
                if (acc.autoApprove) "Auto-approve ${acc.autoApproveModeLabel} — change…"
                else "Turn on auto-approve…"
            ) { toggleAutoApprove(acc) }, ui.lp(ui.match))
            inner.addView(ui.spacer(8))
            val r2 = ui.row()
            r2.addView(ui.button("Rename") { renameAccount(acc) }, ui.lp(0, weight = 1f, end = 8))
            r2.addView(ui.button("Proxy") { show(Screen.Proxy(acc.id)) }, ui.lp(0, weight = 1f, end = 8))
            r2.addView(ui.button("Delete", dangerBtn = true) {
                confirm("Delete ${acc.name}?",
                    "Its saved session on this phone is wiped. The Muse account itself stays.",
                    "Delete") { deleteAccounts(setOf(acc.id)) }
            }, ui.lp(0, weight = 1f))
            inner.addView(r2)
            col.addView(ui.cardView(inner))
            col.addView(ui.spacer(10))
        }
        if (store.accounts.isEmpty()) col.addView(ui.mutedLabel("No accounts yet."))
        val page = ui.column(col)
        page.setPadding(ui.dp(18), ui.dp(18), ui.dp(18), ui.dp(32))
        return ui.scroll(page)
    }

    private fun toggleAutoApprove(acc: MuseAccount) {
        val items = if (acc.autoApprove) {
            arrayOf("Filtered — danger cards stay manual",
                "Full — allow everything", "Turn off")
        } else {
            arrayOf("Filtered — danger cards stay manual",
                "Full — allow everything")
        }
        AlertDialog.Builder(this)
            .setTitle("Auto-approve for ${acc.name}?")
            .setMessage(
                "Filtered: one-time tool “Allow” buttons for this account are clicked " +
                "automatically, including publish/post/upload/schedule content. " +
                "Payment/purchase, sending email or messages to people, cards whose main " +
                "purpose is deleting, password/credential/security changes, “Always allow”, " +
                "and anything ambiguous stay manual.\n\n" +
                "Full: EVERY standard one-time “Allow”/“Approve” card is clicked " +
                "automatically, whatever the task — including payment, deleting and " +
                "password cards. Only “Always allow” (permanent permission) is never " +
                "clicked. Full is dangerous: only choose it for an account where that is " +
                "really what you want. Detection is text-based and cannot be perfect " +
                "in either mode.")
            .setItems(items) { _, which ->
                when {
                    acc.autoApprove && which == 2 -> {
                        acc.autoApprove = false
                        acc.autoApproveFull = false
                        store.saveAccounts()
                        webViews.applyAutoApprove(acc.id, false)
                        toast("Auto-approve off for ${acc.name}. Approvals wait for you again.")
                    }
                    else -> {
                        acc.autoApprove = true
                        acc.autoApproveFull = which == 1
                        store.saveAccounts()
                        webViews.applyAutoApprove(acc.id, true, acc.autoApproveFull)
                        toast("Auto-approve ${acc.autoApproveModeLabel} for ${acc.name}.")
                    }
                }
                refreshAutoApproveWatch()
                show(Screen.Manage)
            }
            .setNegativeButton(L("Cancel", "Batal", "取消"), null)
            .show()
    }

    private fun moveAccount(index: Int, delta: Int) {
        val target = index + delta
        if (target !in store.accounts.indices) return
        val acc = store.accounts.removeAt(index)
        store.accounts.add(target, acc)
        store.saveAccounts()
        show(Screen.Manage)
    }

    private fun renameAccount(acc: MuseAccount) {
        val input = ui.input("Name", acc.name)
        val email = ui.input("Email (optional)", acc.email ?: "")
        val box = ui.column(input, ui.spacer(10), email)
        box.setPadding(ui.dp(20), ui.dp(12), ui.dp(20), ui.dp(4))
        AlertDialog.Builder(this).setTitle("Rename account").setView(box)
            .setNegativeButton(L("Cancel", "Batal", "取消"), null)
            .setPositiveButton("Save") { _, _ ->
                val n = input.text.toString().trim()
                if (n.isNotEmpty()) {
                    acc.name = n
                    acc.email = email.text.toString().trim().ifEmpty { null }
                    store.saveAccounts()
                }
                show(Screen.Manage)
            }.show()
    }

    private fun deleteAccounts(ids: Set<String>) {
        for (id in ids) webViews.purgeAccount(id)
        webViews.quota.forget(ids)
        store.accounts.removeAll { it.id in ids }
        // Group members are left in place on purpose, like iOS: the engine
        // skips accounts that no longer exist and transcripts keep names.
        manageSelected.removeAll(ids)
        store.saveAccounts()
        toast("Deleted. Profile data finishes clearing at next app start.")
        show(Screen.Manage)
    }

    // ---- Dedicated proxy (per account; Android route is process-wide) ----

    private fun proxyScreen(id: String): View {
        val acc = store.account(id) ?: return manageScreen()
        val existing = acc.proxy
        var type = existing?.type ?: ProxyType.HTTP

        val col = ui.column()
        col.addView(header("Proxy \u2014 ${acc.name}") { show(Screen.Manage) })
        col.addView(ui.spacer(10))
        col.addView(ui.mutedLabel(
            "Only this account uses this proxy \u2014 sign-in, chats, quota, downloads and " +
                "group chats included. If the proxy is down, this account will not load " +
                "instead of silently using your real IP."))
        col.addView(ui.spacer(8))
        col.addView(ui.cardView(ui.mutedLabel(
            "Honest Android limit: Android applies one proxy to the whole app at a time, " +
                "not per account profile. This app switches it to the account in use " +
                "before that account loads or sends, reloads a page that was loaded " +
                "under another route, and runs group turns with different proxies one " +
                "at a time so no account ever sends through another's proxy. On iPhone " +
                "and desktop each account truly has its own.", 13f)))
        col.addView(ui.spacer(14))

        val enabledCheck = ui.check(
            "Use a dedicated proxy for this account", existing?.enabled ?: false)
        col.addView(enabledCheck)
        col.addView(ui.spacer(12))

        val typeRow = ui.row()
        lateinit var httpChip: android.widget.Button
        lateinit var socksChip: android.widget.Button
        fun drawTypeChips() {
            httpChip.background = if (type == ProxyType.HTTP) {
                ui.rounded(ui.accent, 20)
            } else ui.rounded(ui.card, 20, ui.line)
            httpChip.setTextColor(
                if (type == ProxyType.HTTP) android.graphics.Color.WHITE else ui.text)
            socksChip.background = if (type == ProxyType.SOCKS5) {
                ui.rounded(ui.accent, 20)
            } else ui.rounded(ui.card, 20, ui.line)
            socksChip.setTextColor(
                if (type == ProxyType.SOCKS5) android.graphics.Color.WHITE else ui.text)
        }
        httpChip = ui.chip("HTTP", type == ProxyType.HTTP) {
            type = ProxyType.HTTP; drawTypeChips()
        }
        socksChip = ui.chip("SOCKS5", type == ProxyType.SOCKS5) {
            type = ProxyType.SOCKS5; drawTypeChips()
        }
        typeRow.addView(httpChip, ui.lp(0, weight = 1f, end = 8))
        typeRow.addView(socksChip, ui.lp(0, weight = 1f))
        col.addView(typeRow)
        col.addView(ui.spacer(6))
        col.addView(ui.mutedLabel(
            "Android note: SOCKS5 with a username/password cannot be sent by Android's " +
                "WebView (a Chromium limit) \u2014 such a proxy will fail to load. Use the " +
                "provider's HTTP endpoint for password proxies, or IP whitelist for " +
                "SOCKS5. HTTP username/password works.", 12f))
        col.addView(ui.spacer(12))

        val hostInput = ui.input("Host (gate.example.com)", existing?.host ?: "")
        val portInput = ui.input(
            "Port (8080)", existing?.let { it.port.toString() } ?: "")
        portInput.inputType = android.text.InputType.TYPE_CLASS_NUMBER
        val userInput = ui.input("Username (optional)", existing?.username ?: "")
        val passInput = ui.passwordInput(
            if (existing?.hasPassword == true) {
                "Password (saved \u2014 leave blank to keep)"
            } else "Password (optional)")
        col.addView(hostInput); col.addView(ui.spacer(10))
        col.addView(portInput); col.addView(ui.spacer(10))
        col.addView(userInput); col.addView(ui.spacer(10))
        col.addView(passInput)
        col.addView(ui.spacer(6))
        col.addView(ui.mutedLabel(
            "Leave username and password empty if your provider whitelists your IP. " +
                "The password is stored encrypted with a key in this phone's keystore " +
                "\u2014 never in the cookie backup.", 12f))
        col.addView(ui.spacer(16))

        val pasteInput = ui.input("Paste protocol://user:pass@host:port")
        col.addView(pasteInput)
        col.addView(ui.spacer(8))
        val pasteRow = ui.row()
        pasteRow.addView(ui.button("Fill the fields from this") {
            val parsed = ProxyLogic.parse(pasteInput.text.toString())
            if (parsed == null) {
                alert("Proxy address not recognised",
                    "Use protocol://user:pass@host:port (protocol is http or socks5) " +
                        "or host:port:user:pass \u2014 the tutorial shows examples.")
            } else {
                enabledCheck.isChecked = true
                type = parsed.first.type; drawTypeChips()
                hostInput.setText(parsed.first.host)
                portInput.setText(parsed.first.port.toString())
                userInput.setText(parsed.first.username ?: "")
                passInput.setText(parsed.second ?: "")
                pasteInput.setText("")
                toast("Filled in. Test the connection, then Save.")
            }
        }, ui.lp(0, weight = 1f, end = 8))
        pasteRow.addView(ui.button("How do I get a proxy?") {
            proxyTutorialReturn = Screen.Proxy(acc.id)
            show(Screen.ProxyTutorial)
        }, ui.lp(0, weight = 1f))
        col.addView(pasteRow)
        col.addView(ui.spacer(16))

        val testLabel = ui.mutedLabel("", 14f)
        // Validates the fields; null after alerting. [forTest] ignores
        // the on/off switch. Returns settings + effective password.
        fun validated(forTest: Boolean): Pair<AccountProxySettings?, String?>? {
            val host = hostInput.text.toString().trim()
            val portText = portInput.text.toString().trim()
            val username = userInput.text.toString().trim()
            val password = passInput.text.toString()
            if (!enabledCheck.isChecked && !forTest && host.isEmpty() &&
                portText.isEmpty() && username.isEmpty() && password.isEmpty()
            ) {
                return null to null
            }
            val port = portText.toIntOrNull()
            if (port == null) {
                alert("Check the proxy", "The port must be a number between 1 and 65535, like 8080 or 1080.")
                return null
            }
            val problem = ProxyLogic.validate(
                host, port, username.ifEmpty { null })
            if (problem != null) {
                alert("Check the proxy", problem)
                return null
            }
            if (username.isEmpty() && password.isNotEmpty()) {
                alert("Check the proxy",
                    "You typed a password but no username. Fill in both, or clear both " +
                        "if your provider whitelists your IP.")
                return null
            }
            if (username.isNotEmpty() && password.isEmpty() &&
                existing?.hasPassword != true
            ) {
                alert("Check the proxy",
                    "You typed a username but no password. Fill in both, or clear both " +
                        "if your provider whitelists your IP.")
                return null
            }
            val settings = AccountProxySettings(
                enabled = if (forTest) true else enabledCheck.isChecked,
                type = type, host = host, port = port,
                username = username.ifEmpty { null },
                passwordCipher = existing?.passwordCipher)
            val effectivePassword = when {
                password.isNotEmpty() -> password
                username.isNotEmpty() -> ProxyPasswordCrypto.decrypt(existing?.passwordCipher)
                else -> null
            }
            return settings to effectivePassword
        }

        col.addView(ui.button("Test connection") {
            val checked = validated(forTest = true) ?: return@button
            val settings = checked.first ?: return@button
            testLabel.text = "Testing\u2026"
            scope.launch {
                var message = webViews.testProxy(settings, checked.second)
                if (settings.type == ProxyType.SOCKS5 && !settings.username.isNullOrEmpty()) {
                    message += "\nNote: this test can pass while the account page still " +
                        "fails \u2014 Android's WebView cannot send a SOCKS5 password. " +
                        "Use the provider's HTTP endpoint instead."
                }
                if (!webViews.proxySupported()) {
                    message += "\nWarning: this device's WebView does not support proxy " +
                        "override, so the account page cannot use any proxy here."
                }
                testLabel.text = message
            }
        }, ui.lp(ui.match))
        col.addView(ui.spacer(8))
        col.addView(testLabel)
        col.addView(ui.spacer(16))

        col.addView(ui.button("Save", primary = true) {
            if (engine.isRunning) {
                alert("Group round running",
                    "Wait for the group round to finish (or cancel it) before changing " +
                        "a proxy \u2014 Android's proxy is app-wide while it runs.")
                return@button
            }
            val checked = validated(forTest = false) ?: return@button
            val settings = checked.first
            if (settings != null) {
                val typedPassword = passInput.text.toString()
                settings.passwordCipher = when {
                    settings.username.isNullOrEmpty() -> null
                    typedPassword.isNotEmpty() -> {
                        val cipher = ProxyPasswordCrypto.encrypt(typedPassword)
                        if (cipher == null) {
                            alert("Could not save",
                                "The password could not be encrypted with this phone's " +
                                    "keystore, so nothing was changed.")
                            return@button
                        }
                        cipher
                    }
                    else -> existing?.passwordCipher
                }
            }
            acc.proxy = settings
            store.saveAccounts()
            webViews.onProxySaved(acc)
            toast(
                if (settings?.enabled == true) {
                    "Proxy saved. The account reloads under it next time it opens."
                } else if (settings != null) {
                    "Proxy saved but off. The account uses your normal connection."
                } else {
                    "Proxy removed. The account uses your normal connection."
                })
            show(Screen.Manage)
        }, ui.lp(ui.match))
        if (existing != null) {
            col.addView(ui.spacer(10))
            col.addView(ui.button("Remove proxy from this account", dangerBtn = true) {
                if (engine.isRunning) {
                    alert("Group round running",
                        "Wait for the group round to finish (or cancel it) before " +
                            "changing a proxy.")
                    return@button
                }
                confirm("Remove this account's proxy?",
                    "The saved password is deleted too, and the account goes back to " +
                        "your normal connection.",
                    "Remove") {
                    acc.proxy = null
                    store.saveAccounts()
                    webViews.onProxySaved(acc)
                    toast("Proxy removed.")
                    show(Screen.Manage)
                }
            }, ui.lp(ui.match))
        }
        col.addView(ui.spacer(10))
        col.addView(ui.mutedLabel(
            "Saving reloads this account's page next time you open it, so the new route " +
                "applies to everything. The login itself is kept.", 12f))

        val page = ui.column(col)
        page.setPadding(ui.dp(18), ui.dp(18), ui.dp(18), ui.dp(32))
        return ui.scroll(page)
    }

    // ---- Backup / files ----

    private fun backupMenu() {
        AlertDialog.Builder(this).setTitle("Plain cookies backup (JSON)")
            .setMessage("The same format as the Mac and iOS apps. Treat the file like a password: whoever holds it is logged in. Proxy settings and passwords are not included.")
            .setPositiveButton("Export all") { _, _ -> exportBackup() }
            .setNeutralButton("Import file…") { _, _ -> pickImportFile() }
            .setNegativeButton(L("Cancel", "Batal", "取消"), null).show()
    }

    private fun exportBackup() {
        if (store.accounts.isEmpty()) { toast("No accounts to export yet."); return }
        var live = 0
        for (acc in store.accounts) if (webViews.syncMirror(acc.id)) live++
        pendingExport = CookieLogic.exportBackup(store.accounts)
        val stamp = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/json"
            putExtra(Intent.EXTRA_TITLE, "muse-switcher-cookies-$stamp.json")
        }
        toast(if (live > 0) "Read live cookies for $live account(s)."
              else "WebView gave no live cookies; exporting the saved mirror.")
        try { startActivityForResult(intent, REQ_EXPORT_FILE) }
        catch (e: Exception) { toast("No file picker on this device.") }
    }

    private fun pickImportFile() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        try { startActivityForResult(intent, REQ_IMPORT_FILE) }
        catch (e: Exception) { toast("No file picker on this device.") }
    }

    private fun handleImportedText(text: String) {
        val trimmed = text.trim()
        if (trimmed.startsWith("{")) {
            val result = CookieLogic.importBackup(trimmed, store.accounts)
            if (!result.valid) {
                alert("Not a backup file",
                    "That JSON has no accounts list. A Muse Switcher plain backup, or one account's cookies, works here. The encrypted .musebackup file does not.")
                return
            }
            store.accounts.addAll(result.added); store.saveAccounts()
            scope.launch {
                var accepted = 0; var expired = 0; var rejected = 0
                for (acc in result.added) {
                    val r = webViews.importCookies(acc.id, acc.cookies)
                    accepted += r.accepted; expired += r.expired.size; rejected += r.rejected.size
                }
                alert("Backup imported",
                    "${result.added.size} account(s) added, ${result.skipped} duplicate(s) skipped. " +
                        "$accepted cookies accepted, $expired already expired, $rejected rejected by WebView.")
                show(Screen.Dashboard)
            }
            return
        }
        val cookies = CookieLogic.parseCookieInput(trimmed)
        if (cookies.isEmpty()) {
            alert("No cookies found", "That file did not contain cookies in JSON, Netscape, or raw header form.")
            return
        }
        val input = ui.input("Account name")
        val box = ui.column(input)
        box.setPadding(ui.dp(20), ui.dp(12), ui.dp(20), ui.dp(4))
        AlertDialog.Builder(this).setTitle("Name this account")
            .setMessage("${cookies.size} cookies found in the file.")
            .setView(box)
            .setNegativeButton(L("Cancel", "Batal", "取消"), null)
            .setPositiveButton("Import") { _, _ ->
                val n = input.text.toString().trim()
                if (n.isEmpty() || store.accounts.any { it.name.equals(n, true) }) {
                    toast("That name is empty or already used.")
                } else createImportedAccount(n, null, cookies)
            }.show()
    }

    private fun openWebFileChooser(
        callback: ValueCallback<Array<Uri>>,
        params: WebChromeClient.FileChooserParams
    ): Boolean {
        webFileCallback?.onReceiveValue(null)
        webFileCallback = callback
        return try {
            startActivityForResult(params.createIntent(), REQ_WEB_FILE); true
        } catch (e: Exception) {
            webFileCallback = null; false
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        when (requestCode) {
            REQ_IMPORT_FILE -> {
                val uri = data?.data ?: return
                if (resultCode != RESULT_OK) return
                val text = try {
                    contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                } catch (e: Exception) { null }
                if (text.isNullOrEmpty()) toast("That file could not be read.") else handleImportedText(text)
            }
            REQ_EXPORT_FILE -> {
                val uri = data?.data; val text = pendingExport
                pendingExport = null
                if (resultCode != RESULT_OK || uri == null || text == null) return
                try {
                    contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                    toast("Backup saved. Keep it like a password, delete copies you do not need.")
                } catch (e: Exception) { toast("The backup could not be written.") }
            }
            REQ_TEAM_FILE -> {
                if (resultCode != RESULT_OK) return
                val uris = mutableListOf<Uri>()
                data?.clipData?.let { clip ->
                    for (i in 0 until clip.itemCount) {
                        clip.getItemAt(i).uri?.let { uris.add(it) }
                    }
                }
                if (uris.isEmpty()) data?.data?.let { uris.add(it) }
                val groupId = teamPendingGroupId ?: return
                for (uri in uris) stageTeamAttachment(groupId, uri)
                (screen as? Screen.TeamThread)?.let { updateTeamThread(it.groupId) }
            }
            REQ_TEAM_AVATAR -> {
                if (resultCode != RESULT_OK) return
                val uri = data?.data ?: return
                val profile = pendingAvatarProfile ?: return
                saveAvatarPhoto(profile, uri)
                avatarRefresh?.invoke()
            }
            REQ_WEB_FILE -> {
                val callback = webFileCallback; webFileCallback = null
                val uris = when {
                    resultCode != RESULT_OK -> null
                    data?.clipData != null -> Array(data.clipData!!.itemCount) { data.clipData!!.getItemAt(it).uri }
                    data?.data != null -> arrayOf(data.data!!)
                    else -> null
                }
                callback?.onReceiveValue(uris)
            }
        }
    }

    // ---- Cookie tutorial (iOS text, phone wording adapted to Android) ----

    private fun tutorialScreen(): View {
        val col = ui.column()
        fun section(title: String) {
            col.addView(ui.spacer(20)); col.addView(ui.label(title, 17f, ui.text, true)); col.addView(ui.spacer(8))
        }
        fun step(n: Int, s: String) { col.addView(ui.label("$n.  $s", 14f)); col.addView(ui.spacer(8)) }
        fun bullet(s: String) { col.addView(ui.label("•  $s", 14f)); col.addView(ui.spacer(6)) }
        fun note(s: String) {
            col.addView(ui.cardView(ui.label(s, 13f, ui.muted))); col.addView(ui.spacer(8))
        }
        col.addView(header("How to get cookies") { show(Screen.AddAccount) })
        col.addView(ui.spacer(10))
        col.addView(ui.mutedLabel("Cookies are what keep you logged in. Copy them from a place where the account already works, paste them here once, and this phone is logged in too. Signing in directly in the app also works and needs none of this."))

        section("Easiest: from Muse Switcher on your Mac")
        step(1, "Open Muse Switcher on your Mac. Click the account you want, so it opens and its card expands. Check that it is logged in — you can see its chats.")
        step(2, "On that account's card, click the small cookie icon in the bottom row. When you hover over it, it says “Copy Cookie (Netscape)”. The cookies are now copied — you will not see them yet.")
        step(3, "Get the copy to your phone in a way only you control: paste it into a text file and move that file to your own phone (USB, or your own private storage), then open it and copy everything. Do not send cookies through chats or websites.")
        step(4, "Back here: type a name for the account, tap the “Paste cookies” box, and paste. Long lines of gibberish are normal. Do not edit or shorten them.")
        step(5, "Tap “Import cookies”. The account is added and opened.")
        note("The cookie icon only shows on the account that is currently open, so always click the right account first.")

        section("All accounts at once: the backup file")
        step(1, "In Muse Switcher on your Mac, click the cloud icon at the top (“Encrypted backup & WebDAV sync”).")
        step(2, "Find “Plain cookies backup (JSON)” and click “Export all cookies”. Save the file.")
        step(3, "Move that file to your own phone.")
        step(4, "Back here, tap “Choose a file…” and pick it. Every account in the file is added, and accounts you already have are skipped.")
        note("Do not paste a backup file into the text box — always use “Choose a file…”. The encrypted .musebackup file does not work in this app; you need the plain JSON one, so treat the file like a password and delete it when you are done.")

        section("From a desktop browser")
        step(1, "On your computer, open muse.ai in your browser and log in. Check that your chats load. Make sure it is the account you want.")
        step(2, "Install a cookie exporter extension, for example Cookie Editor. Only get it from your browser's official extension store.")
        step(3, "Keep the muse.ai tab open and in front, then open the extension. Export or copy ALL cookies for this site, as JSON.")
        step(4, "Move the text or file to your own phone, then paste it into the “Paste cookies” box here — or, if it is a .json file, use “Choose a file…”.")
        step(5, "Type a name and tap “Import cookies”.")
        note("Export while you are on muse.ai, not on another site. One browser profile holds one Muse account, so repeat this per account.")

        section("What the paste box accepts")
        bullet("A JSON array — text that starts with [ — like a browser extension export.")
        bullet("Netscape cookies.txt — lines separated by tabs. This is what the Mac app's cookie icon copies.")
        bullet("A raw cookie header, like name=value; name2=value2. This works, but it leaves out details, so JSON or Netscape is better.")

        section("If it still asks you to log in")
        bullet("The cookies were expired or cut off in the middle — copy fresh ones, or just sign in once in this app.")
        bullet("The cookies came from a different account or browser profile. On the Mac, click the right account before the cookie icon.")
        bullet("The import report tells you how many cookies were accepted, expired, or rejected — if the login cookie expired, fresh cookies are the only fix.")
        note("Important: cookies are your login. Anyone who has them can enter your account without a password, so never send them to anyone and never paste them into a website or chat.")

        section("Ringkasan (Bahasa Indonesia)")
        step(1, "Paling gampang dari Muse Switcher di Mac: klik akun yang mau dipindah sampai kartunya terbuka dan pastikan sudah login, lalu klik ikon cookie kecil di kartu itu (“Copy Cookie (Netscape)”). Cookies langsung ter-copy.")
        step(2, "Pindahkan ke HP sendiri lewat cara yang cuma kamu yang pegang — file teks via USB atau penyimpanan pribadi sendiri. Jangan lewat chat atau website.")
        step(3, "Di app ini: isi nama, paste ke kotak “Paste cookies” tanpa diedit, lalu tap “Import cookies”. Teks panjang kayak acak-acakan itu normal.")
        bullet("Semua akun sekaligus: di Mac klik ikon awan di atas, cari “Plain cookies backup (JSON)”, klik “Export all cookies”, pindahkan file .json-nya ke HP, lalu di sini pakai “Choose a file…” — jangan di-paste ke kotak teks.")
        bullet("Dari browser: login dulu di muse.ai, lalu pakai ekstensi cookie exporter (misalnya Cookie Editor) untuk ekspor SEMUA cookie situs itu sebagai JSON, baru paste di sini.")
        bullet("Kalau tetap diminta login, cookies-nya sudah kedaluwarsa atau kepotong — login sekali di app ini, atau copy ulang yang masih segar.")
        note("Penting: cookies itu sama dengan login kamu. Siapa pun yang punya bisa masuk akunmu tanpa password, jadi jangan kirim ke siapa pun dan jangan paste ke website atau chat.")

        val page = ui.column(col)
        page.setPadding(ui.dp(18), ui.dp(18), ui.dp(18), ui.dp(32))
        return ui.scroll(page)
    }

    // ---- Proxy tutorial (iOS text, Android limits stated honestly) ----

    private fun proxyTutorialScreen(): View {
        val col = ui.column()
        fun section(title: String) {
            col.addView(ui.spacer(20)); col.addView(ui.label(title, 17f, ui.text, true)); col.addView(ui.spacer(8))
        }
        fun step(n: Int, s: String) { col.addView(ui.label("$n.  $s", 14f)); col.addView(ui.spacer(8)) }
        fun bullet(s: String) { col.addView(ui.label("\u2022  $s", 14f)); col.addView(ui.spacer(6)) }
        fun note(s: String) {
            col.addView(ui.cardView(ui.label(s, 13f, ui.muted))); col.addView(ui.spacer(8))
        }
        col.addView(header("How to get a proxy") { show(proxyTutorialReturn) })
        col.addView(ui.spacer(10))
        col.addView(ui.mutedLabel(
            "A dedicated proxy is a go-between server for one account: that account's " +
                "traffic leaves through the proxy's address (its IP) instead of your " +
                "phone's, like the account is sitting in another city or country. Give " +
                "each account its own proxy and they no longer share one IP. Accounts " +
                "without a proxy keep using your normal connection."))
        col.addView(ui.spacer(10))
        note("Never use a free proxy for a logged-in account. Whoever runs it can see " +
            "which sites the account connects to and when, a dishonest one can tamper " +
            "with unencrypted traffic or harvest sessions, and free IPs are shared by " +
            "thousands of strangers so they are usually already flagged, slow, or banned.")

        section("Buying one (residential is the usual choice)")
        step(1, "Pick a proxy provider and a plan. For Muse accounts most people buy residential proxies \u2014 addresses that look like normal home internet \u2014 ideally static (the same IP every day) rather than rotating, so the account's location does not jump around.")
        step(2, "Choose the country or city you want the account to appear from, and how many proxies you need \u2014 one per account you want to separate.")
        step(3, "The provider gives you a host, a port, and usually a username and password, often as one line:")
        bullet("http://user:pass@gate.example.com:8080")
        bullet("socks5://user:pass@gate.example.com:1080")
        bullet("gate.example.com:8080:user:pass")
        step(4, "On Android, prefer the HTTP endpoint when the proxy has a username/password: Android's WebView cannot send a SOCKS5 password (a Chromium limit), so a password-protected SOCKS5 proxy will not load here. SOCKS5 without a password (IP whitelist) works, and HTTP with a password works.")
        note("Some providers authenticate by IP whitelist instead of a password: you register your own IP with them and leave username and password empty here. That breaks when your IP changes (mobile data changes it often), so username + password over HTTP is easier on a phone.")

        section("Putting it on an account")
        step(1, "Tap Manage on the dashboard, then Proxy on the account's row. You can also paste a proxy address while adding a new account, so even the first sign-in uses it.")
        step(2, "Paste the whole line from your provider into the paste box and tap \u201cFill the fields from this\u201d. Check the filled host, port, type and username look right.")
        step(3, "Tap \u201cTest connection\u201d. \u201cProxy reachable\u201d with a time in ms means the address and password work. Anything else, fix the fields before saving.")
        step(4, "Make sure the switch at the top is ticked, then Save. The account's card now shows a \u201cDedicated proxy\u201d badge with the endpoint.")
        step(5, "Open the account. Its page reloads once so everything \u2014 sign-in, chats, quota, downloads, group chats \u2014 goes through the proxy from then on. Your login is kept.")
        note("The password is stored encrypted with a key in this phone's keystore. It is not in the cookie backup file, so after moving accounts to another device you type the proxy password there once more.")

        section("The Android limit, honestly")
        bullet("Android applies one proxy to the whole app at a time; there is no per-account-profile proxy like on iPhone or desktop.")
        bullet("This app switches the proxy to the account in use before that account loads or sends, and reloads a page that was loaded under another route \u2014 so switching accounts with different proxies can take a reload.")
        bullet("Group chats still work: members whose proxies differ take their turns one at a time (the rest show Queued) so nobody sends through another account's proxy. Members on the same proxy, or all direct, still run in parallel.")
        bullet("While a group round runs, opening an account on a different route waits until the round finishes.")

        section("If something goes wrong")
        bullet("Test says \u201cProxy unavailable\u201d: the host, port, username or password is wrong, the plan expired, or the provider only allows whitelisted IPs. Copy the line again exactly and check the type matches the port.")
        bullet("The account page will not load at all: the app refuses to fall back to your real IP when the proxy is down, by design. Fix the proxy, or untick its switch to use your normal connection.")
        bullet("SOCKS5 with a password tests OK but the page fails: that is the Android WebView limit above. Switch to the provider's HTTP host/port.")
        bullet("It asks you to sign in again: a new IP can look like a new location, so one fresh sign-in or security check is normal. Avoid switching one account between many IPs.")
        bullet("Everything is slow: pick a proxy city closer to you, or static residential instead of rotating. The test button's ms number compares quickly.")

        section("Ringkasan (Bahasa Indonesia)")
        step(1, "Proxy itu server perantara buat satu akun: trafik akun itu keluar lewat IP proxy, bukan IP HP kamu. Tiap akun bisa punya proxy sendiri, jadi IP-nya nggak campur.")
        step(2, "Beli di provider proxy, biasanya yang residential dan static (IP tetap), pilih negara/kota dan jumlahnya sesuai akun yang mau dipisah.")
        step(3, "Provider ngasih host, port, username, password \u2014 sering dalam satu baris kayak http://user:pass@gate.example.com:8080 atau gate.example.com:8080:user:pass. Di Android pilih endpoint HTTP kalau pakai password; SOCKS5 ber-password nggak bisa dikirim WebView Android.")
        step(4, "Di app: Manage \u2192 Proxy di baris akun, paste baris itu, tap \u201cFill the fields from this\u201d, lalu \u201cTest connection\u201d. Kalau \u201cProxy reachable\u201d, tap Save.")
        step(5, "Buka akunnya, halamannya reload sekali, setelah itu semua trafik akun itu lewat proxy. Login tetap aman.")
        bullet("Jangan pakai proxy gratis buat akun yang sudah login: yang punya proxy bisa lihat kamu connect ke mana, IP-nya dipakai ribuan orang dan biasanya sudah kena flag/banned.")
        bullet("Limit Android: proxy berlaku buat seluruh app, jadi app ini ganti proxy mengikuti akun yang lagi dipakai, dan group chat yang proxynya beda-beda jalan gantian (Queued), bukan barengan \u2014 biar nggak ada akun yang nyasar lewat proxy akun lain.")
        note("Kalau proxy mati, akunnya sengaja tidak bisa load daripada diam-diam pakai IP asli kamu. Perbaiki proxynya, atau matikan switch-nya buat balik ke koneksi biasa.")

        val page = ui.column(col)
        page.setPadding(ui.dp(18), ui.dp(18), ui.dp(18), ui.dp(32))
        return ui.scroll(page)
    }

    // ---- Group chats ----

    private fun groupsScreen(): View {
        val col = ui.column()
        col.addView(header(L("Group chats", "Chat grup", "群聊")) { show(Screen.Dashboard) })
        col.addView(ui.spacer(8))
        col.addView(ui.mutedLabel("One prompt to several accounts, answers side by side. Prompts go into each account's chat that is already open, like the Mac app — a group does not start new muse.ai chats. At most ${GroupEngine.MAX_CONCURRENT} accounts run at once; the rest queue."))
        col.addView(ui.spacer(14))
        col.addView(ui.button(L("+ New group", "+ Grup baru", "+ 新建群聊"), primary = true) {
            if (store.accounts.isEmpty()) toast("Add at least one account first.")
            else show(Screen.GroupSettings(null))
        })
        col.addView(ui.spacer(16))
        val groupChats = store.groups.filter { !it.isTeam }
        if (groupChats.isEmpty()) col.addView(ui.mutedLabel(L("No groups yet.", "Belum ada grup.", "还没有群组。")))
        for (group in groupChats) {
            val inner = ui.column()
            val r = ui.row()
            r.addView(ui.label(group.name.ifEmpty { "Group" }, 17f, ui.text, true), ui.lp(0, weight = 1f))
            r.addView(ui.chip(group.workflowMode.label, false) { show(Screen.Thread(group.id)) })
            inner.addView(r)
            inner.addView(ui.spacer(6))
            val names = group.members.mapNotNull { store.account(it.accountId)?.name }
            inner.addView(ui.mutedLabel(
                "${names.size} member(s)" + if (names.isNotEmpty()) ": " + names.joinToString(", ") else ""))
            inner.addView(ui.mutedLabel("${group.messages.size} message(s)" +
                if (engine.runningGroupId == group.id) " · round running…" else "", 12f))
            col.addView(ui.cardView(inner) { show(Screen.Thread(group.id)) })
            col.addView(ui.spacer(12))
        }
        val page = ui.column(col)
        page.setPadding(ui.dp(18), ui.dp(18), ui.dp(18), ui.dp(32))
        return ui.scroll(page)
    }

    private fun threadScreen(groupId: String): View {
        val group = store.group(groupId) ?: return groupsScreen()
        if (chipGroupId != groupId) {
            chipGroupId = groupId; chipTargets.clear(); chipAuto = false
        }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(ui.bg)
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(ui.card); setPadding(ui.dp(10), ui.dp(8), ui.dp(10), ui.dp(8))
        }
        bar.addView(ui.button("‹") { show(Screen.Groups) }, ui.lp(ui.wrap, end = 8))
        val titles = ui.column()
        titles.addView(ui.label(group.name.ifEmpty { "Group" }, 17f, ui.text, true))
        titles.addView(ui.mutedLabel(
            "${group.workflowMode.label} · ${group.members.count { store.account(it.accountId) != null }} members · max ${GroupEngine.MAX_CONCURRENT} at once", 11f))
        bar.addView(titles, ui.lp(0, weight = 1f))
        bar.addView(ui.button(L("Settings", "Pengaturan", "设置")) { show(Screen.GroupSettings(groupId)) }, ui.lp(ui.wrap))
        col.addView(bar)

        val messages = ui.column()
        messages.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(14))
        threadMessages = messages
        val scroll = ScrollView(this).apply { addView(messages); isFillViewport = true }
        threadScroll = scroll
        col.addView(scroll, LinearLayout.LayoutParams(ui.match, 0, 1f))

        val chips = ui.row()
        threadChips = chips
        val chipScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(ui.dp(12), ui.dp(6), ui.dp(12), ui.dp(2))
            addView(chips)
        }
        col.addView(chipScroll)

        val composer = ui.input("Message…  @all, @name, or @Muse",
            drafts[groupId] ?: "", multiline = true, minLines = 2)
        composer.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                drafts[groupId] = s?.toString() ?: ""
            }
        })
        threadComposer = composer
        val inputRow = ui.row()
        inputRow.setPadding(ui.dp(12), ui.dp(6), ui.dp(12), ui.dp(4))
        inputRow.addView(ui.button("@") { mentionPicker(groupId) }, ui.lp(ui.wrap, end = 8))
        inputRow.addView(composer, ui.lp(0, weight = 1f))
        col.addView(inputRow)

        val actions = ui.row()
        actions.setPadding(ui.dp(12), ui.dp(4), ui.dp(12), ui.dp(14))
        threadActions = actions
        col.addView(actions)

        updateThread(groupId, scrollToBottom = true)
        return col
    }

    private fun updateThread(groupId: String, scrollToBottom: Boolean = false) {
        val group = store.group(groupId) ?: return
        val messages = threadMessages ?: return
        messages.removeAllViews()
        if (group.messages.isEmpty()) {
            messages.addView(ui.mutedLabel(
                "No rounds yet. Write a prompt below. No mention sends to everyone; @name picks members, @Muse picks the account with the healthiest quota."))
        }
        for (m in group.messages) {
            messages.addView(messageView(groupId, m))
            messages.addView(ui.spacer(10))
        }
        // Chips: targets used only when the text names nobody (iOS rule).
        threadChips?.let { chips ->
            chips.removeAllViews()
            chips.addView(ui.chip("@Muse auto", chipAuto) {
                chipAuto = !chipAuto; if (chipAuto) chipTargets.clear(); updateThread(groupId)
            }, ui.lp(ui.wrap, end = 6))
            for (member in group.members) {
                val acc = store.account(member.accountId) ?: continue
                chips.addView(ui.chip(acc.name, acc.id in chipTargets) {
                    if (acc.id in chipTargets) chipTargets.remove(acc.id) else chipTargets.add(acc.id)
                    chipAuto = false; updateThread(groupId)
                }, ui.lp(ui.wrap, end = 6))
            }
        }
        threadActions?.let { actions ->
            actions.removeAllViews()
            if (engine.isRunning) {
                actions.addView(ui.button(L("Cancel round", "Batalkan ronde", "取消回合"), dangerBtn = true) { engine.cancel() },
                    ui.lp(0, weight = 1f))
            } else {
                actions.addView(ui.button(L("Send", "Kirim", "发送"), primary = true) {
                    val text = threadComposer?.text?.toString() ?: ""
                    val refusal = engine.send(groupId, text, chipTargets.toList(), chipAuto)
                    if (refusal != null) alert("Not sent", refusal)
                    else {
                        drafts[groupId] = ""
                        threadComposer?.setText("")
                        updateThread(groupId, scrollToBottom = true)
                    }
                }, ui.lp(0, weight = 1f))
            }
        }
        if (scrollToBottom || engine.isRunning) {
            threadScroll?.post { threadScroll?.fullScroll(View.FOCUS_DOWN) }
        }
    }

    private fun messageView(groupId: String, m: GroupChatMessage): View {
        val inner = ui.column()
        val r = ui.row()
        if (m.isUser) {
            r.addView(ui.label("Me", 14f, ui.accent, true), ui.lp(0, weight = 1f))
        } else {
            r.addView(ui.avatar(m.senderName, m.colorHex ?: "#2462EA", 30))
            var head = "  " + m.senderName
            m.stageLabel?.let { head += " · $it" }
            if (m.autoRouted) head += " · @Muse"
            r.addView(ui.label(head, 14f, ui.text, true), ui.lp(0, weight = 1f))
            val statusColor = when (m.status) {
                GroupChatStatus.DONE -> ui.muted
                GroupChatStatus.FAILED, GroupChatStatus.NEEDS_LOGIN,
                GroupChatStatus.TIMED_OUT -> ui.danger
                else -> ui.accent
            }
            r.addView(ui.label(m.status.label, 12f, statusColor, true))
        }
        inner.addView(r)
        val progress = engine.progressByMessage[m.id]
        if (m.content.isNotEmpty()) {
            inner.addView(ui.spacer(6))
            val group = store.group(groupId)
            val mentionColors = group?.members?.mapNotNull { member ->
                store.account(member.accountId)?.let { it.name to parseColor(it.colorHex) }
            }?.toMap() ?: emptyMap()
            inner.addView(MarkdownView(ui).render(m.content, mentionColors))
        } else if (!m.isUser && !m.status.isTerminal) {
            inner.addView(ui.spacer(6))
            inner.addView(ui.mutedLabel(progress ?: when (m.status) {
                GroupChatStatus.QUEUED -> "Queued — starts when a slot frees up."
                else -> "Working…"
            }, 13f))
        }
        m.error?.let {
            inner.addView(ui.spacer(6))
            inner.addView(ui.label(it, 13f, ui.danger))
        }
        val card = ui.cardView(inner)
        card.setOnLongClickListener { messageMenu(groupId, m); true }
        if (!m.isUser && m.status in listOf(
                GroupChatStatus.FAILED, GroupChatStatus.NEEDS_LOGIN, GroupChatStatus.TIMED_OUT)
        ) {
            val wrapCol = ui.column()
            wrapCol.addView(card)
            wrapCol.addView(ui.spacer(6))
            val r2 = ui.row()
            r2.addView(ui.button(L("Retry", "Coba lagi", "重试")) {
                engine.retry(groupId, m.id)?.let { alert("Not retried", it) }
            }, ui.lp(0, weight = 1f, end = 8))
            r2.addView(ui.button(L("Open account", "Buka akun", "打开账号")) {
                m.accountId?.let { if (store.account(it) != null) show(Screen.Account(it)) }
            }, ui.lp(0, weight = 1f))
            wrapCol.addView(r2)
            return wrapCol
        }
        return card
    }

    private fun messageMenu(groupId: String, m: GroupChatMessage) {
        val options = mutableListOf("Copy text")
        if (!m.isUser && store.account(m.accountId) != null) options.add("Continue in account")
        if (!m.isUser && m.status in listOf(
                GroupChatStatus.FAILED, GroupChatStatus.NEEDS_LOGIN, GroupChatStatus.TIMED_OUT)
        ) options.add("Retry")
        AlertDialog.Builder(this).setTitle(m.senderName.ifEmpty { "Message" })
            .setItems(options.toTypedArray()) { _, which ->
                when (options[which]) {
                    "Copy text" -> {
                        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("Muse Switcher", m.content))
                        toast("Copied.")
                    }
                    "Continue in account" -> m.accountId?.let { show(Screen.Account(it)) }
                    "Retry" -> engine.retry(groupId, m.id)?.let { alert("Not retried", it) }
                }
            }.show()
    }

    private fun mentionPicker(groupId: String) {
        val group = store.group(groupId) ?: return
        val options = mutableListOf("@all — everyone", "@Muse — healthiest quota")
        val tokens = mutableListOf("@all ", "@Muse ")
        for (member in group.members) {
            val acc = store.account(member.accountId) ?: continue
            options.add("@" + acc.name); tokens.add("@" + acc.name + " ")
        }
        AlertDialog.Builder(this).setTitle("Mention")
            .setItems(options.toTypedArray()) { _, which ->
                val composer = threadComposer ?: return@setItems
                val at = composer.selectionStart.coerceAtLeast(0)
                composer.text.insert(at, tokens[which])
                composer.requestFocus()
            }.show()
    }

    // ---- Group settings: members, roles, context, skills, mode ----

    private fun groupSettingsScreen(groupId: String?): View {
        val existing = groupId?.let { store.group(it) }
        val group = existing ?: GroupChatGroup()
        val col = ui.column()
        col.addView(header(if (existing == null) L("New group", "Grup baru", "新建群聊") else L("Group settings", "Pengaturan grup", "群组设置")) {
            if (existing != null) show(Screen.Thread(group.id)) else show(Screen.Groups)
        })
        col.addView(ui.spacer(14))
        val nameInput = ui.input(L("Group name", "Nama grup", "群组名称"), group.name)
        col.addView(nameInput)
        col.addView(ui.spacer(18))
        col.addView(ui.label(L("Workflow", "Workflow", "工作模式"), 16f, ui.text, true))
        col.addView(ui.spacer(6))
        col.addView(ui.mutedLabel("Parallel: everyone answers the same prompt. Review: draft, cross-review, final synthesis. A2A relay: members can hand off to each other by @mention."))
        col.addView(ui.spacer(8))
        var mode = group.workflowMode
        val modeRow = ui.row()
        fun drawModes() {
            modeRow.removeAllViews()
            for (m in GroupWorkflowMode.values().filter { it != GroupWorkflowMode.ROOM }) {
                modeRow.addView(ui.chip(m.label, mode == m) { mode = m; drawModes() },
                    ui.lp(ui.wrap, end = 6))
            }
        }
        drawModes()
        col.addView(modeRow)
        col.addView(ui.spacer(10))
        var hops = group.maxRelayHops
        val hopRow = ui.row()
        fun drawHops() {
            hopRow.removeAllViews()
            hopRow.addView(ui.mutedLabel("A2A hops:  "), ui.lp(ui.wrap))
            for (h in 1..3) {
                hopRow.addView(ui.chip(h.toString(), hops == h) { hops = h; drawHops() },
                    ui.lp(ui.wrap, end = 6))
            }
        }
        drawHops()
        col.addView(hopRow)

        col.addView(ui.spacer(18))
        col.addView(ui.label(L("Members", "Anggota", "成员"), 16f, ui.text, true))
        col.addView(ui.mutedLabel("No upper limit — but every member is a full desktop muse.ai, run in waves of ${GroupEngine.MAX_CONCURRENT}, and every account spends its own quota. Two to five is the sweet spot on a phone.", 12f))
        col.addView(ui.spacer(8))
        val memberBoxes = mutableListOf<Triple<MuseAccount, android.widget.CheckBox, EditText>>()
        for (acc in store.accounts) {
            val member = group.members.firstOrNull { it.accountId == acc.id }
            val box = ui.check(acc.name, member != null)
            val role = ui.input("Role (optional, e.g. skeptical reviewer)", member?.role ?: "")
            col.addView(box)
            col.addView(role)
            col.addView(ui.spacer(8))
            memberBoxes.add(Triple(acc, box, role))
        }

        col.addView(ui.spacer(10))
        col.addView(ui.label(L("Shared context", "Konteks bersama", "共享上下文"), 16f, ui.text, true))
        col.addView(ui.mutedLabel("Sent with a member's first turn (and again when it changes). Up to 8000 characters.", 12f))
        col.addView(ui.spacer(8))
        val contextInput = ui.input("What this group should know…", group.sharedContext,
            multiline = true, minLines = 4)
        col.addView(contextInput)

        col.addView(ui.spacer(18))
        col.addView(ui.label(L("Skills (this group)", "Skill (grup ini)", "Skill（本群）"), 16f, ui.text, true))
        col.addView(ui.mutedLabel("Manual snippets shared with the group, like iOS — there is no skill library on the phone yet.", 12f))
        col.addView(ui.spacer(8))
        val skillsCol = ui.column()
        col.addView(skillsCol)
        fun drawSkills() {
            skillsCol.removeAllViews()
            for (skill in group.skills) {
                val r = ui.row()
                val box = ui.check(skill.name.ifEmpty { "Skill" }, skill.enabled)
                box.setOnCheckedChangeListener { _, checked -> skill.enabled = checked }
                r.addView(box, ui.lp(0, weight = 1f))
                r.addView(ui.button(L("Edit", "Edit", "编辑")) { editSkill(skill) { drawSkills() } }, ui.lp(ui.wrap, end = 6))
                r.addView(ui.button("✕", dangerBtn = true) {
                    group.skills.remove(skill); drawSkills()
                }, ui.lp(ui.wrap))
                skillsCol.addView(r)
                skillsCol.addView(ui.spacer(6))
            }
            if (group.skills.isEmpty()) skillsCol.addView(ui.mutedLabel("No skills yet."))
        }
        drawSkills()
        col.addView(ui.spacer(6))
        col.addView(ui.button(L("+ Add skill", "+ Tambah skill", "+ 添加 Skill")) {
            val skill = GroupSharedSkill()
            editSkill(skill) {
                if (skill.name.isNotEmpty() || skill.content.isNotEmpty()) group.skills.add(skill)
                drawSkills()
            }
        })

        col.addView(ui.spacer(22))
        col.addView(ui.button(if (existing == null) L("Create group", "Buat grup", "创建群聊") else L("Save", "Simpan", "保存"), primary = true) {
            val members = memberBoxes.filter { it.second.isChecked }.map {
                GroupChatMember(it.first.id, it.third.text.toString().trim().ifEmpty { null })
            }
            if (members.isEmpty()) { toast("Pick at least one member."); return@button }
            group.name = nameInput.text.toString().trim().ifEmpty { "Group" }
            group.workflowMode = mode
            group.maxRelayHops = hops.coerceIn(1, 3)
            group.members = members.toMutableList()
            group.sharedContext = contextInput.text.toString().take(8000)
            if (existing == null) store.groups.add(group)
            store.saveGroups()
            engine.invalidateKnowledge(group.id)
            show(Screen.Thread(group.id))
        })

        if (existing != null) {
            col.addView(ui.spacer(22))
            col.addView(ui.button("Add last round summary to shared context") {
                val summary = GroupLogic.summarizeLatestRound(group.messages)
                if (summary == null) toast("No finished round to summarize yet.")
                else {
                    group.sharedContext =
                        (group.sharedContext.trim() + "\n\n" + summary).trim().take(8000)
                    store.saveGroups(); engine.invalidateKnowledge(group.id)
                    toast("Summary added. Members get it on the next round.")
                    show(Screen.GroupSettings(group.id))
                }
            })
            col.addView(ui.spacer(10))
            col.addView(ui.button("New topic (clear messages)") {
                confirm("Clear this group's messages?",
                    "“${group.name}” starts over: its messages here are cleared and every member is re-briefed on the next send. Members, roles and skills stay. Nothing is deleted inside the accounts' own muse.ai chats.",
                    "Clear") {
                    group.messages.clear(); store.saveGroups()
                    engine.invalidateKnowledge(group.id)
                    show(Screen.Thread(group.id))
                }
            })
            col.addView(ui.spacer(10))
            col.addView(ui.button(L("Delete group", "Hapus grup", "删除群聊"), dangerBtn = true) {
                confirm("Delete “${group.name}”?",
                    "The group and its whole message history (${group.messages.size} message(s)), shared context and skills are removed from this phone. The accounts themselves, and the chats inside muse.ai, are untouched. This cannot be undone.",
                    "Delete") {
                    store.groups.remove(group); store.saveGroups()
                    show(Screen.Groups)
                }
            })
        }
        val page = ui.column(col)
        page.setPadding(ui.dp(18), ui.dp(18), ui.dp(18), ui.dp(32))
        return ui.scroll(page)
    }


    // ---- Help: expandable cards, three languages ----

    private val openHelpSections = mutableSetOf<String>()

    private fun helpScreen(): View {
        val col = ui.column()
        col.addView(header(L("Help", "Bantuan", "帮助")) {
            show(Screen.Dashboard)
        })
        col.addView(ui.spacer(8))
        col.addView(ui.mutedLabel(L(
            "Everything in the app, page by page. Open a card to read more.",
            "Semua isi aplikasi, halaman per halaman. Buka card-nya buat membaca lebih lanjut.",
            "应用里的全部功能，按页面逐一说明。打开卡片查看详情。")))
        col.addView(ui.spacer(16))
        for (section in helpSections) {
            val inner = ui.column()
            val open = section.id in openHelpSections
            val headRow = ui.row()
            val texts = ui.column()
            texts.addView(ui.label(section.titleText(), 16f, ui.text, true))
            texts.addView(ui.spacer(2))
            texts.addView(ui.mutedLabel(section.summaryText(), 13f))
            headRow.addView(texts, ui.lp(0, weight = 1f))
            headRow.addView(ui.label(if (open) "▾" else "▸", 18f, ui.muted),
                ui.lp(ui.wrap, start = 10))
            headRow.minimumHeight = ui.dp(44)
            inner.addView(headRow)
            if (open) {
                for (para in section.bodyText()) {
                    inner.addView(ui.spacer(10))
                    inner.addView(ui.label(para, 14f))
                }
                for (bullet in section.bulletText()) {
                    inner.addView(ui.spacer(8))
                    inner.addView(ui.label("•  $bullet", 14f))
                }
            }
            val card = ui.cardView(inner) {
                if (open) openHelpSections.remove(section.id)
                else openHelpSections.add(section.id)
                show(Screen.Help)
            }
            card.contentDescription = section.titleText()
            col.addView(card)
            col.addView(ui.spacer(12))
        }
        val page = ui.column(col)
        page.setPadding(ui.dp(18), ui.dp(18), ui.dp(18), ui.dp(32))
        return ui.scroll(page)
    }

    // ---- Team chat (room + orchestrator + task board) ----

    private fun parseColor(hex: String): Int =
        try { Color.parseColor(hex) } catch (e: Exception) { ui.accent }

    private fun teamMembers(group: GroupChatGroup): List<Pair<String, String>> =
        group.members.mapNotNull { member ->
            val account = store.account(member.accountId) ?: return@mapNotNull null
            member.accountId to (group.profileFor(member.accountId)
                ?.displayName?.trim()?.ifEmpty { null } ?: account.name)
        }

    private fun memberColor(group: GroupChatGroup, accountId: String?): Int {
        val profile = group.profileFor(accountId)
        if (profile != null) return parseColor(profile.colorHex)
        return parseColor(store.account(accountId)?.colorHex ?: "#2563eb")
    }

    private fun memberAvatar(
        group: GroupChatGroup, accountId: String?, name: String, sizeDp: Int = 36
    ): View {
        val profile = group.profileFor(accountId)
        val color = profile?.colorHex
            ?: store.account(accountId)?.colorHex ?: "#2563eb"
        return ui.avatarPhoto(name, color,
            profile?.let { store.avatarFile(it) }, sizeDp)
    }

    private fun teamsScreen(): View {
        val col = ui.column()
        col.addView(header(L("Team chat", "Chat tim", "团队聊天")) {
            show(Screen.Dashboard)
        })
        col.addView(ui.spacer(8))
        col.addView(ui.mutedLabel(L(
            "One shared room per team. Without a mention the orchestrator replies and can brief the team; @name wakes that member, @all wakes everyone. Tasks live on the board.",
            "Satu ruang bersama per tim. Tanpa mention, orkestrator yang balas dan bisa memberi brief ke tim; @nama membangunkan anggota itu, @all membangunkan semua. Tugas ada di papan tugas.",
            "每个团队一个共享房间。不提及时由协调者回复并向团队派活；@名字唤醒该成员，@all 唤醒所有人。任务在任务板上。")))
        col.addView(ui.spacer(14))
        col.addView(ui.button(
            L("+ New team", "+ Tim baru", "+ 新建团队"), primary = true) {
            if (store.accounts.isEmpty()) {
                toast(L("Add at least one account first.",
                    "Tambahkan minimal satu akun dulu.", "请先添加至少一个账号。"))
            } else show(Screen.TeamSettings(null))
        })
        col.addView(ui.spacer(16))
        val teams = store.groups.filter { it.isTeam }
        if (teams.isEmpty()) {
            col.addView(ui.mutedLabel(L(
                "No team yet. Create a team, pick an orchestrator, then coordinate in one room.",
                "Belum ada tim. Buat tim, pilih orkestrator, lalu koordinasi di satu ruang.",
                "还没有团队。创建团队、选一位协调者，然后在一个房间里协调。")))
        }
        for (team in teams) {
            val inner = ui.column()
            val r = ui.row()
            r.addView(ui.label(team.name.ifEmpty { "Team" }, 17f, ui.text, true),
                ui.lp(0, weight = 1f))
            r.addView(ui.badge("Room", true))
            inner.addView(r)
            inner.addView(ui.spacer(6))
            val names = teamMembers(team).map { it.second }
            val orchestrator = teamMembers(team)
                .firstOrNull { it.first == team.orchestratorId }?.second
            inner.addView(ui.mutedLabel(
                "${names.size} " + L("member(s)", "anggota", "位成员") +
                    if (names.isNotEmpty()) ": " + names.joinToString(", ") else ""))
            val open = team.tasks.count {
                it.status != "done" && it.status != "cancelled"
            }
            inner.addView(ui.mutedLabel(
                "${team.messages.size} " + L("message(s)", "pesan", "条消息") +
                    " · $open " + L("open task(s)", "tugas terbuka", "个未完成任务") +
                    (orchestrator?.let {
                        " · " + L("Orchestrator", "Orkestrator", "协调者") + " $it"
                    } ?: "") +
                    if (engine.runningGroupId == team.id)
                        " · " + L("round running…", "ronde jalan…", "回合进行中…")
                    else "", 12f))
            col.addView(ui.cardView(inner) { show(Screen.TeamThread(team.id)) })
            col.addView(ui.spacer(12))
        }
        val page = ui.column(col)
        page.setPadding(ui.dp(18), ui.dp(18), ui.dp(18), ui.dp(32))
        return ui.scroll(page)
    }

    private fun teamThreadScreen(groupId: String): View {
        val group = store.group(groupId) ?: return teamsScreen()
        if (teamPendingGroupId != groupId) {
            // Staged files belong to the room they were picked in;
            // leaving the room discards them and their bytes.
            val oldGroupId = teamPendingGroupId
            if (oldGroupId != null) {
                for (attachment in teamPendingFiles) {
                    try { store.attachmentFile(oldGroupId, attachment).delete() }
                    catch (e: Exception) { }
                }
            }
            teamPendingFiles.clear()
            teamPendingGroupId = groupId
            teamReplyToId = null
            teamReplyGroupId = groupId
        }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(ui.bg)
        }
        // Compact mobile bar: back, title, Tasks, overflow. The desktop
        // collapsing toolbar is not forced onto the phone; the overflow
        // menu is its equivalent (see Help).
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(ui.card); setPadding(ui.dp(10), ui.dp(6), ui.dp(10), ui.dp(6))
        }
        bar.addView(ui.button("‹") { show(Screen.Teams) }, ui.lp(ui.wrap, end = 8))
        val titles = ui.column()
        titles.addView(ui.label(group.name.ifEmpty { "Team" }, 17f, ui.text, true))
        val orchestrator = teamMembers(group)
            .firstOrNull { it.first == group.orchestratorId }?.second
        titles.addView(ui.mutedLabel(
            "Room · ${teamMembers(group).size} " +
                L("members", "anggota", "位成员") +
                (orchestrator?.let { " · @$it" } ?: ""), 11f))
        bar.addView(titles, ui.lp(0, weight = 1f))
        bar.addView(ui.button(L("Tasks", "Tugas", "任务")) {
            show(Screen.TaskBoard(groupId))
        }, ui.lp(ui.wrap, end = 8))
        bar.addView(ui.button("⋯") { teamOverflowMenu(groupId) }, ui.lp(ui.wrap))
        col.addView(bar)

        val pinned = ui.column()
        pinned.setBackgroundColor(ui.card)
        pinned.setPadding(ui.dp(14), ui.dp(4), ui.dp(14), ui.dp(4))
        teamPinnedBar = pinned
        col.addView(pinned)

        val messages = ui.column()
        messages.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12))
        teamMessages = messages
        val scroll = ScrollView(this).apply { addView(messages); isFillViewport = true }
        teamScroll = scroll
        col.addView(scroll, LinearLayout.LayoutParams(ui.match, 0, 1f))

        val mentionBar = ui.column()
        mentionBar.setPadding(ui.dp(12), ui.dp(2), ui.dp(12), ui.dp(2))
        teamMentionBar = mentionBar
        col.addView(mentionBar)

        val replyBar = ui.column()
        replyBar.setPadding(ui.dp(12), ui.dp(2), ui.dp(12), ui.dp(2))
        teamReplyBar = replyBar
        col.addView(replyBar)

        val pendingBar = ui.column()
        pendingBar.setPadding(ui.dp(12), ui.dp(2), ui.dp(12), ui.dp(2))
        teamPendingBar = pendingBar
        col.addView(pendingBar)

        val composer = ui.input(
            L("Message the team…  @ to mention",
                "Pesan ke tim…  @ buat mention", "给团队发消息…  @ 提及成员"),
            drafts[groupId] ?: "", multiline = true, minLines = 2)
        teamComposer = composer
        composer.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                drafts[groupId] = s?.toString() ?: ""
                drawMentionSuggestions(groupId)
            }
        })
        installPasteImage(composer, groupId)
        val inputRow = ui.row()
        inputRow.setPadding(ui.dp(12), ui.dp(6), ui.dp(12), ui.dp(4))
        inputRow.addView(ui.button("＋") { teamAttachMenu(groupId) },
            ui.lp(ui.wrap, end = 8))
        inputRow.addView(ui.button("@") { teamMentionPicker(groupId) },
            ui.lp(ui.wrap, end = 8))
        inputRow.addView(composer, ui.lp(0, weight = 1f))
        col.addView(inputRow)

        val actions = ui.row()
        actions.setPadding(ui.dp(12), ui.dp(4), ui.dp(12), ui.dp(14))
        teamActions = actions
        col.addView(actions)

        updateTeamThread(groupId, scrollToBottom = true)
        return col
    }

    private fun teamOverflowMenu(groupId: String) {
        val group = store.group(groupId) ?: return
        val options = arrayOf(
            L("Manage team", "Kelola tim", "管理团队"),
            L("Task board", "Papan tugas", "任务板"),
            L("Pinned messages", "Pesan disematkan", "置顶消息"),
            L("Clear messages", "Bersihkan pesan", "清空消息"),
            L("Delete team", "Hapus tim", "删除团队")
        )
        AlertDialog.Builder(this)
            .setTitle(group.name.ifEmpty { "Team" })
            .setItems(options) { _, which ->
                when (which) {
                    0 -> show(Screen.TeamSettings(groupId))
                    1 -> show(Screen.TaskBoard(groupId))
                    2 -> pinnedListDialog(groupId)
                    3 -> confirm(
                        L("Clear this team's messages?",
                            "Bersihkan pesan tim ini?", "清空这个团队的消息？"),
                        L("Messages here are cleared and every member is re-briefed on the next send. Members, profiles and tasks stay. Nothing is deleted inside the accounts' own muse.ai chats.",
                            "Pesan di sini dibersihkan dan tiap anggota di-brief ulang pas kirim berikutnya. Anggota, profil, dan tugas tetap. Chat di muse.ai tiap akun tidak dihapus.",
                            "这里的消息会被清空，下次发送时每位成员会重新收到简报。成员、资料和任务保留。各账号 muse.ai 里的聊天不会被删除。"),
                        L("Clear", "Bersihkan", "清空")) {
                        group.messages.clear()
                        store.saveGroups()
                        engine.invalidateKnowledge(groupId)
                        updateTeamThread(groupId, scrollToBottom = true)
                    }
                    4 -> confirm(
                        L("Delete “${group.name}”?",
                            "Hapus “${group.name}”?", "删除“${group.name}”？"),
                        L("The team, its message history, tasks and attachments are removed from this phone. The accounts themselves are untouched. This cannot be undone.",
                            "Tim, riwayat pesan, tugas, dan lampirannya dihapus dari HP ini. Akunnya sendiri tidak disentuh. Ini tidak bisa dibatalkan.",
                            "团队、消息记录、任务和附件会从这台手机删除。账号本身不受影响。此操作无法撤销。"),
                        L("Delete", "Hapus", "删除")) {
                        store.groups.remove(group)
                        store.saveGroups()
                        try { store.attachmentDir(groupId).deleteRecursively() }
                        catch (e: Exception) { }
                        show(Screen.Teams)
                    }
                }
            }.show()
    }

    private fun pinnedListDialog(groupId: String) {
        val group = store.group(groupId) ?: return
        val pinned = group.messages.filter { it.pinned }
        if (pinned.isEmpty()) {
            toast(L("No pinned messages yet.",
                "Belum ada pesan disematkan.", "还没有置顶消息。"))
            return
        }
        val labels = pinned.map { m ->
            val who = if (m.isUser) L("You", "Kamu", "你") else m.senderName
            "$who: " + Markdown.plainText(m.content)
                .replace(Regex("\\s+"), " ").take(80)
        }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(L("Pinned messages", "Pesan disematkan", "置顶消息"))
            .setItems(labels) { _, which ->
                teamMessageMenu(groupId, pinned[which])
            }.show()
    }

    private fun updateTeamThread(groupId: String, scrollToBottom: Boolean = false) {
        val group = store.group(groupId) ?: return
        val messages = teamMessages ?: return
        val scroll = teamScroll
        val nearBottom = scroll == null || run {
            val child = scroll.getChildAt(0)
            child == null || scroll.scrollY + scroll.height >= child.height - ui.dp(160)
        }
        messages.removeAllViews()
        if (group.messages.isEmpty()) {
            val orchestrator = teamMembers(group)
                .firstOrNull { it.first == group.orchestratorId }?.second
                ?: L("the orchestrator", "orkestrator", "协调者")
            messages.addView(ui.mutedLabel(L(
                "Send a message to start. Without a mention, $orchestrator replies and can brief the team. Type @ to mention someone.",
                "Kirim pesan buat mulai. Tanpa mention, $orchestrator yang balas dan bisa memberi brief ke tim. Ketik @ buat mention seseorang.",
                "发一条消息开始。不提及时，$orchestrator 会回复并向团队派活。输入 @ 提及成员。")))
        }
        for (m in group.messages) {
            messages.addView(teamMessageView(group, m))
            messages.addView(ui.spacer(10))
        }
        // Pinned bar: latest pin, tap for the full list.
        teamPinnedBar?.let { bar ->
            bar.removeAllViews()
            val pinned = group.messages.filter { it.pinned }
            if (pinned.isNotEmpty()) {
                val latest = pinned.last()
                val who = if (latest.isUser) L("You", "Kamu", "你")
                else latest.senderName
                val row = ui.row()
                row.addView(ui.label("📌", 13f), ui.lp(ui.wrap, end = 8))
                row.addView(ui.mutedLabel(
                    "$who: " + Markdown.plainText(latest.content)
                        .replace(Regex("\\s+"), " ").take(90) +
                        if (pinned.size > 1) "  (+${pinned.size - 1})" else "",
                    13f), ui.lp(0, weight = 1f))
                row.isClickable = true
                row.setOnClickListener { pinnedListDialog(groupId) }
                bar.addView(row)
            }
        }
        drawTeamReplyBar(groupId)
        drawTeamPendingBar(groupId)
        teamActions?.let { actions ->
            actions.removeAllViews()
            if (engine.isRunning && engine.runningGroupId == groupId) {
                actions.addView(ui.button(
                    L("Cancel round", "Batalkan ronde", "取消回合"),
                    dangerBtn = true) { engine.cancel() },
                    ui.lp(0, weight = 1f))
            } else {
                val send = ui.button(L("Send", "Kirim", "发送"), primary = true) {
                    val text = teamComposer?.text?.toString() ?: ""
                    val refusal = engine.sendTeam(
                        groupId, text, teamReplyToId, teamPendingFiles.toList())
                    if (refusal != null) {
                        alert(L("Not sent", "Tidak terkirim", "未发送"), refusal)
                    } else {
                        drafts[groupId] = ""
                        teamComposer?.setText("")
                        teamReplyToId = null
                        teamPendingFiles.clear()
                        updateTeamThread(groupId, scrollToBottom = true)
                    }
                }
                send.contentDescription = L("Send", "Kirim", "发送")
                actions.addView(send, ui.lp(0, weight = 1f))
            }
        }
        if (scrollToBottom || nearBottom) {
            scroll?.post { scroll.fullScroll(View.FOCUS_DOWN) }
        }
    }

    private fun drawTeamReplyBar(groupId: String) {
        val bar = teamReplyBar ?: return
        bar.removeAllViews()
        val group = store.group(groupId) ?: return
        val reply = group.messages.firstOrNull { it.id == teamReplyToId } ?: return
        val row = ui.row()
        row.background = ui.rounded(ui.card, 12, ui.line)
        row.setPadding(ui.dp(12), ui.dp(6), ui.dp(8), ui.dp(6))
        val who = if (reply.isUser) L("You", "Kamu", "你") else reply.senderName
        val texts = ui.column()
        texts.addView(ui.label(
            L("Replying to $who", "Membalas $who", "回复 $who"),
            13f, ui.text, true))
        texts.addView(ui.mutedLabel(
            Markdown.plainText(reply.content).replace(Regex("\\s+"), " ")
                .take(120).ifEmpty {
                    L("Attachment", "Lampiran", "附件")
                }, 12f))
        row.addView(texts, ui.lp(0, weight = 1f))
        row.addView(ui.button("✕") {
            teamReplyToId = null
            drawTeamReplyBar(groupId)
        }, ui.lp(ui.wrap))
        bar.addView(row)
    }

    private fun drawTeamPendingBar(groupId: String) {
        val bar = teamPendingBar ?: return
        bar.removeAllViews()
        for (attachment in teamPendingFiles.toList()) {
            val row = ui.row()
            row.background = ui.rounded(ui.card, 12, ui.line)
            row.setPadding(ui.dp(12), ui.dp(6), ui.dp(8), ui.dp(6))
            row.addView(ui.label(
                if (attachment.mimeType.startsWith("image/")) "🖼" else "📎",
                14f), ui.lp(ui.wrap, end = 8))
            row.addView(ui.label(
                "${attachment.name} · ${formatSize(attachment.sizeBytes)}",
                13f), ui.lp(0, weight = 1f))
            row.addView(ui.button("✕") {
                teamPendingFiles.remove(attachment)
                try { store.attachmentFile(groupId, attachment).delete() }
                catch (e: Exception) { }
                drawTeamPendingBar(groupId)
            }, ui.lp(ui.wrap))
            bar.addView(row)
            bar.addView(ui.spacer(6))
        }
    }

    private fun formatSize(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "${bytes / 1024} KB"
        else -> String.format(Locale.US, "%.1f MB", bytes / 1048576.0)
    }

    private fun drawMentionSuggestions(groupId: String) {
        val bar = teamMentionBar ?: return
        bar.removeAllViews()
        val composer = teamComposer ?: return
        val group = store.group(groupId) ?: return
        val text = composer.text.toString()
        val cursor = composer.selectionStart.coerceIn(0, text.length)
        val before = text.substring(0, cursor)
        val at = before.lastIndexOf('@')
        if (at < 0) return
        if (at > 0 && (before[at - 1].isLetterOrDigit())) return
        val query = before.substring(at + 1)
        if (query.contains(' ') || query.contains('\n') || query.length > 40) return
        val matches = teamMembers(group)
            .filter { it.second.lowercase().contains(query.lowercase()) }
            .take(6)
        val showAll = "all".startsWith(query.lowercase()) && query.isNotEmpty()
        if (matches.isEmpty() && !showAll) return
        val card = ui.column()
        card.background = ui.rounded(ui.card, 14, ui.line)
        card.setPadding(ui.dp(8), ui.dp(6), ui.dp(8), ui.dp(6))
        if (showAll) {
            card.addView(mentionRow(group, null,
                L("@all — everyone", "@all — semua", "@all — 所有人")) {
                insertMention(composer, at, cursor, "@all ")
            })
        }
        for ((id, name) in matches) {
            val role = group.profileFor(id)?.role?.ifEmpty { null }
                ?: L("Team member", "Anggota tim", "团队成员")
            card.addView(mentionRow(group, id, "@$name · $role") {
                insertMention(composer, at, cursor, "@$name ")
            })
        }
        bar.addView(card)
    }

    private fun mentionRow(
        group: GroupChatGroup, accountId: String?, label: String,
        onClick: () -> Unit
    ): View {
        val row = ui.row()
        row.setPadding(ui.dp(8), ui.dp(4), ui.dp(8), ui.dp(4))
        row.minimumHeight = ui.dp(44)
        if (accountId != null) {
            val name = teamMembers(group).firstOrNull { it.first == accountId }
                ?.second ?: label
            row.addView(memberAvatar(group, accountId, name, 28),
                ui.lp(ui.wrap, end = 10))
            row.addView(ui.label(label, 14f, memberColor(group, accountId), true),
                ui.lp(0, weight = 1f))
        } else {
            row.addView(ui.label(label, 14f, ui.text, true), ui.lp(0, weight = 1f))
        }
        row.isClickable = true
        row.setOnClickListener { onClick() }
        return row
    }

    private fun insertMention(
        composer: EditText, start: Int, end: Int, token: String
    ) {
        composer.text.replace(start, end, token)
        composer.setSelection(start + token.length)
        composer.requestFocus()
    }

    private fun teamMentionPicker(groupId: String) {
        val group = store.group(groupId) ?: return
        val members = teamMembers(group)
        val options = mutableListOf(
            L("@all — everyone", "@all — semua", "@all — 所有人"))
        val tokens = mutableListOf("@all ")
        for ((_, name) in members) {
            options.add("@$name"); tokens.add("@$name ")
        }
        AlertDialog.Builder(this)
            .setTitle(L("Mention", "Mention", "提及"))
            .setItems(options.toTypedArray()) { _, which ->
                val composer = teamComposer ?: return@setItems
                val at = composer.selectionStart.coerceAtLeast(0)
                composer.text.insert(at, tokens[which])
                composer.requestFocus()
            }.show()
    }

    private fun teamAttachMenu(groupId: String) {
        val options = arrayOf(
            L("Attach files", "Lampirkan file", "添加附件"),
            L("Paste image from clipboard", "Tempel gambar dari clipboard",
                "从剪贴板粘贴图片")
        )
        AlertDialog.Builder(this)
            .setTitle(L("Attach", "Lampiran", "附件"))
            .setItems(options) { _, which ->
                when (which) {
                    0 -> pickTeamFiles(groupId)
                    1 -> pasteClipboardImage(groupId)
                }
            }.show()
    }

    private fun pickTeamFiles(groupId: String) {
        teamPendingGroupId = groupId
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        try {
            startActivityForResult(intent, REQ_TEAM_FILE)
        } catch (e: Exception) {
            toast(L("No file picker found on this device.",
                "Tidak ada pemilih file di perangkat ini.",
                "此设备上没有文件选择器。"))
        }
    }

    /** Desktop limits: 10 files, 20 MB each, 50 MB total. */
    private fun stageTeamAttachment(groupId: String, uri: Uri): Boolean {
        if (teamPendingFiles.size >= 10) {
            toast(L("Attach at most 10 files at once.",
                "Lampirkan maksimal 10 file sekali kirim.",
                "一次最多添加 10 个附件。"))
            return false
        }
        val mime = contentResolver.getType(uri) ?: "application/octet-stream"
        var name = "attachment"
        try {
            contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) {
                    cursor.getString(idx)?.let { name = it }
                }
            }
        } catch (e: Exception) { }
        val safeName = name.map { c ->
            if (c in "/\\:*?\"<>|") '_' else c
        }.joinToString("").take(140).ifEmpty { "attachment" }
        val id = newId()
        val fileName = "$id-$safeName"
        val target = java.io.File(store.attachmentDir(groupId), fileName)
        val size = try {
            contentResolver.openInputStream(uri)?.use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            } ?: return false
            target.length()
        } catch (e: Exception) {
            toast(L("That file could not be read.",
                "File itu tidak bisa dibaca.", "无法读取该文件。"))
            return false
        }
        if (size > 20 * 1024 * 1024) {
            target.delete()
            toast(L("$safeName is larger than 20 MB.",
                "$safeName lebih besar dari 20 MB.", "$safeName 超过 20 MB。"))
            return false
        }
        val total = teamPendingFiles.sumOf { it.sizeBytes } + size
        if (total > 50 * 1024 * 1024) {
            target.delete()
            toast(L("Attachments are larger than 50 MB in total.",
                "Total lampiran lebih besar dari 50 MB.",
                "附件总大小超过 50 MB。"))
            return false
        }
        teamPendingFiles.add(TeamAttachment(
            id = id, name = safeName, mimeType = mime,
            sizeBytes = size, fileName = fileName))
        return true
    }

    private fun pasteClipboardImage(groupId: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = cm.primaryClip
        val uri = if (clip != null && clip.itemCount > 0) {
            clip.getItemAt(0).uri
        } else null
        if (uri == null) {
            toast(L("No image in the clipboard. Copy an image first, or attach a file.",
                "Tidak ada gambar di clipboard. Salin gambar dulu, atau lampirkan file.",
                "剪贴板里没有图片。请先复制图片，或添加附件。"))
            return
        }
        if (stageTeamAttachment(groupId, uri)) updateTeamThread(groupId)
    }

    /** Rich-content paste (keyboard image paste) on Android 12+. */
    private fun installPasteImage(composer: EditText, groupId: String) {
        if (Build.VERSION.SDK_INT < 31) return
        composer.setOnReceiveContentListener(arrayOf("image/*")) { _, payload ->
            val clip = payload.clip
            var handled = false
            for (i in 0 until clip.itemCount) {
                val uri = clip.getItemAt(i).uri ?: continue
                if (stageTeamAttachment(groupId, uri)) handled = true
            }
            if (handled) {
                updateTeamThread(groupId)
                null
            } else payload
        }
    }

    private fun saveAvatarPhoto(profile: TeamMemberProfile, uri: Uri) {
        try {
            val input = contentResolver.openInputStream(uri) ?: return
            val bitmap = input.use {
                android.graphics.BitmapFactory.decodeStream(it)
            } ?: run {
                toast(L("That image could not be read.",
                    "Gambar itu tidak bisa dibaca.", "无法读取该图片。"))
                return
            }
            val maxSide = 512
            val scale = minOf(1f, maxSide.toFloat() /
                maxOf(bitmap.width, bitmap.height))
            val scaled = if (scale < 1f) {
                android.graphics.Bitmap.createScaledBitmap(
                    bitmap,
                    (bitmap.width * scale).toInt().coerceAtLeast(1),
                    (bitmap.height * scale).toInt().coerceAtLeast(1), true)
            } else bitmap
            val fileName = "${profile.accountId}.jpg"
            val target = java.io.File(store.avatarDir(), fileName)
            target.outputStream().use { out ->
                scaled.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, out)
            }
            profile.avatarFile = fileName
        } catch (e: Exception) {
            toast(L("That image could not be saved.",
                "Gambar itu tidak bisa disimpan.", "无法保存该图片。"))
        }
    }

    private fun teamMessageView(group: GroupChatGroup, m: GroupChatMessage): View {
        val isUser = m.isUser
        val color = if (isUser) ui.accent else memberColor(group, m.accountId)
        val outer = ui.column()
        outer.gravity = if (isUser) Gravity.END else Gravity.START

        val row = ui.row()
        row.gravity = Gravity.TOP
        if (!isUser) {
            row.addView(memberAvatar(group, m.accountId, m.senderName, 36),
                ui.lp(ui.wrap, end = 10))
        }
        val bubbleCol = ui.column()
        // Head: name bold in the member color, role, orchestrator badge.
        val head = ui.row()
        val displayName = if (isUser) L("You", "Kamu", "你") else m.senderName
        head.addView(ui.label(displayName, 14f, color, true))
        val profile = group.profileFor(m.accountId)
        if (!isUser && !profile?.role.isNullOrBlank()) {
            head.addView(ui.badge(profile!!.role, false), ui.lp(ui.wrap, start = 8))
        }
        if (!isUser && group.orchestratorId == m.accountId) {
            head.addView(ui.badge(
                L("Orchestrator", "Orkestrator", "协调者"), true),
                ui.lp(ui.wrap, start = 8))
        }
        if (m.pinned) {
            head.addView(ui.label("📌", 12f), ui.lp(ui.wrap, start = 8))
        }
        val time = SimpleDateFormat("HH:mm", Locale.getDefault())
            .format(Date(m.date))
        head.addView(ui.mutedLabel(
            "  $time" + if (m.editedAt != null)
                " · " + L("edited", "diedit", "已编辑") else "", 11f))
        if (!isUser && m.status != GroupChatStatus.DONE) {
            val statusColor = when (m.status) {
                GroupChatStatus.FAILED, GroupChatStatus.NEEDS_LOGIN,
                GroupChatStatus.TIMED_OUT -> ui.danger
                else -> ui.accent
            }
            head.addView(ui.label("  " + statusLabel(m.status), 11f,
                statusColor, true))
        }
        bubbleCol.addView(head)
        bubbleCol.addView(ui.spacer(4))

        val bubble = ui.column()
        val tint = Color.argb(if (ui.dark) 46 else 30,
            Color.red(color), Color.green(color), Color.blue(color))
        bubble.background = ui.rounded(
            if (isUser) ui.accent else tint, 16,
            if (isUser) null else color)
        bubble.setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(10))

        // Reply quote.
        val reply = m.replyToId?.let { id ->
            group.messages.firstOrNull { it.id == id && it.id != m.id }
        }
        if (reply != null) {
            val quote = ui.column()
            quote.background = ui.rounded(
                if (isUser) Color.argb(40, 255, 255, 255) else ui.card, 10)
            quote.setPadding(ui.dp(10), ui.dp(6), ui.dp(10), ui.dp(6))
            val who = if (reply.isUser) L("You", "Kamu", "你") else reply.senderName
            quote.addView(ui.label(who, 12f,
                if (isUser) Color.WHITE else memberColor(group, reply.accountId),
                true))
            quote.addView(ui.label(
                Markdown.plainText(reply.content)
                    .replace(Regex("\\s+"), " ").take(180)
                    .ifEmpty { L("Attachment", "Lampiran", "附件") },
                12f, if (isUser) Color.WHITE else ui.muted))
            bubble.addView(quote)
            bubble.addView(ui.spacer(8))
        }

        val mentionColors = teamMembers(group).associate { (id, name) ->
            name to memberColor(group, id)
        }
        val progress = engine.progressByMessage[m.id]
        when {
            m.content.isNotEmpty() -> bubble.addView(
                MarkdownView(ui).render(m.content, mentionColors,
                    if (isUser) Color.WHITE else ui.text,
                    linkColor = if (isUser) Color.WHITE else ui.accent))
            !isUser && !m.status.isTerminal -> bubble.addView(ui.label(
                progress ?: when (m.status) {
                    GroupChatStatus.QUEUED -> L(
                        "Queued — starts when a slot frees up.",
                        "Antre — mulai pas ada slot kosong.",
                        "排队中 — 有空位时开始。")
                    else -> L("Working…", "Lagi kerja…", "工作中…")
                }, 13f, ui.muted))
        }
        for (attachment in m.attachments) {
            bubble.addView(ui.spacer(8))
            bubble.addView(attachmentView(group, attachment, isUser))
        }
        m.error?.let {
            bubble.addView(ui.spacer(6))
            bubble.addView(ui.label(it, 13f,
                if (isUser) Color.WHITE else ui.danger))
        }
        bubbleCol.addView(bubble)

        // Reactions row.
        if (m.reactions.isNotEmpty()) {
            bubbleCol.addView(ui.spacer(6))
            val reactionsRow = ui.row()
            val grouped = m.reactions.groupBy { it.emoji }
            for ((emoji, list) in grouped) {
                val mine = list.any { it.actorId == null }
                val chip = ui.chip(
                    if (list.size > 1) "$emoji ${list.size}" else emoji, mine) {
                    if (TeamLogic.toggleUserReaction(
                            group, m.id, emoji, System.currentTimeMillis())) {
                        store.saveGroups()
                        updateTeamThread(group.id)
                    }
                }
                chip.contentDescription = list.joinToString(", ") { it.actorName }
                reactionsRow.addView(chip, ui.lp(ui.wrap, end = 6))
            }
            bubbleCol.addView(reactionsRow)
        }

        // Actions: agent Reply / React / More-copy; user Reply / Copy /
        // More-delete (desktop order), all 44dp targets.
        bubbleCol.addView(ui.spacer(4))
        val actions = ui.row()
        actions.addView(ui.button(L("Reply", "Balas", "回复")) {
            teamReplyToId = m.id
            teamReplyGroupId = group.id
            drawTeamReplyBar(group.id)
            teamComposer?.requestFocus()
        }, ui.lp(ui.wrap, end = 8))
        if (isUser) {
            actions.addView(ui.button(L("Copy", "Salin", "复制")) {
                copyText(m.content)
            }, ui.lp(ui.wrap, end = 8))
        } else {
            actions.addView(ui.button(L("React", "Reaksi", "回应")) {
                reactionPicker(group, m)
            }, ui.lp(ui.wrap, end = 8))
        }
        actions.addView(ui.button("⋯") { teamMessageMenu(group.id, m) },
            ui.lp(ui.wrap))
        if (!isUser && m.status in listOf(
                GroupChatStatus.FAILED, GroupChatStatus.NEEDS_LOGIN,
                GroupChatStatus.TIMED_OUT)) {
            actions.addView(ui.button(L("Retry", "Coba lagi", "重试")) {
                engine.retry(group.id, m.id)?.let {
                    alert(L("Not retried", "Tidak dicoba lagi", "未重试"), it)
                }
            }, ui.lp(ui.wrap, start = 8))
        }
        bubbleCol.addView(actions)

        row.addView(bubbleCol, ui.lp(0, weight = 1f))
        outer.addView(row)
        outer.setOnLongClickListener { teamMessageMenu(group.id, m); true }
        return outer
    }

    private fun statusLabel(status: GroupChatStatus): String = when (status) {
        GroupChatStatus.QUEUED -> L("Queued", "Antre", "排队中")
        GroupChatStatus.PREPARING -> L("Preparing", "Menyiapkan", "准备中")
        GroupChatStatus.SENDING -> L("Sending", "Mengirim", "发送中")
        GroupChatStatus.WAITING -> L("Waiting for reply", "Nunggu balasan", "等待回复")
        GroupChatStatus.DONE -> L("Done", "Selesai", "已完成")
        GroupChatStatus.FAILED -> L("Failed", "Gagal", "失败")
        GroupChatStatus.NEEDS_LOGIN -> L("Needs sign-in", "Perlu masuk", "需要登录")
        GroupChatStatus.TIMED_OUT -> L("Timed out", "Kedaluwarsa", "超时")
        GroupChatStatus.CANCELLED -> L("Cancelled", "Batal", "已取消")
    }

    private fun attachmentView(
        group: GroupChatGroup, attachment: TeamAttachment, isUser: Boolean
    ): View {
        val file = store.attachmentFile(group.id, attachment)
        if (attachment.mimeType.startsWith("image/") && file.exists()) {
            val bitmap = try {
                android.graphics.BitmapFactory.decodeFile(file.absolutePath)
            } catch (e: Exception) { null }
            if (bitmap != null) {
                val col = ui.column()
                val image = android.widget.ImageView(this).apply {
                    setImageBitmap(bitmap)
                    adjustViewBounds = true
                    maxHeight = ui.dp(260)
                    scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
                    contentDescription = attachment.name
                }
                col.addView(image)
                col.addView(ui.spacer(4))
                col.addView(ui.label(attachment.name, 12f,
                    if (isUser) Color.WHITE else ui.muted))
                return col
            }
        }
        val row = ui.row()
        row.addView(ui.label("📎", 14f), ui.lp(ui.wrap, end = 8))
        val texts = ui.column()
        texts.addView(ui.label(attachment.name, 13f,
            if (isUser) Color.WHITE else ui.text, true))
        texts.addView(ui.label(formatSize(attachment.sizeBytes), 11f,
            if (isUser) Color.WHITE else ui.muted))
        row.addView(texts)
        return row
    }

    private fun copyText(text: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Muse Switcher", text))
        toast(L("Copied.", "Tersalin.", "已复制。"))
    }

    private fun reactionPicker(group: GroupChatGroup, m: GroupChatMessage) {
        val emojis = arrayOf("👍", "❤️", "😂", "🎉", "👀", "✅", "🙏", "🔥")
        AlertDialog.Builder(this)
            .setTitle(L("React", "Reaksi", "回应"))
            .setItems(emojis) { _, which ->
                if (TeamLogic.toggleUserReaction(
                        group, m.id, emojis[which], System.currentTimeMillis())) {
                    store.saveGroups()
                    updateTeamThread(group.id)
                }
            }.show()
    }

    private fun teamMessageMenu(groupId: String, m: GroupChatMessage) {
        val group = store.group(groupId) ?: return
        val options = mutableListOf<String>()
        options.add(L("Reply", "Balas", "回复"))
        if (!m.isUser) options.add(L("React", "Reaksi", "回应"))
        options.add(L("Copy", "Salin", "复制"))
        options.add(if (m.pinned)
            L("Unpin", "Lepas sematan", "取消置顶")
        else L("Pin", "Sematkan", "置顶"))
        if (m.isUser) {
            options.add(L("Edit", "Edit", "编辑"))
            options.add(L("Delete", "Hapus", "删除"))
        } else {
            if (store.account(m.accountId) != null) {
                options.add(L("Continue in account", "Lanjut di akun", "在账号中继续"))
            }
            if (m.status in listOf(GroupChatStatus.FAILED,
                    GroupChatStatus.NEEDS_LOGIN, GroupChatStatus.TIMED_OUT)) {
                options.add(L("Retry", "Coba lagi", "重试"))
            }
        }
        val title = if (m.isUser) L("You", "Kamu", "你") else m.senderName
        AlertDialog.Builder(this).setTitle(title)
            .setItems(options.toTypedArray()) { _, which ->
                when (options[which]) {
                    L("Reply", "Balas", "回复") -> {
                        teamReplyToId = m.id
                        teamReplyGroupId = groupId
                        drawTeamReplyBar(groupId)
                        teamComposer?.requestFocus()
                    }
                    L("React", "Reaksi", "回应") -> reactionPicker(group, m)
                    L("Copy", "Salin", "复制") -> copyText(m.content)
                    L("Pin", "Sematkan", "置顶"),
                    L("Unpin", "Lepas sematan", "取消置顶") -> {
                        m.pinned = !m.pinned
                        store.saveGroups()
                        updateTeamThread(groupId)
                    }
                    L("Edit", "Edit", "编辑") -> editTeamMessage(group, m)
                    L("Delete", "Hapus", "删除") -> confirm(
                        L("Delete this message?", "Hapus pesan ini?", "删除这条消息？"),
                        L("Only your own messages can be deleted. Attachments on it are removed too.",
                            "Hanya pesan kamu sendiri yang bisa dihapus. Lampirannya ikut terhapus.",
                            "只能删除你自己的消息。附件也会一并删除。"),
                        L("Delete", "Hapus", "删除")) {
                        for (attachment in m.attachments) {
                            try {
                                store.attachmentFile(groupId, attachment).delete()
                            } catch (e: Exception) { }
                        }
                        group.messages.remove(m)
                        if (teamReplyToId == m.id) teamReplyToId = null
                        store.saveGroups()
                        updateTeamThread(groupId)
                    }
                    L("Continue in account", "Lanjut di akun", "在账号中继续") ->
                        m.accountId?.let { show(Screen.Account(it)) }
                    L("Retry", "Coba lagi", "重试") ->
                        engine.retry(groupId, m.id)?.let {
                            alert(L("Not retried", "Tidak dicoba lagi", "未重试"), it)
                        }
                }
            }.show()
    }

    private fun editTeamMessage(group: GroupChatGroup, m: GroupChatMessage) {
        val input = ui.input(
            L("Message", "Pesan", "消息"), m.content,
            multiline = true, minLines = 3)
        val box = ui.column(input)
        box.setPadding(ui.dp(20), ui.dp(12), ui.dp(20), ui.dp(4))
        AlertDialog.Builder(this)
            .setTitle(L("Edit message", "Edit pesan", "编辑消息"))
            .setView(box)
            .setNegativeButton(L("Cancel", "Batal", "取消"), null)
            .setPositiveButton(L("Save", "Simpan", "保存")) { _, _ ->
                val text = input.text.toString().trim()
                if (text.isEmpty() && m.attachments.isEmpty()) {
                    toast(L("Write a message first.",
                        "Tulis pesan dulu.", "请先写消息。"))
                } else {
                    m.content = text
                    m.editedAt = System.currentTimeMillis()
                    store.saveGroups()
                    updateTeamThread(group.id)
                }
            }.show()
    }

    // ---- Manage team: members, profiles, orchestrator ----

    private fun teamSettingsScreen(groupId: String?): View {
        val existing = groupId?.let { store.group(it) }
        val group = existing ?: GroupChatGroup(
            workflowMode = GroupWorkflowMode.ROOM, maxRelayHops = 8)
        val col = ui.column()
        col.addView(header(
            if (existing == null) L("New team", "Tim baru", "新建团队")
            else L("Manage team", "Kelola tim", "管理团队")) {
            if (existing != null) show(Screen.TeamThread(group.id))
            else show(Screen.Teams)
        })
        col.addView(ui.spacer(14))
        val nameInput = ui.input(
            L("Team name", "Nama tim", "团队名称"), group.name)
        col.addView(nameInput)
        col.addView(ui.spacer(18))
        col.addView(ui.label(
            L("Members", "Anggota", "成员"), 16f, ui.text, true))
        col.addView(ui.mutedLabel(L(
            "Pick the accounts in this room. Each member gets a display name, role, description and color; the orchestrator coordinates the room.",
            "Pilih akun di ruang ini. Tiap anggota punya nama tampilan, peran, deskripsi, dan warna; orkestrator mengoordinasikan ruangnya.",
            "选择这个房间里的账号。每位成员都有显示名、角色、描述和颜色；协调者负责统筹房间。"), 12f))
        col.addView(ui.spacer(8))

        class MemberForm(
            val account: MuseAccount,
            val box: android.widget.CheckBox,
            val profile: TeamMemberProfile,
            val nameField: EditText,
            val roleField: EditText,
            val descField: EditText,
            var color: String
        )
        val forms = mutableListOf<MemberForm>()
        var orchestratorId = group.orchestratorId
        val orchestratorRow = ui.row()
        fun drawOrchestrator() {
            orchestratorRow.removeAllViews()
            for (form in forms.filter { it.box.isChecked }) {
                val label = form.nameField.text.toString().trim()
                    .ifEmpty { form.account.name }
                orchestratorRow.addView(
                    ui.chip(label, orchestratorId == form.account.id) {
                        orchestratorId = form.account.id
                        drawOrchestrator()
                    }, ui.lp(ui.wrap, end = 6))
            }
            if (orchestratorRow.childCount == 0) {
                orchestratorRow.addView(ui.mutedLabel(L(
                    "Pick a member first.", "Pilih anggota dulu.", "请先选择成员。")))
            }
        }

        store.accounts.forEachIndexed { index, account ->
            val member = group.members.firstOrNull { it.accountId == account.id }
            val profile = group.profileFor(account.id)?.copy()
                ?: TeamMemberProfile(
                    accountId = account.id,
                    displayName = account.name,
                    role = member?.role ?: "",
                    colorHex = TeamLogic.teamColors[
                        index % TeamLogic.teamColors.size])
            val card = ui.column()
            val box = ui.check(account.name, member != null)
            card.addView(box)
            val nameField = ui.input(
                L("Display name", "Nama tampilan", "显示名"), profile.displayName)
            val roleField = ui.input(
                L("Role (e.g. Frontend / UI-UX)", "Peran (mis. Frontend / UI-UX)",
                    "角色（例如 前端 / UI-UX）"), profile.role)
            val descField = ui.input(
                L("Description (what they own)", "Deskripsi (tanggung jawabnya)",
                    "描述（负责什么）"), profile.description,
                multiline = true, minLines = 2)
            card.addView(nameField); card.addView(ui.spacer(8))
            card.addView(roleField); card.addView(ui.spacer(8))
            card.addView(descField); card.addView(ui.spacer(10))

            val form = MemberForm(account, box, profile,
                nameField, roleField, descField, profile.colorHex)
            forms.add(form)

            val colorRow = ui.row()
            colorRow.addView(ui.mutedLabel(
                L("Color", "Warna", "颜色") + "  "), ui.lp(ui.wrap))
            val swatches = ui.row()
            fun drawSwatches() {
                swatches.removeAllViews()
                for (hex in TeamLogic.teamColors) {
                    val swatch = TextView(this).apply {
                        text = if (form.color == hex) "✓" else ""
                        gravity = Gravity.CENTER
                        setTextColor(Color.WHITE)
                        textSize = 14f
                        background = GradientDrawable().apply {
                            shape = GradientDrawable.OVAL
                            setColor(parseColor(hex))
                        }
                        layoutParams = LinearLayout.LayoutParams(ui.dp(44), ui.dp(44))
                        contentDescription = hex
                        isClickable = true
                        setOnClickListener { form.color = hex; drawSwatches() }
                    }
                    swatches.addView(swatch, ui.lp(ui.wrap, end = 6))
                }
            }
            drawSwatches()
            colorRow.addView(HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                addView(swatches)
            }, ui.lp(0, weight = 1f))
            card.addView(colorRow)
            card.addView(ui.spacer(10))

            val photoRow = ui.row()
            val photoSlot = ui.row()
            fun drawPhoto() {
                photoSlot.removeAllViews()
                photoSlot.addView(ui.avatarPhoto(
                    nameField.text.toString().ifEmpty { account.name },
                    form.color, store.avatarFile(profile), 44))
            }
            drawPhoto()
            photoRow.addView(photoSlot, ui.lp(ui.wrap, end = 12))
            photoRow.addView(ui.button(
                L("Photo", "Foto", "照片")) {
                pendingAvatarProfile = profile
                pendingAvatarGroupId = group.id
                avatarRefresh = { drawPhoto() }
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "image/*"
                }
                try {
                    startActivityForResult(intent, REQ_TEAM_AVATAR)
                } catch (e: Exception) {
                    toast(L("No photo picker found on this device.",
                        "Tidak ada pemilih foto di perangkat ini.",
                        "此设备上没有照片选择器。"))
                }
            }, ui.lp(ui.wrap, end = 8))
            if (profile.avatarFile != null) {
                photoRow.addView(ui.button(
                    L("Remove photo", "Hapus foto", "移除照片"),
                    dangerBtn = true) {
                    profile.avatarFile = null
                    drawPhoto()
                }, ui.lp(ui.wrap))
            }
            card.addView(photoRow)

            box.setOnCheckedChangeListener { _, _ -> drawOrchestrator() }
            col.addView(ui.cardView(card))
            col.addView(ui.spacer(12))
        }

        col.addView(ui.spacer(6))
        col.addView(ui.label(
            L("Orchestrator", "Orkestrator", "协调者"), 16f, ui.text, true))
        col.addView(ui.mutedLabel(L(
            "Replies when nobody is mentioned, briefs the team, and owns the task board.",
            "Balas pas tidak ada yang di-mention, memberi brief ke tim, dan memegang papan tugas.",
            "无人被提及时由协调者回复、向团队派活，并负责任务板。"), 12f))
        col.addView(ui.spacer(8))
        col.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(orchestratorRow)
        })
        drawOrchestrator()

        col.addView(ui.spacer(22))
        col.addView(ui.button(
            if (existing == null) L("Create team", "Buat tim", "创建团队")
            else L("Save", "Simpan", "保存"), primary = true) {
            val picked = forms.filter { it.box.isChecked }
            if (picked.isEmpty()) {
                toast(L("Pick at least one member.",
                    "Pilih minimal satu anggota.", "请至少选择一位成员。"))
                return@button
            }
            group.name = nameInput.text.toString().trim().ifEmpty { "Team" }
            group.workflowMode = GroupWorkflowMode.ROOM
            group.maxRelayHops = 8
            group.members = picked.map {
                GroupChatMember(it.account.id,
                    it.roleField.text.toString().trim().ifEmpty { null })
            }.toMutableList()
            group.profiles = picked.map { form ->
                val profile = form.profile
                profile.displayName = form.nameField.text.toString()
                profile.role = form.roleField.text.toString()
                profile.description = form.descField.text.toString()
                profile.colorHex = form.color
                TeamLogic.cleanProfile(profile, form.account.name)
                profile
            }.toMutableList()
            group.orchestratorId = picked
                .firstOrNull { it.account.id == orchestratorId }?.account?.id
                ?: picked.first().account.id
            if (existing == null) store.groups.add(0, group)
            store.saveGroups()
            engine.invalidateKnowledge(group.id)
            show(Screen.TeamThread(group.id))
        })

        val page = ui.column(col)
        page.setPadding(ui.dp(18), ui.dp(18), ui.dp(18), ui.dp(32))
        return ui.scroll(page)
    }

    // ---- Task board ----

    private fun taskStatusLabel(status: String): String = when (status) {
        "backlog" -> L("Backlog", "Antrean", "待办")
        "in_progress" -> L("In progress", "Jalan", "进行中")
        "waiting_user" -> L("Waiting for you", "Nunggu kamu", "等待你")
        "review" -> L("In review", "Diperiksa", "待检查")
        "done" -> L("Done", "Selesai", "已完成")
        "cancelled" -> L("Cancelled", "Batal", "已取消")
        else -> status
    }

    private fun taskPriorityLabel(priority: String): String = when (priority) {
        "high" -> L("High", "Tinggi", "高")
        "low" -> L("Low", "Rendah", "低")
        else -> L("Normal", "Normal", "普通")
    }

    private fun taskBoardScreen(groupId: String): View {
        val group = store.group(groupId) ?: return teamsScreen()
        val col = ui.column()
        val head = ui.row()
        head.addView(ui.button("‹") { show(Screen.TeamThread(groupId)) },
            ui.lp(ui.wrap, end = 8))
        head.addView(ui.title(
            "${group.name} · " + L("Tasks", "Tugas", "任务"), 20f),
            ui.lp(0, weight = 1f))
        head.addView(ui.button(L("+ New task", "+ Tugas baru", "+ 新任务"),
            primary = true) { taskFormDialog(group, null) }, ui.lp(ui.wrap))
        col.addView(head)
        col.addView(ui.spacer(10))
        val open = group.tasks.count {
            it.status != "done" && it.status != "cancelled"
        }
        col.addView(ui.mutedLabel(
            "$open " + L("open task(s). The orchestrator keeps this board current; you can also edit it by hand.",
                "tugas terbuka. Orkestrator menjaga papan ini tetap mutakhir; kamu juga bisa mengeditnya manual.",
                "个未完成任务。协调者会保持任务板更新；你也可以手动编辑。")))
        col.addView(ui.spacer(12))

        val filterRow = ui.row()
        val filters = listOf("all") + TeamLogic.taskStatuses
        for (filter in filters) {
            val label = if (filter == "all") L("All", "Semua", "全部")
            else taskStatusLabel(filter)
            val count = if (filter == "all") group.tasks.size
            else group.tasks.count { it.status == filter }
            filterRow.addView(ui.chip("$label $count", taskFilter == filter) {
                taskFilter = filter
                show(Screen.TaskBoard(groupId))
            }, ui.lp(ui.wrap, end = 6))
        }
        col.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(filterRow)
        })
        col.addView(ui.spacer(14))

        val columns = if (taskFilter == "all") {
            listOf("backlog", "in_progress", "waiting_user", "review", "done",
                "cancelled")
        } else listOf(taskFilter)
        var shown = 0
        for (status in columns) {
            val tasks = group.tasks.filter { it.status == status }
            if (tasks.isEmpty() && taskFilter == "all") continue
            col.addView(ui.label(
                "${taskStatusLabel(status)} · ${tasks.size}",
                15f, ui.text, true))
            col.addView(ui.spacer(8))
            if (tasks.isEmpty()) {
                col.addView(ui.mutedLabel(
                    L("No tasks", "Tidak ada tugas", "没有任务")))
                col.addView(ui.spacer(12))
            }
            for (task in tasks) {
                shown++
                col.addView(taskCard(group, task))
                col.addView(ui.spacer(10))
            }
            col.addView(ui.spacer(8))
        }
        if (shown == 0 && group.tasks.isEmpty()) {
            col.addView(ui.mutedLabel(L(
                "No tasks yet. Ask the orchestrator to break work into tasks, or add one by hand.",
                "Belum ada tugas. Minta orkestrator memecah kerjaan jadi tugas, atau tambah manual.",
                "还没有任务。让协调者把工作拆成任务，或手动添加。")))
        }
        val page = ui.column(col)
        page.setPadding(ui.dp(18), ui.dp(18), ui.dp(18), ui.dp(32))
        return ui.scroll(page)
    }

    private fun taskCard(group: GroupChatGroup, task: TeamTask): View {
        val inner = ui.column()
        val top = ui.row()
        val priorityColor = when (task.priority) {
            "high" -> ui.danger
            "low" -> ui.muted
            else -> ui.warn
        }
        top.addView(ui.label(taskPriorityLabel(task.priority), 12f,
            priorityColor, true))
        task.projectTag?.let {
            top.addView(ui.badge(it, false), ui.lp(ui.wrap, start = 8))
        }
        top.addView(ui.spacer(0), ui.lp(0, 0, weight = 1f))
        top.addView(ui.mutedLabel(ui.relativeTime(task.updatedAt), 11f))
        inner.addView(top)
        inner.addView(ui.spacer(6))
        inner.addView(ui.label(task.title, 16f, ui.text, true))
        if (task.description.isNotBlank()) {
            inner.addView(ui.spacer(4))
            inner.addView(ui.mutedLabel(task.description.take(220), 13f))
        }
        inner.addView(ui.spacer(10))
        val ownerRow = ui.row()
        val ownerName = task.ownerId?.let { ownerId ->
            teamMembers(group).firstOrNull { it.first == ownerId }?.second
        }
        if (task.ownerId != null && ownerName != null) {
            ownerRow.addView(memberAvatar(group, task.ownerId, ownerName, 28),
                ui.lp(ui.wrap, end = 8))
            ownerRow.addView(ui.label(ownerName, 13f,
                memberColor(group, task.ownerId), true), ui.lp(0, weight = 1f))
        } else {
            ownerRow.addView(ui.mutedLabel(
                L("Unassigned", "Belum ada pemilik", "未分配"), 13f),
                ui.lp(0, weight = 1f))
        }
        ownerRow.addView(ui.button(L("Details", "Detail", "详情")) {
            taskDetailDialog(group, task)
        }, ui.lp(ui.wrap, end = 8))
        ownerRow.addView(ui.button(L("Edit", "Edit", "编辑")) {
            taskFormDialog(group, task)
        }, ui.lp(ui.wrap))
        inner.addView(ownerRow)
        return ui.cardView(inner) { taskDetailDialog(group, task) }
    }

    private fun taskDetailDialog(group: GroupChatGroup, task: TeamTask) {
        val col = ui.column()
        col.setPadding(ui.dp(20), ui.dp(8), ui.dp(20), ui.dp(4))
        col.addView(ui.label(
            "${taskStatusLabel(task.status)} · ${taskPriorityLabel(task.priority)}" +
                (task.projectTag?.let { " · $it" } ?: ""),
            13f, ui.muted, true))
        col.addView(ui.spacer(8))
        col.addView(ui.label(task.description.ifBlank {
            L("No description", "Tanpa deskripsi", "没有描述")
        }, 14f))
        col.addView(ui.spacer(12))
        val ownerName = task.ownerId?.let { ownerId ->
            teamMembers(group).firstOrNull { it.first == ownerId }?.second
        } ?: L("Unassigned", "Belum ada pemilik", "未分配")
        col.addView(ui.mutedLabel(
            L("Owner", "Pemilik", "负责人") + ": $ownerName · " +
                L("Created by", "Dibuat oleh", "创建者") +
                " ${task.createdByName.ifEmpty { "You" }}"))
        col.addView(ui.spacer(14))
        col.addView(ui.label(
            L("Move to", "Pindah ke", "移动到"), 14f, ui.text, true))
        col.addView(ui.spacer(6))
        val statusRow = ui.row()
        for (status in TeamLogic.taskStatuses) {
            statusRow.addView(ui.chip(taskStatusLabel(status),
                task.status == status) {
                TeamLogic.updateTask(group, task.id, task.title,
                    task.description, task.ownerId, status, task.priority,
                    task.projectTag, System.currentTimeMillis())
                store.saveGroups()
                show(Screen.TaskBoard(group.id))
            }, ui.lp(ui.wrap, end = 6))
        }
        col.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(statusRow)
        })
        val activity = group.taskActivity
            .filter { it.taskId == task.id }
            .sortedByDescending { it.createdAt }.take(20)
        if (activity.isNotEmpty()) {
            col.addView(ui.spacer(14))
            col.addView(ui.label(
                L("Activity", "Aktivitas", "动态"), 14f, ui.text, true))
            for (entry in activity) {
                col.addView(ui.spacer(6))
                col.addView(ui.mutedLabel(
                    "${entry.actorName} · ${entry.summary} · " +
                        ui.relativeTime(entry.createdAt), 12f))
            }
        }
        val scroll = ScrollView(this).apply { addView(col) }
        val dialog = AlertDialog.Builder(this)
            .setTitle(task.title)
            .setView(scroll)
            .setNegativeButton(L("Close", "Tutup", "关闭"), null)
            .setNeutralButton(L("Edit", "Edit", "编辑")) { _, _ ->
                taskFormDialog(group, task)
            }
        if (task.status == "waiting_user") {
            dialog.setPositiveButton(
                L("Answer", "Jawab", "回复")) { _, _ ->
                answerTaskDialog(group, task)
            }
        }
        dialog.show()
    }

    private fun answerTaskDialog(group: GroupChatGroup, task: TeamTask) {
        val input = ui.input(
            L("Your decision…", "Keputusan kamu…", "你的决定…"),
            multiline = true, minLines = 3)
        val box = ui.column(input)
        box.setPadding(ui.dp(20), ui.dp(12), ui.dp(20), ui.dp(4))
        AlertDialog.Builder(this)
            .setTitle(L("Answer task", "Jawab tugas", "回复任务"))
            .setView(box)
            .setNegativeButton(L("Cancel", "Batal", "取消"), null)
            .setPositiveButton(L("Send", "Kirim", "发送")) { _, _ ->
                val answer = input.text.toString().trim()
                if (answer.isEmpty()) {
                    toast(L("Write an answer first.",
                        "Tulis jawaban dulu.", "请先写回复。"))
                    return@setPositiveButton
                }
                val ownerName = task.ownerId?.let { ownerId ->
                    teamMembers(group).firstOrNull { it.first == ownerId }?.second
                } ?: teamMembers(group)
                    .firstOrNull { it.first == group.orchestratorId }?.second
                    ?: "team"
                task.status = "in_progress"
                task.updatedAt = System.currentTimeMillis()
                group.taskActivity.add(TeamTaskActivity(
                    taskId = task.id, type = "answered", actorId = null,
                    actorName = "You", summary = answer,
                    createdAt = System.currentTimeMillis()))
                store.saveGroups()
                val refusal = engine.sendTeam(group.id,
                    "@$ownerName Decision for task \"${task.title}\": $answer",
                    null, emptyList())
                if (refusal != null) {
                    alert(L("Not sent", "Tidak terkirim", "未发送"), refusal)
                    show(Screen.TaskBoard(group.id))
                } else {
                    show(Screen.TeamThread(group.id))
                }
            }.show()
    }

    private fun taskFormDialog(group: GroupChatGroup, existing: TeamTask?) {
        val col = ui.column()
        col.setPadding(ui.dp(20), ui.dp(8), ui.dp(20), ui.dp(4))
        val title = ui.input(L("Title", "Judul", "标题"), existing?.title ?: "")
        val description = ui.input(
            L("Description — what done looks like",
                "Deskripsi — seperti apa selesainya", "描述 — 完成的标准"),
            existing?.description ?: "", multiline = true, minLines = 3)
        val tag = ui.input(
            L("Project tag (optional)", "Tag proyek (opsional)", "项目标签（可选）"),
            existing?.projectTag ?: "")
        col.addView(title); col.addView(ui.spacer(10))
        col.addView(description); col.addView(ui.spacer(10))
        col.addView(tag); col.addView(ui.spacer(14))

        var ownerId = existing?.ownerId
        col.addView(ui.label(L("Owner", "Pemilik", "负责人"), 14f, ui.text, true))
        col.addView(ui.spacer(6))
        val ownerRow = ui.row()
        fun drawOwners() {
            ownerRow.removeAllViews()
            ownerRow.addView(ui.chip(
                L("Unassigned", "Belum ada", "未分配"), ownerId == null) {
                ownerId = null; drawOwners()
            }, ui.lp(ui.wrap, end = 6))
            for ((id, name) in teamMembers(group)) {
                ownerRow.addView(ui.chip(name, ownerId == id) {
                    ownerId = id; drawOwners()
                }, ui.lp(ui.wrap, end = 6))
            }
        }
        drawOwners()
        col.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(ownerRow)
        })
        col.addView(ui.spacer(14))

        var status = existing?.status ?: "backlog"
        col.addView(ui.label(L("Status", "Status", "状态"), 14f, ui.text, true))
        col.addView(ui.spacer(6))
        val statusRow = ui.row()
        fun drawStatuses() {
            statusRow.removeAllViews()
            for (value in TeamLogic.taskStatuses) {
                statusRow.addView(ui.chip(taskStatusLabel(value),
                    status == value) {
                    status = value; drawStatuses()
                }, ui.lp(ui.wrap, end = 6))
            }
        }
        drawStatuses()
        col.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(statusRow)
        })
        col.addView(ui.spacer(14))

        var priority = existing?.priority ?: "normal"
        col.addView(ui.label(
            L("Priority", "Prioritas", "优先级"), 14f, ui.text, true))
        col.addView(ui.spacer(6))
        val priorityRow = ui.row()
        fun drawPriorities() {
            priorityRow.removeAllViews()
            for (value in TeamLogic.taskPriorities) {
                priorityRow.addView(ui.chip(taskPriorityLabel(value),
                    priority == value) {
                    priority = value; drawPriorities()
                }, ui.lp(ui.wrap, end = 6))
            }
        }
        drawPriorities()
        col.addView(priorityRow)

        val scroll = ScrollView(this).apply { addView(col) }
        val dialog = AlertDialog.Builder(this)
            .setTitle(if (existing == null)
                L("New task", "Tugas baru", "新任务")
            else L("Edit task", "Edit tugas", "编辑任务"))
            .setView(scroll)
            .setNegativeButton(L("Cancel", "Batal", "取消"), null)
            .setPositiveButton(L("Save", "Simpan", "保存")) { _, _ ->
                val now = System.currentTimeMillis()
                val ok = if (existing == null) {
                    TeamLogic.createTask(group, title.text.toString(),
                        description.text.toString(), ownerId, status, priority,
                        tag.text.toString(), now) != null
                } else {
                    TeamLogic.updateTask(group, existing.id,
                        title.text.toString(), description.text.toString(),
                        ownerId, status, priority, tag.text.toString(), now)
                }
                if (!ok) {
                    toast(L("Task title is required.",
                        "Judul tugas wajib diisi.", "任务标题必填。"))
                } else {
                    store.saveGroups()
                    show(Screen.TaskBoard(group.id))
                }
            }
        if (existing != null) {
            dialog.setNeutralButton(L("Delete", "Hapus", "删除")) { _, _ ->
                confirm(
                    L("Delete this task?", "Hapus tugas ini?", "删除这个任务？"),
                    existing.title,
                    L("Delete", "Hapus", "删除")) {
                    TeamLogic.deleteTask(group, existing.id)
                    store.saveGroups()
                    show(Screen.TaskBoard(group.id))
                }
            }
        }
        dialog.show()
    }

    private fun editSkill(skill: GroupSharedSkill, done: () -> Unit) {
        val name = ui.input("Skill name", skill.name)
        val desc = ui.input("Description (optional)", skill.description)
        val content = ui.input("Skill content…", skill.content, multiline = true, minLines = 5)
        val box = ui.column(name, ui.spacer(10), desc, ui.spacer(10), content)
        box.setPadding(ui.dp(20), ui.dp(12), ui.dp(20), ui.dp(4))
        val scroll = ScrollView(this).apply { addView(box) }
        AlertDialog.Builder(this).setTitle("Skill").setView(scroll)
            .setNegativeButton("Cancel") { _, _ -> done() }
            .setPositiveButton("Save") { _, _ ->
                skill.name = name.text.toString().trim()
                skill.description = desc.text.toString().trim()
                skill.content = content.text.toString()
                done()
            }.show()
    }
}
