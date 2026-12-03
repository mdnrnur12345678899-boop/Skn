package com.example

import android.Manifest
import android.annotation.SuppressLint
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.SystemClock
import android.provider.MediaStore
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.annotation.Keep
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.CheckerProfileManager
import com.example.data.IntegrityGuard
import com.example.data.LinkGuard
import com.example.data.NoticeItem
import com.example.data.NoticeManager
import com.example.data.OtpManager
import com.example.data.Z
import com.example.data.copyToClipboard
import com.example.service.BackgroundPollingEngine
import com.example.ui.components.ControlPanel
import com.example.ui.components.RcDialogsHost
import com.example.ui.components.RcDrawerContent
import com.example.ui.theme.MyApplicationTheme
import com.example.viewmodel.ActiveDialog
import com.example.viewmodel.MainViewModel
import com.example.viewmodel.WebCommand
import kotlinx.coroutines.launch
import java.io.File

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()
    private var fileUploadCallback: ValueCallback<Array<Uri>>? = null
    private var pendingCsvExportData: String? = null

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { _ -> }

    private val photoPickerLauncher =
        registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            val results = if (uri != null) arrayOf(uri) else null
            fileUploadCallback?.onReceiveValue(results)
            fileUploadCallback = null
        }

    private val createCsvLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
            val data = pendingCsvExportData
            pendingCsvExportData = null
            if (uri != null && data != null) {
                try {
                    contentResolver.openOutputStream(uri)?.use { os ->
                        os.write(data.toByteArray())
                    }
                    Toast.makeText(this, "🎉 CSV ডাউনলোড সফল!", Toast.LENGTH_LONG).show()
                } catch (e: Exception) {
                    Toast.makeText(this, "❌ ডাউনলোড ব্যর্থ: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        if (!IntegrityGuard.isIntact(this)) {
            finishAffinity()
            finishAndRemoveTask()
            IntegrityGuard.verifyOrCrash(this)
            return
        }
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestPostNotificationsIfNeeded()
        startOtpBackgroundService()
        handleIntentAction(intent)

        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val otpHistory by OtpManager.records.collectAsStateWithLifecycle()
            val notices by NoticeManager.notices.collectAsStateWithLifecycle()
            val unreadNoticeCount by NoticeManager.unreadCount.collectAsStateWithLifecycle()
            val noticeError by NoticeManager.errorStatus.collectAsStateWithLifecycle()

            MyApplicationTheme(darkTheme = state.isDarkTheme) {
                RcCreateFbApp(
                    viewModel = viewModel,
                    state = state,
                    otpHistory = otpHistory,
                    notices = notices,
                    unreadNoticeCount = unreadNoticeCount,
                    noticeError = noticeError,
                    onRequestFileChooser = { callback ->
                        fileUploadCallback?.onReceiveValue(null)
                        fileUploadCallback = callback
                        try {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                            true
                        } catch (_: Exception) {
                            false
                        }
                    },
                    onExportCsv = { csvData ->
                        exportCsvSafely(csvData)
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntentAction(intent)
    }

    override fun onResume() {
        super.onResume()
        flushPendingOtpClipboard()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            flushPendingOtpClipboard()
        }
    }

    private fun handleIntentAction(intent: Intent?) {
        if (intent?.getBooleanExtra(BackgroundPollingEngine.EXTRA_OPEN_NOTICES, false) == true) {
            intent.removeExtra(BackgroundPollingEngine.EXTRA_OPEN_NOTICES)
            viewModel.openNoticesDialogFromNotification()
        }
    }

    private fun flushPendingOtpClipboard() {
        val pendingOtp = OtpManager.consumePendingAutoCopyOtp(this)
        if (!pendingOtp.isNullOrEmpty()) {
            copyToClipboard(this, "OTP_CODE", pendingOtp, showToast = false)
            Toast.makeText(this, "✅ OTP Auto-Copied: $pendingOtp", Toast.LENGTH_SHORT).show()
        }
    }

    private fun requestPostNotificationsIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                try {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } catch (_: Exception) {}
            }
        }
    }

    private fun startOtpBackgroundService() {
        try {
            val intent = Intent(this, OtpForegroundService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
        } catch (_: Exception) {}
    }

    private fun exportCsvSafely(csvData: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val resolver = contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, "RC_ACCOUNTS_${System.currentTimeMillis()}.csv")
                    put(MediaStore.MediaColumns.MIME_TYPE, "text/csv")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/RCFILE")
                }
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    resolver.openOutputStream(uri)?.use { it.write(csvData.toByteArray()) }
                    Toast.makeText(
                        this,
                        "🎉 ডাউনলোড সফল!\nপাথ: Downloads/RCFILE/",
                        Toast.LENGTH_LONG
                    ).show()
                    return
                }
            } catch (_: Exception) {}
        }
        pendingCsvExportData = csvData
        createCsvLauncher.launch("RC_ACCOUNTS.csv")
    }
}

