package com.antigravity.remote

import android.Manifest
import android.annotation.SuppressLint
import android.app.Dialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.provider.Settings
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.antigravity.remote.databinding.ActivityMainBinding
import kotlin.math.abs

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var sessionStore: SessionStore

    private var filePathCallback: ValueCallback<Array<Uri>>? = null
    private var pendingConversationId: String? = null
    private var pendingChatTitle: String? = null
    @Volatile
    private var isInForeground = false
    private val lastAlertByTag = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val fadeOutRunnable = Runnable {
        binding.dockPill.animate().alpha(0.42f).setDuration(300).start()
    }

    private val keepAliveReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            updateKeepAliveIndicators()
        }
    }

    private val qrLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            val url = result.data?.getStringExtra(QrScannerActivity.EXTRA_SCANNED_URL)
                ?: sessionStore.getLastUrl()
            if (!url.isNullOrBlank()) {
                loadRemoteUrl(url)
            }
        } else if (sessionStore.getLastUrl() == null) {
            finish()
        }
    }

    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.GetMultipleContents()
    ) { uris ->
        filePathCallback?.onReceiveValue(uris.toTypedArray())
        filePathCallback = null
    }

    private val requestNotifPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        sessionStore = SessionStore(this)
        NotificationHelper.ensureChannels(this)

        ViewCompat.setOnApplyWindowInsetsListener(binding.rootContainer) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime()
            )
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        configureWebView()
        setupQuickDock()
        setupBackNavigation()

        captureChatTarget(intent)
        val launchUrl = extractLaunchUrl(intent)
        val targetUrl = launchUrl?.also { sessionStore.saveLastUrl(it) } ?: sessionStore.getLastUrl()
        if (targetUrl == null) {
            qrLauncher.launch(Intent(this, QrScannerActivity::class.java))
        } else {
            loadRemoteUrl(targetUrl)
            requestNotificationsIfNeeded()
        }

        if (sessionStore.isKeepAliveEnabled()) {
            KeepAliveService.start(this)
        }
        updateKeepAliveIndicators()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureChatTarget(intent)
        val incomingUrl = extractLaunchUrl(intent)
        if (incomingUrl != null) {
            sessionStore.saveLastUrl(incomingUrl)
            val currentUrl = binding.webView.url
            if (currentUrl.isNullOrBlank() || (!currentUrl.contains("antigravity.google.com") && currentUrl != incomingUrl)) {
                loadRemoteUrl(incomingUrl)
                return
            }
        }
        dispatchPendingOpenChat()
    }

    private fun captureChatTarget(intent: Intent?) {
        val cid = intent?.getStringExtra(NotificationHelper.EXTRA_CONVERSATION_ID)
        val title = intent?.getStringExtra(NotificationHelper.EXTRA_CHAT_TITLE)
        if (!cid.isNullOrBlank() || !title.isNullOrBlank()) {
            pendingConversationId = cid
            pendingChatTitle = title
        }
    }

    private fun dispatchPendingOpenChat() {
        val cid = pendingConversationId
        val title = pendingChatTitle
        if (cid.isNullOrBlank() && title.isNullOrBlank()) return
        pendingConversationId = null
        pendingChatTitle = null
        val script = NotificationBridgeScript.buildOpenChatScript(cid, title)
        binding.webView.evaluateJavascript(script, null)
    }

    private fun extractLaunchUrl(intent: Intent?): String? {
        val extraUrl = intent?.getStringExtra(NotificationHelper.EXTRA_NOTIFICATION_URL)
        return SessionConfig.normalizeAndValidateUrl(extraUrl)
            ?: SessionConfig.normalizeAndValidateUrl(intent?.dataString)
    }

    override fun onStart() {
        super.onStart()
        ContextCompat.registerReceiver(
            this,
            keepAliveReceiver,
            IntentFilter(KeepAliveService.ACTION_KEEP_ALIVE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        updateKeepAliveIndicators()
    }

    override fun onStop() {
        unregisterReceiver(keepAliveReceiver)
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        isInForeground = true
        binding.webView.resumeTimers()
        updateNotificationAccessVisibility()
    }

    override fun onPause() {
        isInForeground = false
        CookieManager.getInstance().flush()
        super.onPause()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(fadeOutRunnable)
        binding.webView.destroy()
        super.onDestroy()
    }

    private fun requestNotificationsIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestNotifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureWebView() {
        val wv = binding.webView
        wv.setBackgroundColor(Color.parseColor("#0B0E14"))

        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(wv, true)

        wv.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            mediaPlaybackRequiresUserGesture = false
            setSupportMultipleWindows(true)
            javaScriptCanOpenWindowsAutomatically = true
            allowFileAccess = true
            allowContentAccess = true
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            userAgentString = SessionConfig.sanitizeUserAgent(userAgentString)
        }

        wv.addJavascriptInterface(AntigravityJsBridge(), "AntigravityNative")
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(
                wv,
                NotificationBridgeScript.BRIDGE_JS,
                setOf("*")
            )
        }

        wv.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString() ?: return false
                return !(url.startsWith("https://") || url.startsWith("http://"))
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                CookieManager.getInstance().flush()
                view?.evaluateJavascript(NotificationBridgeScript.BRIDGE_JS, null)
                dispatchPendingOpenChat()
            }
        }

        wv.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                binding.loadingProgress.progress = newProgress
                binding.loadingProgress.visibility = if (newProgress in 1..99) View.VISIBLE else View.GONE
            }

            override fun onShowFileChooser(
                webView: WebView?,
                callback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                filePathCallback?.onReceiveValue(null)
                filePathCallback = callback
                val mime = fileChooserParams?.acceptTypes?.firstOrNull()?.takeIf { it.isNotBlank() } ?: "*/*"
                fileChooserLauncher.launch(mime)
                return true
            }

            override fun onPermissionRequest(request: PermissionRequest?) {
                request?.grant(request.resources)
            }

            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message?
            ): Boolean {
                val popupWebView = createPopupWebView()
                val dialog = Dialog(this@MainActivity, android.R.style.Theme_Black_NoTitleBar_Fullscreen).apply {
                    setContentView(popupWebView)
                    setOnDismissListener { popupWebView.destroy() }
                }
                popupWebView.webChromeClient = object : WebChromeClient() {
                    override fun onCloseWindow(window: WebView?) {
                        dialog.dismiss()
                    }
                }
                popupWebView.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        CookieManager.getInstance().flush()
                    }
                }
                val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                transport.webView = popupWebView
                resultMsg.sendToTarget()
                dialog.show()
                return true
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createPopupWebView(): WebView {
        return WebView(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(Color.parseColor("#0B0E14"))
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                userAgentString = SessionConfig.sanitizeUserAgent(userAgentString)
            }
        }
    }

    private fun loadRemoteUrl(url: String) {
        requestNotificationsIfNeeded()
        binding.webView.loadUrl(url)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupQuickDock() {
        var downRawX = 0f
        var downRawY = 0f
        var startX = 0f
        var startY = 0f
        var isDragging = false

        binding.dockPill.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    mainHandler.removeCallbacks(fadeOutRunnable)
                    v.animate().alpha(1f).setDuration(120).start()
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = v.x
                    startY = v.y
                    isDragging = false
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (abs(dx) > 12f || abs(dy) > 12f) {
                        isDragging = true
                        val maxX = (binding.rootContainer.width - v.width).toFloat().coerceAtLeast(0f)
                        val maxY = (binding.rootContainer.height - v.height).toFloat().coerceAtLeast(0f)
                        v.x = (startX + dx).coerceIn(0f, maxX)
                        v.y = (startY + dy).coerceIn(0f, maxY)
                    }
                    true
                }

                MotionEvent.ACTION_UP -> {
                    if (!isDragging) {
                        toggleDockMenu()
                    } else {
                        val margin = (12 * resources.displayMetrics.density)
                        val targetX = if (v.x + v.width / 2f < binding.rootContainer.width / 2f) {
                            margin
                        } else {
                            (binding.rootContainer.width - v.width - margin).coerceAtLeast(margin)
                        }
                        v.animate().x(targetX).setDuration(180).start()
                    }
                    scheduleDockFade()
                    true
                }

                else -> false
            }
        }

        binding.btnDockQr.setOnClickListener {
            hideDockMenu()
            qrLauncher.launch(Intent(this, QrScannerActivity::class.java))
        }

        binding.btnDockReload.setOnClickListener {
            hideDockMenu()
            binding.webView.reload()
        }

        binding.btnDockKeepAlive.setOnClickListener {
            val next = !sessionStore.isKeepAliveEnabled()
            sessionStore.setKeepAliveEnabled(next)
            if (next) {
                requestNotificationsIfNeeded()
                KeepAliveService.start(this)
            } else {
                KeepAliveService.stop(this)
            }
            updateKeepAliveIndicators()
            hideDockMenu()
        }

        binding.btnDockNotifAccess.setOnClickListener {
            hideDockMenu()
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }

        updateNotificationAccessVisibility()
        scheduleDockFade()
    }

    private fun updateNotificationAccessVisibility() {
        val enabled = packageName in NotificationManagerCompat.getEnabledListenerPackages(this)
        binding.btnDockNotifAccess.visibility = if (enabled) View.GONE else View.VISIBLE
    }

    private fun toggleDockMenu() {
        val show = binding.dockMenu.visibility != View.VISIBLE
        if (show) {
            binding.dockMenu.y = binding.dockPill.y.coerceIn(
                24f,
                (binding.rootContainer.height - 220f).coerceAtLeast(24f)
            )
            binding.dockMenu.visibility = View.VISIBLE
        } else {
            binding.dockMenu.visibility = View.GONE
        }
    }

    private fun hideDockMenu() {
        binding.dockMenu.visibility = View.GONE
        scheduleDockFade()
    }

    private fun scheduleDockFade() {
        mainHandler.removeCallbacks(fadeOutRunnable)
        if (binding.dockMenu.visibility != View.VISIBLE) {
            mainHandler.postDelayed(fadeOutRunnable, 4000L)
        }
    }

    private fun updateKeepAliveIndicators() {
        val active = sessionStore.isKeepAliveEnabled()
        val dotDrawable = if (active) R.drawable.bg_status_dot_on else R.drawable.bg_status_dot_off
        binding.pillStatusDot.setBackgroundResource(dotDrawable)
        binding.menuStatusDot.setBackgroundResource(dotDrawable)
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    binding.dockMenu.visibility == View.VISIBLE -> hideDockMenu()
                    binding.webView.canGoBack() -> binding.webView.goBack()
                    else -> moveTaskToBack(true)
                }
            }
        })
    }

    inner class AntigravityJsBridge {
        @JavascriptInterface
        fun onWebNotification(title: String?, body: String?, tag: String?, url: String?) {
            NotificationHelper.showAgentAlert(
                this@MainActivity,
                title.orEmpty(),
                body.orEmpty(),
                tag.orEmpty(),
                SessionConfig.normalizeAndValidateUrl(url)
            )
        }

        @JavascriptInterface
        fun onTitleAlert(newTitle: String?, url: String?) {
            if (!newTitle.isNullOrBlank()) {
                dispatchBackgroundAlert(
                    "Antigravity Remote",
                    newTitle,
                    "title_alert",
                    SessionConfig.normalizeAndValidateUrl(url)
                )
            }
        }

        @JavascriptInterface
        fun onDomAlert(title: String?, body: String?, tag: String?, url: String?) {
            dispatchBackgroundAlert(
                title.orEmpty().ifBlank { "Antigravity Remote" },
                body.orEmpty(),
                tag.orEmpty().ifBlank { "dom_alert" },
                SessionConfig.normalizeAndValidateUrl(url)
            )
        }

        private fun dispatchBackgroundAlert(
            title: String,
            body: String,
            tag: String,
            targetUrl: String?
        ) {
            if (isInForeground) return
            val now = System.currentTimeMillis()
            val last = lastAlertByTag[tag] ?: 0L
            if (!SessionConfig.shouldDispatchAlert(last, now)) return
            lastAlertByTag[tag] = now
            NotificationHelper.showAgentAlert(this@MainActivity, title, body, tag, targetUrl)
        }
    }
}