private fun applyFacebookLocaleCookies(locale: String) {
    val cm = CookieManager.getInstance()
    cm.setAcceptCookie(true)
    val cookieVal = "locale=$locale; path=/; domain=${Z.FB_COOKIE_DOMAIN}"
    cm.setCookie(Z.FACEBOOK_ROOT_URL, cookieVal)
    cm.setCookie(Z.FACEBOOK_MOBILE_URL, cookieVal)
    cm.setCookie(Z.FACEBOOK_LIMITED_ROOT_URL, cookieVal)
    cm.flush()
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun RcCreateFbApp(
    viewModel: MainViewModel,
    state: com.example.viewmodel.MainUiState,
    otpHistory: List<com.example.data.OtpRecord>,
    notices: List<NoticeItem>,
    unreadNoticeCount: Int,
    noticeError: String,
    onRequestFileChooser: (ValueCallback<Array<Uri>>?) -> Boolean,
    onExportCsv: (String) -> Unit
) {
    val context = LocalContext.current
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    var mainWebView by remember { mutableStateOf<WebView?>(null) }
    var bgWebView0 by remember { mutableStateOf<WebView?>(null) }
    var bgWebView1 by remember { mutableStateOf<WebView?>(null) }
    var twoFaWebView by remember { mutableStateOf<WebView?>(null) }
    var autoPpWebView by remember { mutableStateOf<WebView?>(null) }
    val pendingBgUrls = remember { arrayOf<String?>(null, null) }
    val latestAutoPpFilePath by rememberUpdatedState(state.autoPpFilePath)

    BackHandler(
        enabled = drawerState.isOpen ||
            state.isTwoFaTabOpen ||
            (mainWebView?.canGoBack() == true)
    ) {
        when {
            drawerState.isOpen -> scope.launch { drawerState.close() }
            state.isTwoFaTabOpen -> viewModel.closeTwoFaTab()
            mainWebView?.canGoBack() == true -> mainWebView?.goBack()
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.webCommands.collect { cmd ->
            when (cmd) {
                is WebCommand.LoadMainUrl -> mainWebView?.loadUrl(cmd.url)
                WebCommand.ReloadMain -> {
                    mainWebView?.reload()
                    viewModel.showToast("Refreshed")
                }
                WebCommand.GoBackMain -> {
                    val wv = mainWebView
                    if (wv != null && wv.canGoBack()) {
                        wv.goBack()
                    } else {
                        wv?.reload()
                    }
                }
                is WebCommand.EvalMainJs -> mainWebView?.evaluateJavascript(cmd.script, null)
                is WebCommand.SetUserAgent -> mainWebView?.settings?.userAgentString = cmd.ua
                is WebCommand.ApplyFbLocale -> {
                    applyFacebookLocaleCookies(cmd.locale)
                    if (cmd.reloadCurrent) {
                        val current = mainWebView?.url
                        if (current != null && current.contains(Z.FB_LIMITED_REG_PATH)) {
                            mainWebView?.loadUrl("${Z.FACEBOOK_REG_URL}locale=${cmd.locale}")
                        } else {
                            mainWebView?.reload()
                        }
                    }
                }
                WebCommand.ClearSession -> {
                    CookieManager.getInstance().apply {
                        removeAllCookies(null)
                        flush()
                    }
                    applyFacebookLocaleCookies(state.fbLocale)
                    mainWebView?.apply {
                        clearCache(true)
                        clearFormData()
                        clearHistory()
                        loadUrl("${Z.FACEBOOK_MOBILE_URL}?locale=${state.fbLocale}")
                    }
                    listOf(bgWebView0, bgWebView1).forEach { bg ->
                        bg?.apply {
                            stopLoading()
                            clearCache(true)
                            clearFormData()
                            clearHistory()
                            loadUrl("about:blank")
                        }
                    }
                    twoFaWebView?.apply {
                        stopLoading()
                        clearCache(true)
                        clearFormData()
                        clearHistory()
                        loadUrl("about:blank")
                    }
                    autoPpWebView?.apply {
                        stopLoading()
                        clearCache(true)
                        clearFormData()
                        clearHistory()
                        loadUrl("about:blank")
                    }
                }
                is WebCommand.ClearAndLoadBgCheck -> {
                    val target = if (cmd.slotIndex == 0) bgWebView0 else bgWebView1
                    if (target != null) {
                        pendingBgUrls[cmd.slotIndex] = null
                        CheckerProfileManager.clearBrowserSlotData(target, cmd.slotIndex) {
                            target.loadUrl(cmd.url)
                        }
                    } else {
                        pendingBgUrls[cmd.slotIndex] = cmd.url
                    }
                }
                is WebCommand.EvalBgJs -> {
                    val target = if (cmd.slotIndex == 0) bgWebView0 else bgWebView1
                    target?.evaluateJavascript(cmd.script, null)
                }
                is WebCommand.StopBgCheck -> {
                    pendingBgUrls[cmd.slotIndex] = null
                    val target = if (cmd.slotIndex == 0) bgWebView0 else bgWebView1
                    CheckerProfileManager.clearBrowserSlotData(target, cmd.slotIndex) {
                        target?.loadUrl("about:blank")
                    }
                }
                WebCommand.StopAllBgChecks -> {
                    pendingBgUrls[0] = null
                    pendingBgUrls[1] = null
                    CheckerProfileManager.clearBrowserSlotData(bgWebView0, 0) {
                        bgWebView0?.loadUrl("about:blank")
                    }
                    CheckerProfileManager.clearBrowserSlotData(bgWebView1, 1) {
                        bgWebView1?.loadUrl("about:blank")
                    }
                }
                is WebCommand.OpenTwoFaTab -> twoFaWebView?.loadUrl(cmd.url)
                is WebCommand.EvalTwoFaJs -> twoFaWebView?.evaluateJavascript(cmd.script, null)
                WebCommand.CloseTwoFaTab -> {
                    twoFaWebView?.stopLoading()
                    twoFaWebView?.loadUrl("about:blank")
                }
                is WebCommand.OpenAutoPpTab -> autoPpWebView?.loadUrl(cmd.url)
                is WebCommand.EvalAutoPpJs -> autoPpWebView?.evaluateJavascript(cmd.script, null)
                is WebCommand.NativeTapAutoPp -> performNativeTap(autoPpWebView, cmd.xRatio, cmd.yRatio)
                WebCommand.CloseAutoPpTab -> {
                    autoPpWebView?.stopLoading()
                    autoPpWebView?.loadUrl("about:blank")
                }
                is WebCommand.ExportCsv -> onExportCsv(cmd.csvData)
            }
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = drawerState.isOpen,
        drawerContent = {
            RcDrawerContent(
                state = state,
                onSetApiKey = {
                    scope.launch { drawerState.close() }
                    viewModel.openDialog(ActiveDialog.RcApiKey)
                },
                onOpenSpeed = {
                    scope.launch { drawerState.close() }
                    viewModel.openDialog(ActiveDialog.SpeedSelector)
                },
                onToggleCheck = {
                    viewModel.toggleCheckVerification()
                    scope.launch { drawerState.close() }
                },
                onOpenTelegram = {
                    LinkGuard.openTelegram(context)
                    scope.launch { drawerState.close() }
                },
                onToggleDesktop = {
                    viewModel.toggleDesktopMode()
                    scope.launch { drawerState.close() }
                },
                onSelectSheetMode = { mode ->
                    viewModel.setSheetMode(mode)
                    scope.launch { drawerState.close() }
                },
                onOpenNamesManager = {
                    scope.launch { drawerState.close() }
                    viewModel.openDialog(ActiveDialog.NamesManager)
                },
                onOpenMailMod = {
                    scope.launch { drawerState.close() }
                    viewModel.openDialog(ActiveDialog.MailMod)
                },
                onOpenOtpHistory = {
                    scope.launch { drawerState.close() }
                    viewModel.openDialog(ActiveDialog.OtpHistory)
                },
                onClearSheet = {
                    scope.launch { drawerState.close() }
                    viewModel.clearSheetData()
                },
                onOpenLanguagePicker = {
                    scope.launch { drawerState.close() }
                    viewModel.openDialog(ActiveDialog.LanguagePicker)
                }
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
        ) {
            ControlPanel(
                state = state,
                unreadNoticeCount = unreadNoticeCount,
                onBackOrRefresh = { viewModel.onBackOrReloadWeb() },
                onOpenNoticesDialog = { viewModel.openDialog(ActiveDialog.Notices) },
                onOpenSpeedDialog = { viewModel.openDialog(ActiveDialog.SpeedSelector) },
                onRangeButtonClick = { viewModel.openDialog(ActiveDialog.RangePicker) },
                onFbClick = { viewModel.onFbButtonClick() },
                onMbasicClick = { viewModel.onMbasicClick() },
                onUidClick = {
                    val cookies = CookieManager.getInstance().getCookie(Z.FACEBOOK_ROOT_URL)
                        ?: CookieManager.getInstance().getCookie(Z.FACEBOOK_LIMITED_ROOT_URL)
                    viewModel.onUidClick(cookies)
                },
                onCookiesClick = {
                    val cookies = CookieManager.getInstance().getCookie(Z.FACEBOOK_ROOT_URL)
                        ?: CookieManager.getInstance().getCookie(Z.FACEBOOK_LIMITED_ROOT_URL)
                    viewModel.onCookiesClick(cookies)
                },
                onDeleteClick = { viewModel.onDeleteSessionClick() },
                onMenuClick = { scope.launch { drawerState.open() } },
                onPassTap = { viewModel.onPassTap() },
                onPassLongPress = { viewModel.openDialog(ActiveDialog.PasswordManager) },
                on2FaClick = { viewModel.on2FaTabClick() },
                on2FaGenClick = {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    val clipText = if (clipboard?.hasPrimaryClip() == true) {
                        clipboard.primaryClip?.getItemAt(0)?.text?.toString() ?: ""
                    } else ""
                    viewModel.on2FaGenFromClipboard(clipText)
                },
                onAutoPpClick = { viewModel.onAutoPpClick() },
                onRangeInputChange = { viewModel.updateRangeInput(it) },
                onGetManualClick = { viewModel.onGetManualClick() },
                onOtpStatusClick = {
                    val text = state.otpStatus.substringAfter(":").trim()
                    if (text.isNotEmpty() && text != "-") {
                        copyToClipboard(context, "Status", text)
                    }
                },
                onSaveClick = {
                    val cookies = CookieManager.getInstance().getCookie(Z.FACEBOOK_ROOT_URL)
                        ?: CookieManager.getInstance().getCookie(Z.FACEBOOK_LIMITED_ROOT_URL)
                    viewModel.onSaveSheetClick(cookies)
                },
                onViewSheetClick = { viewModel.openDialog(ActiveDialog.SheetPreview) },
                onToggleTheme = { viewModel.toggleTheme() },
                onHubLabelClick = { LinkGuard.openTelegram(context) }
            )

            // Embedded WebView Area + Hidden Background Checker Browsers + 2FA Overlay Tab
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                // Hidden 2x Background Checker WebViews (kept invisible behind Main WebView)
                AndroidView(
                    factory = { ctx ->
                        createBgCheckWebView(ctx, slotIndex = 0, viewModel = viewModel).also { created ->
                            bgWebView0 = created
                            val pending = pendingBgUrls[0]
                            if (pending != null) {
                                pendingBgUrls[0] = null
                                CheckerProfileManager.clearBrowserSlotData(created, 0) {
                                    created.loadUrl(pending)
                                }
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(0f)
                )
                AndroidView(
                    factory = { ctx ->
                        createBgCheckWebView(ctx, slotIndex = 1, viewModel = viewModel).also { created ->
                            bgWebView1 = created
                            val pending = pendingBgUrls[1]
                            if (pending != null) {
                                pendingBgUrls[1] = null
                                CheckerProfileManager.clearBrowserSlotData(created, 1) {
                                    created.loadUrl(pending)
                                }
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(0f)
                )

                // Hidden Auto PP Desktop WebView (invisible behind Main WebView)
                if (state.isAutoPpTabOpen) {
                    AndroidView(
                        factory = { ctx ->
                            WebView(ctx).apply {
                                layoutParams = FrameLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                                isFocusable = false
                                isFocusableInTouchMode = false
                                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                                setLayerType(View.LAYER_TYPE_HARDWARE, null)
                                setBackgroundColor(android.graphics.Color.WHITE)
                                settings.apply {
                                    javaScriptEnabled = true
                                    domStorageEnabled = true
                                    databaseEnabled = true
                                    userAgentString = MainViewModel.DESKTOP_UA
                                    useWideViewPort = true
                                    loadWithOverviewMode = true
                                    allowFileAccess = true
                                    allowContentAccess = true
                                    loadsImagesAutomatically = true
                                }
                                val wv = this
                                CookieManager.getInstance().apply {
                                    setAcceptCookie(true)
                                    setAcceptThirdPartyCookies(wv, true)
                                }
                                addJavascriptInterface(AutoPpBridge(viewModel), "AutoPpBridge")
                                webViewClient = object : WebViewClient() {
                                    override fun onPageCommitVisible(view: WebView?, url: String?) {
                                        super.onPageCommitVisible(view, url)
                                        viewModel.onAutoPpPageFinished(url)
                                    }

                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        super.onPageFinished(view, url)
                                        viewModel.onAutoPpPageFinished(url)
                                    }
                                }
                                webChromeClient = object : WebChromeClient() {
                                    override fun onShowFileChooser(
                                        webView: WebView?,
                                        filePathCallback: ValueCallback<Array<Uri>>?,
                                        fileChooserParams: FileChooserParams?
                                    ): Boolean {
                                        val autoPath = latestAutoPpFilePath
                                        if (autoPath.isNotEmpty()) {
                                            val file = File(autoPath)
                                            if (file.exists()) {
                                                val fileUri = try {
                                                    FileProvider.getUriForFile(
                                                        ctx,
                                                        "${ctx.packageName}.fileprovider",
                                                        file
                                                    )
                                                } catch (_: Exception) {
                                                    Uri.fromFile(file)
                                                }
                                                filePathCallback?.onReceiveValue(arrayOf(fileUri))
                                                webView?.post {
                                                    webView.evaluateJavascript("window.autoPpFileChosen = true;", null)
                                                }
                                                return true
                                            }
                                        }
                                        return onRequestFileChooser(filePathCallback)
                                    }
                                }
                                loadUrl(Z.FACEBOOK_PROFILE_DESKTOP_URL)
                                autoPpWebView = this
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // Main Facebook WebView (opaque foreground)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.White)
                ) {
                    AndroidView(
                        factory = { ctx ->
                            WebView(ctx).apply {
                                layoutParams = FrameLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                                setLayerType(View.LAYER_TYPE_HARDWARE, null)
                                setBackgroundColor(android.graphics.Color.WHITE)
                                settings.apply {
                                    javaScriptEnabled = true
                                    domStorageEnabled = true
                                    databaseEnabled = true
                                    setSupportZoom(true)
                                    builtInZoomControls = true
                                    displayZoomControls = false
                                    allowFileAccess = true
                                    allowContentAccess = true
                                    cacheMode = WebSettings.LOAD_DEFAULT
                                    loadsImagesAutomatically = true
                                    useWideViewPort = true
                                    loadWithOverviewMode = true
                                }
                                viewModel.mobileUserAgent = settings.userAgentString
                                addJavascriptInterface(WebAppInterface(viewModel), "AndroidBridge")
                                val wv = this
                                CookieManager.getInstance().apply {
                                    setAcceptCookie(true)
                                    setAcceptThirdPartyCookies(wv, true)
                                }
                                applyFacebookLocaleCookies(state.fbLocale)
                                webViewClient = object : WebViewClient() {
                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        super.onPageFinished(view, url)
                                        viewModel.onMainWebPageFinished(url)
                                    }
                                }
                                webChromeClient = object : WebChromeClient() {
                                    override fun onShowFileChooser(
                                        webView: WebView?,
                                        filePathCallback: ValueCallback<Array<Uri>>?,
                                        fileChooserParams: FileChooserParams?
                                    ): Boolean {
                                        return onRequestFileChooser(filePathCallback)
                                    }
                                }
                                loadUrl("${Z.FACEBOOK_MOBILE_URL}?locale=${state.fbLocale}")
                                mainWebView = this
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // 2FA Auto-Setup Overlay Tab
                if (state.isTwoFaTabOpen) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF0F172A))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0xFF1E293B))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "🛡️ 2FA Auto-Setup Tab",
                                color = Color(0xFF38BDF8),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "✕ Close Tab",
                                color = Color(0xFFEF4444),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clickable { viewModel.closeTwoFaTab() }
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                        AndroidView(
                            factory = { ctx ->
                                WebView(ctx).apply {
                                    layoutParams = FrameLayout.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT
                                    )
                                    setLayerType(View.LAYER_TYPE_HARDWARE, null)
                                    settings.apply {
                                        javaScriptEnabled = true
                                        domStorageEnabled = true
                                        databaseEnabled = true
                                        if (viewModel.mobileUserAgent.isNotEmpty()) {
                                            userAgentString = viewModel.mobileUserAgent
                                        }
                                        setSupportZoom(true)
                                        builtInZoomControls = true
                                        displayZoomControls = false
                                    }
                                    addJavascriptInterface(TwoFaBridge(viewModel), "TwoFaBridge")
                                    webViewClient = object : WebViewClient() {
                                        override fun onPageFinished(view: WebView?, url: String?) {
                                            super.onPageFinished(view, url)
                                            viewModel.onTwoFaPageFinished()
                                        }
                                    }
                                    loadUrl(Z.FACEBOOK_2FA_URL)
                                    twoFaWebView = this
                                }
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            mainWebView?.destroy()
            bgWebView0?.destroy()
            bgWebView1?.destroy()
            twoFaWebView?.destroy()
            autoPpWebView?.destroy()
        }
    }

    RcDialogsHost(
        state = state,
        otpHistory = otpHistory,
        notices = notices,
        noticeError = noticeError,
        onDismiss = { viewModel.dismissDialog() },
        onSelectRangeTab = { viewModel.loadRangesForTab(it) },
        onRangeSearchChange = { viewModel.onRangeSearchQueryChange(it) },
        onSelectRange = { viewModel.onRangeSelected(it) },
        onSaveRcApi = { key -> viewModel.saveRcApiConfig(key) },
        onSelectSpeed = { viewModel.setSpeedMultiplier(it) },
        onRefreshNotices = { viewModel.refreshNotices() },
        onOpenNoticeCenter = { viewModel.openNoticesDialogFromNotification() },
        onDismissStartupNotice = { viewModel.dismissStartupNoticePopup() },
        onSavePassword = { viewModel.savePassword(it) },
        onSaveCustomNames = { viewModel.saveCustomNames(it) },
        onClearCustomNames = { viewModel.clearCustomNames() },
        onSaveMailMod = { list, key -> viewModel.saveMailMod(list, key) },
        onExportCsv = { viewModel.exportSheetCsv() },
        onCopyAllSheet = { viewModel.copyAllSheetExcelFormat() },
        onClearSheet = { viewModel.clearSheetData() },
        onSaveTwoFaPrompt = { uid, cookies, mode, secret ->
            viewModel.saveTwoFaPromptRow(uid, cookies, mode, secret)
        },
        onClearOtpHistory = {
            OtpManager.clearAll(context)
            viewModel.showToast("OTP History Cleared!")
        },
        onSelectFbLanguage = { option ->
            viewModel.selectFacebookLanguage(option)
        },
        onSelectPpCategory = { category ->
            viewModel.startAutoPpUpload(category)
        }
    )
}

@SuppressLint("SetJavaScriptEnabled")
private fun createBgCheckWebView(
    context: Context,
    slotIndex: Int,
    viewModel: MainViewModel
): WebView {
    val slotUa = if (slotIndex == 0) {
        viewModel.mobileUserAgent.ifEmpty {
            "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
        }
    } else {
        "Mozilla/5.0 (Linux; Android 14; SM-S918B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/121.0.0.0 Mobile Safari/537.36"
    }

    return WebView(context).apply {
        layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        isFocusable = false
        isFocusableInTouchMode = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        CheckerProfileManager.attachIsolatedProfile(this, slotIndex)
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            userAgentString = slotUa
            loadsImagesAutomatically = true
            cacheMode = WebSettings.LOAD_NO_CACHE
            useWideViewPort = true
            loadWithOverviewMode = true
        }
        addJavascriptInterface(BgCheckBridge(viewModel), "BgCheckBridge")
        webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                viewModel.onBgPageFinished(slotIndex)
            }
        }
    }
}

@Keep
class WebAppInterface(private val viewModel: MainViewModel) {
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

    @JavascriptInterface
    fun requestAutoNumber() {
        mainHandler.post { viewModel.requestAutoNumberFromJs() }
    }

    @JavascriptInterface
    fun submit2FaSecret(secretKey: String) {
        mainHandler.post { viewModel.handleAuto2FaGeneration(secretKey) }
    }

    @JavascriptInterface
    fun notifyMissingPassword() {
        mainHandler.post {
            viewModel.showToast("⚠️ স্থায়ী পাসওয়ার্ড সেট করা নেই! দয়া করে পাসওয়ার্ড সেট করুন।")
            viewModel.openDialog(ActiveDialog.PasswordManager)
        }
    }
}

@Keep
class BgCheckBridge(private val viewModel: MainViewModel) {
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

    @JavascriptInterface
    fun onSubmitted(slotIndex: Int, phoneNumber: String) {
        mainHandler.post { viewModel.onBgSubmitted(slotIndex, phoneNumber) }
    }

    @JavascriptInterface
    fun onSomethingWrong(slotIndex: Int, phoneNumber: String) {
        mainHandler.post { viewModel.handleBgSomethingWrong(slotIndex, phoneNumber) }
    }

    @JavascriptInterface
    fun onCheckResult(slotIndex: Int, isFresh: Boolean, number: String) {
        mainHandler.post { viewModel.handleBgVerificationResult(slotIndex, isFresh, number) }
    }
}

@Keep
class TwoFaBridge(private val viewModel: MainViewModel) {
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

    @JavascriptInterface
    fun onKeyFound(secretKey: String) {
        mainHandler.post { viewModel.handleTwoFaKeyExtracted(secretKey) }
    }

    @JavascriptInterface
    fun on2FaFinished() {
        mainHandler.post { viewModel.showToast("🎉 2FA Setup Completed Successfully!") }
    }

    @JavascriptInterface
    fun onMissingPassword() {
        mainHandler.post {
            viewModel.showToast("⚠️ স্থায়ী পাসওয়ার্ড সেট করা নেই! দয়া করে পাসওয়ার্ড সেট করুন।")
            viewModel.openDialog(ActiveDialog.PasswordManager)
        }
    }
}

private fun performNativeTap(webView: WebView?, xRatio: Float, yRatio: Float) {
    val wv = webView ?: return
    if (wv.width <= 0 || wv.height <= 0) return
    val px = xRatio.coerceIn(0.02f, 0.98f) * wv.width
    val py = yRatio.coerceIn(0.02f, 0.98f) * wv.height
    val downTime = SystemClock.uptimeMillis()
    val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, px, py, 0)
    val up = MotionEvent.obtain(downTime, downTime + 30L, MotionEvent.ACTION_UP, px, py, 0)
    wv.dispatchTouchEvent(down)
    wv.postDelayed({
        wv.dispatchTouchEvent(up)
        down.recycle()
        up.recycle()
    }, 30L)
}

@Keep
class AutoPpBridge(private val viewModel: MainViewModel) {
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

    @JavascriptInterface
    fun onStatus(status: String) {
        mainHandler.post { viewModel.onAutoPpStatusUpdate(status) }
    }

    @JavascriptInterface
    fun onCompleted() {
        mainHandler.post { viewModel.onAutoPpCompleted() }
    }

    @JavascriptInterface
    fun tapAtRatio(xRatio: Float, yRatio: Float) {
        mainHandler.post { viewModel.requestAutoPpNativeTap(xRatio, yRatio) }
    }
}
