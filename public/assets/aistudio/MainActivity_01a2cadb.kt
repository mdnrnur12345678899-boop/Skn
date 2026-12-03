package com.rc.tools.rctools

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.RadioButton
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.Keep
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.app.NotificationCompat
import androidx.drawerlayout.widget.DrawerLayout
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicLong
import java.util.regex.Pattern
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

@Keep
data class TerminalRangeItem(
    val rangeRaw: String,
    val rid: String,
    val rate: Double = 0.0,
    val hits: Int = 0,
    val highTraffic: Boolean = false,
    val lastAt: Long = 0L,
    val tag: String = ""
)

class MainActivity : AppCompatActivity() {

    private var gateMessage: TextView? = null
    private val gateHandler = Handler(Looper.getMainLooper())

    private lateinit var webView: WebView
    private lateinit var bgWebView: WebView
    private lateinit var twoFaTabContainer: LinearLayout
    private lateinit var twoFaWebView: WebView
    private lateinit var drawerLayout: DrawerLayout
    lateinit var etRange: EditText
    lateinit var tvResultStatus: TextView
    private lateinit var tvOtpStatus: TextView
    private var isDesktopMode = false
    private var isAutoNumEnabled = true
    private var speedMultiplier = 2.0f
    private var sheetModeType = 1
    private var isAllocatingNumber = false

    private var isFbAutomationFlowActive = false

    var isVerifyingNumber = false
    var currentTestingNumber = ""
    var currentTestingRid = ""
    private var bgVerifyTimeoutHandler: Handler? = null
    private var bgVerifyTimeoutRunnable: Runnable? = null
    private var bgRetryRunnable: Runnable? = null

    private val fixedRcBaseUrl = Z.RC_BASE_URL
    private val identifyCheckUrl = Z.FACEBOOK_IDENTIFY_URL

    val prefName = "FBToolSecretStore"
    val keyPassword = "permanent_password"
    private val keySavedSheet = "saved_excel_sheet_data_v12"
    private val keyPersistentRange = "persistent_range_input"
    private val keySheetMode = "sheet_mode_type_v1"
    private val keySpeedMultiplier = "automation_speed_multiplier_v1"

    private val keyLastAllocatedNumber = "last_allocated_number_v1"
    private val keyAppVersionCode = "saved_app_version_code_v1"
    private val keyLast2FaSecret = "last_saved_2fa_secret_key"

    private val keyRcApiKey = "rc_api_key"
    val keyCheckVerification = "is_number_verification_enabled_v1"
    private val keySelectedRange = "selected_range_rid"

    private val keySavedMailModList = "saved_mail_mod_list_v1"
    private val keyMailModIndex = "saved_mail_mod_index_v1"
    private val keyLastUsedMailDetails = "last_used_mail_full_details_v1"
    private val defaultDongVanApiKey = Z.DEFAULT_DONGVAN_API_KEY

    val keyCustomNamesList = "saved_custom_names_list_v1"
    private val keyNameIndex = "saved_custom_name_index_v1"

    private val desktopUA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/115.0.0.0 Safari/537.36"
    var mobileUA: String = ""

    private var fileUploadCallback: ValueCallback<Array<Uri>>? = null

    private val storagePermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { permissions ->
        val allGranted = permissions.entries.all { it.value }
        if (!allGranted) {
            Toast.makeText(this, "Storage permission denied.", Toast.LENGTH_SHORT).show()
        }
    }

    private val fileChooserLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (fileUploadCallback == null) return@registerForActivityResult
        val results: Array<Uri>? = if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val dataString = result.data?.dataString
            val clipData = result.data?.clipData
            if (clipData != null) {
                Array(clipData.itemCount) { i -> clipData.getItemAt(i).uri }
            } else if (dataString != null) {
                arrayOf(Uri.parse(dataString))
            } else null
        } else null

        fileUploadCallback?.onReceiveValue(results)
        fileUploadCallback = null
    }

    val otpPollingToken = AtomicLong(0L)
    @Volatile
    var activeOtpConn: HttpURLConnection? = null
    val processedOtpIds = mutableSetOf<String>()

    private var mailOtpHandler: Handler? = null
    private var mailOtpRunnable: Runnable? = null
    private val mailOtpToken = AtomicLong(0L)

    private val defaultNameList = listOf(
        "David|Smith|male", "James|Johnson|male", "John|Williams|male", "Robert|Brown|male", "Michael|Jones|male",
        "William|Garcia|male", "Mary|Miller|female", "Patricia|Davis|female", "Jennifer|Rodriguez|female", "Linda|Martinez|female",
        "Elizabeth|Hernandez|female", "Barbara|Lopez|female", "Susan|Gonzalez|female", "Jessica|Wilson|female", "Sarah|Anderson|female"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        initializeMainApp()
    }

    private fun initializeMainApp() {
        setContentView(R.layout.activity_main)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            try { window.statusBarColor = 0xFF000000.toInt() } catch (_: Exception) {}
        }
        checkAndHandleAppUpdateKeyReset()
        checkAndRequestMandatoryPermissions()
        try {
            OtpManager.loadFromPrefs(this)
            createNotificationChannel()
            startBackgroundService()
        } catch (_: Exception) {}
        initViews()
        setupWebView()
        setupBackgroundWebView()
        setupTwoFaTab()
        setupClickListeners()
        setupBackNavigation()
    }

    fun getNextNameFromStore(): Triple<String, String, String> {
        val sp = getSharedPreferences(prefName, Context.MODE_PRIVATE)
        val customNamesStr = sp.getString(keyCustomNamesList, "") ?: ""

        if (customNamesStr.trim().isNotEmpty()) {
            val lines = customNamesStr.trim().split("\n").map { it.trim() }.filter { it.isNotEmpty() }
            if (lines.isNotEmpty()) {
                var currentIndex = sp.getInt(keyNameIndex, 0)
                if (currentIndex >= lines.size) currentIndex = 0
                val line = lines[currentIndex]
                sp.edit().putInt(keyNameIndex, currentIndex + 1).apply()

                val parts = if (line.contains("|")) line.split("|") else line.split(" ")
                val fName = parts.getOrNull(0)?.trim() ?: "David"
                val lName = parts.getOrNull(1)?.trim() ?: "Smith"
                val gender = parts.getOrNull(2)?.trim()?.lowercase() ?: "male"
                return Triple(fName, lName, if (gender.startsWith("f")) "female" else "male")
            }
        }

        var currentIndex = sp.getInt(keyNameIndex, 0)
        if (currentIndex >= defaultNameList.size) currentIndex = 0
        val line = defaultNameList[currentIndex]
        sp.edit().putInt(keyNameIndex, currentIndex + 1).apply()

        val parts = if (line.contains("|")) line.split("|") else line.split(" ")
        val fName = parts.getOrNull(0)?.trim() ?: "David"
        val lName = parts.getOrNull(1)?.trim() ?: "Smith"
        val gender = parts.getOrNull(2)?.trim()?.lowercase() ?: "male"
        return Triple(fName, lName, if (gender.startsWith("f")) "female" else "male")
    }

    fun showPasswordMissingAlert() {
        tvResultStatus.text = "⚠️ Pass Set করুন!"
        Toast.makeText(this, "⚠️ স্থায়ী পাসওয়ার্ড সেট করা নেই! দয়া করে পাসওয়ার্ড সেট করুন।", Toast.LENGTH_LONG).show()
        showSavePasswordDialog()
    }

    private fun checkAndHandleAppUpdateKeyReset() {
        val sp = getSharedPreferences(prefName, Context.MODE_PRIVATE)
        val currentVersionCode = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                packageManager.getPackageInfo(packageName, 0).longVersionCode
            } else {
                @Suppress("DEPRECATION")
                packageManager.getPackageInfo(packageName, 0).versionCode.toLong()
            }
        } catch (e: Exception) { 1L }

        val savedVersionCode = sp.getLong(keyAppVersionCode, -1L)
        if (savedVersionCode != currentVersionCode) {
            sp.edit().putLong(keyAppVersionCode, currentVersionCode).apply()
        }
    }

    private fun showRcApiSettingDialog() {
        val builder = AlertDialog.Builder(this)
        val sp = getSharedPreferences(prefName, Context.MODE_PRIVATE)
        val currentApiKey = sp.getString(keyRcApiKey, "") ?: ""

        builder.setTitle("⚡ Set RC API Key")
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(50, 30, 50, 10)
        }

        val inputApiKey = EditText(this).apply {
            hint = "Enter RC API Key"
            setText(currentApiKey)
            setSingleLine()
            setPadding(0, 16, 0, 16)
        }
        container.addView(inputApiKey)
        builder.setView(container)

        builder.setPositiveButton("Save API Key", null)
        builder.setNegativeButton("Cancel", null)

        val dialog = builder.create()
        dialog.setOnShowListener {
            val saveButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            saveButton.setOnClickListener {
                val aKey = inputApiKey.text.toString().trim()
                if (aKey.length != 15 || !aKey.startsWith("RCHUBKEY", ignoreCase = true)) {
                    Toast.makeText(this, "❌ API Wrong!", Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }
                sp.edit().putString(keyRcApiKey, aKey).apply()
                Toast.makeText(this, "✅ RC API Key সফলভাবে সেভ করা হয়েছে।", Toast.LENGTH_SHORT).show()
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun checkAndRequestMandatoryPermissions() {
        val permissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.POST_NOTIFICATIONS)
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
        try { storagePermissionLauncher.launch(permissions) } catch (e: Exception) {}
    }

    private fun startBackgroundService() {
        try {
            val serviceIntent = Intent(this, OtpForegroundService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(serviceIntent)
            } else {
                startService(serviceIntent)
            }
        } catch (e: Exception) {}
    }

    fun getActiveApiBaseUrl(): String {
        return fixedRcBaseUrl.trimEnd('/')
    }

    private val apiUserAgent = "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36"

    fun readResponse(conn: HttpURLConnection): String {
        val stream = if (conn.responseCode >= 400) conn.errorStream else conn.inputStream
        return stream?.let { BufferedReader(InputStreamReader(it)).use { r -> r.readText() } } ?: ""
    }

    fun apiFailText(httpCode: Int, body: String): String {
        val msg = try { JSONObject(body).optString("message", "") } catch (e: Exception) { "" }
        return when (httpCode) {
            401 -> "Invalid API Key"
            403 -> if (msg.isNotEmpty()) msg else "API disabled / banned"
            404 -> if (msg.isNotEmpty()) msg else "Not found / Expired"
            503 -> "Service busy, retry"
            else -> if (msg.isNotEmpty()) "Error $httpCode: $msg" else "Error $httpCode"
        }
    }

    fun getActiveApiKey(): String {
        val sp = getSharedPreferences(prefName, Context.MODE_PRIVATE)
        return (sp.getString(keyRcApiKey, "") ?: "").trim()
    }

    private fun initViews() {
        drawerLayout = findViewById(R.id.drawer_layout)
        etRange = findViewById(R.id.et_range)
        tvResultStatus = findViewById(R.id.tv_result_status)
        tvOtpStatus = findViewById(R.id.tv_otp_status)

        etRange.isFocusable = true
        etRange.isFocusableInTouchMode = true
        etRange.inputType = InputType.TYPE_CLASS_TEXT

        val sp = getSharedPreferences(prefName, Context.MODE_PRIVATE)
        isAutoNumEnabled = true
        sheetModeType = sp.getInt(keySheetMode, 1)
        speedMultiplier = sp.getFloat(keySpeedMultiplier, 2.0f)

        updateVerificationMenuButtonText()

        val savedNumber = sp.getString(keyLastAllocatedNumber, "") ?: ""
        if (savedNumber.isNotEmpty()) {
            tvResultStatus.text = "Number: +$savedNumber"
        }

        val container = findViewById<FrameLayout>(R.id.webview_container)
        webView = WebView(this).apply {
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setLayerType(View.LAYER_TYPE_HARDWARE, null)
        }
        container.addView(webView)

        val savedPersistentRange = sp.getString(keyPersistentRange, "") ?: ""
        if (savedPersistentRange.isNotEmpty()) {
            etRange.setText(savedPersistentRange)
        } else {
            val savedRid = sp.getString(keySelectedRange, "") ?: ""
            if (savedRid.isNotEmpty()) {
                etRange.setText(savedRid)
            } else {
                etRange.setText("22467")
                sp.edit().putString(keyPersistentRange, "22467").apply()
            }
        }

        highlightActiveSheetModeButton()
    }

    fun updateVerificationMenuButtonText() {
        val sp = getSharedPreferences(prefName, Context.MODE_PRIVATE)
        val isEnabled = sp.getBoolean(keyCheckVerification, true)
        val btnCheck = findViewById<Button>(R.id.menu_check_toggle)
        btnCheck?.text = if (isEnabled) "🛡️ Check: ON" else "🛡️ Check: OFF"
    }

    private fun setupWebView() {
        webView.settings.apply {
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

        webView.addJavascriptInterface(WebAppInterface(this), "AndroidBridge")
        mobileUA = webView.settings.userAgentString

        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                setAcceptThirdPartyCookies(webView, true)
            }
        }

        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                if (url != null && (url.contains("limited.facebook.com/reg") || url.contains("facebook.com/reg") || url.contains("mreg") || url.contains("r.php"))) {
                    injectFastAutomationScript()
                }
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(webView: WebView?, filePathCallback: ValueCallback<Array<Uri>>?, fileChooserParams: FileChooserParams?): Boolean {
                fileUploadCallback?.onReceiveValue(null)
                fileUploadCallback = filePathCallback
                val intent = fileChooserParams?.createIntent() ?: Intent(Intent.ACTION_GET_CONTENT).apply {
                    type = "image/*"
                    addCategory(Intent.CATEGORY_OPENABLE)
                }
                try { fileChooserLauncher.launch(intent) } catch (e: Exception) { return false }
                return true
            }
        }

        webView.loadUrl(Z.FACEBOOK_MOBILE_URL)
    }

    private fun setupBackgroundWebView() {
        val container = findViewById<FrameLayout>(R.id.webview_container)
        bgWebView = WebView(this).apply {
            layoutParams = FrameLayout.LayoutParams(1, 1)
            alpha = 0f
            visibility = View.VISIBLE
        }
        container.addView(bgWebView)

        bgWebView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            userAgentString = mobileUA
            blockNetworkImage = false
            loadsImagesAutomatically = true
            cacheMode = WebSettings.LOAD_DEFAULT
        }

        bgWebView.addJavascriptInterface(BgCheckBridge(this), "BgCheckBridge")

        bgWebView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                if (isVerifyingNumber && currentTestingNumber.isNotEmpty()) {
                    injectBgIdentifyScript(currentTestingNumber)
                }
            }
        }
    }

    private fun setupTwoFaTab() {
        val container = findViewById<FrameLayout>(R.id.webview_container)
        val density = resources.displayMetrics.density

        twoFaTabContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setBackgroundColor(0xFF0F172A.toInt())
            elevation = 60f
            visibility = View.GONE
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding((12 * density).toInt(), (8 * density).toInt(), (12 * density).toInt(), (8 * density).toInt())
            setBackgroundColor(0xFF1E293B.toInt())
        }

        val tvTitle = TextView(this).apply {
            text = "🛡️ 2FA Auto-Setup Tab"
            setTextColor(0xFF38BDF8.toInt())
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        header.addView(tvTitle)

        val btnClose = TextView(this).apply {
            text = "✕ Close Tab"
            setTextColor(0xFFEF4444.toInt())
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setPadding((10 * density).toInt(), 0, (6 * density).toInt(), 0)
            setOnClickListener {
                twoFaTabContainer.visibility = View.GONE
                twoFaWebView.stopLoading()
                twoFaWebView.loadUrl("about:blank")
            }
        }
        header.addView(btnClose)
        twoFaTabContainer.addView(header)

        twoFaWebView = WebView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setLayerType(View.LAYER_TYPE_HARDWARE, null)
        }
        twoFaTabContainer.addView(twoFaWebView)
        container.addView(twoFaTabContainer)

        twoFaWebView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            userAgentString = mobileUA
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
        }

        twoFaWebView.addJavascriptInterface(TwoFaBridge(this), "TwoFaBridge")

        twoFaWebView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                injectTwoFaFullAutomationScript()
            }
        }
    }

    @Keep
    class TwoFaBridge(private val activity: MainActivity) {
        @JavascriptInterface
        fun onKeyFound(secretKey: String) {
            activity.runOnUiThread { activity.handleTwoFaKeyExtracted(secretKey) }
        }

        @JavascriptInterface
        fun on2FaFinished() {
            activity.runOnUiThread {
                Toast.makeText(activity, "🎉 2FA Setup Completed Successfully!", Toast.LENGTH_LONG).show()
            }
        }

        @JavascriptInterface
        fun onMissingPassword() {
            activity.runOnUiThread {
                activity.showPasswordMissingAlert()
            }
        }
    }

    fun handleTwoFaKeyExtracted(secretKey: String) {
        try {
            val cleanKey = secretKey.trim().uppercase()
            val rawForTotp = cleanKey.replace(Regex("[\\s\\-]"), "")
            val otpCode = generateTOTP(rawForTotp)

            getSharedPreferences(prefName, Context.MODE_PRIVATE).edit().putString(keyLast2FaSecret, cleanKey).apply()

            copyToClipboard("2FA_SECRET", cleanKey)
            Toast.makeText(this, "Key: $cleanKey\nCode: $otpCode", Toast.LENGTH_SHORT).show()
            twoFaWebView.evaluateJavascript("window.generatedTotpCode = '$otpCode';", null)
        } catch (e: Exception) {}
    }

    private fun injectTwoFaFullAutomationScript() {
        val sp = getSharedPreferences(prefName, Context.MODE_PRIVATE)
        val savedPass = sp.getString(keyPassword, "Secure@1234Pass") ?: "Secure@1234Pass"

        val script = """
            (function() {
                if (window.twoFaRunnerActive) return;
                window.twoFaRunnerActive = true;

                var state = { profile: false, pass: false, method: false, key: false, enter: false, code: false, done: false };

                function setVal(el, val) {
                    var s = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value')?.set || Object.getOwnPropertyDescriptor(Object.getPrototypeOf(el), 'value')?.set;
                    if (s) s.call(el, val); else el.value = val;
                    el.dispatchEvent(new Event('input', { bubbles: true }));
                    el.dispatchEvent(new Event('change', { bubbles: true }));
                }

                function clickBtn(reg) {
                    var btns = document.querySelectorAll('button, div[role="button"], input[type="submit"]');
                    for (var i = 0; i < btns.length; i++) {
                        var t = (btns[i].innerText || btns[i].value || btns[i].getAttribute('aria-label') || '').trim();
                        if (reg.test(t) && btns[i].offsetWidth > 0) { btns[i].click(); return true; }
                    }
                    return false;
                }

                function findReal2FaSecretKey() {
                    var bodyText = document.body ? (document.body.innerText || '') : '';
                    var copyKeyIdx = bodyText.indexOf("copy the key");
                    if (copyKeyIdx === -1) copyKeyIdx = bodyText.indexOf("QR code");
                    if (copyKeyIdx === -1) copyKeyIdx = bodyText.indexOf("স্ক্যান করতে পারছেন না");

                    if (copyKeyIdx !== -1) {
                        var segment = bodyText.substring(copyKeyIdx, copyKeyIdx + 450);
                        var match = segment.match(/\b([A-Z2-7]{4}[\s\-]+[A-Z2-7]{4}[\s\-]+[A-Z2-7]{4}[\s\-]+[A-Z2-7]{4}[\s\-]+[A-Z2-7]{4}[\s\-]+[A-Z2-7]{4}[\s\-]+[A-Z2-7]{4}[\s\-]+[A-Z2-7]{4})\b/i);
                        if (match && match[1]) {
                            return match[1].trim();
                        }
                    }
                    return null;
                }

                function twoFaLoop() {
                    var body = document.body ? (document.body.innerText || '') : '';

                    if (!state.profile) {
                        var rows = document.querySelectorAll('div[role="listitem"] div[role="button"], div[role="button"][tabindex="0"]');
                        for (var i = 0; i < rows.length; i++) {
                            var rText = (rows[i].innerText || '').toLowerCase();
                            if (rText.includes('facebook') || rows[i].querySelector('img')) {
                                state.profile = true;
                                rows[i].click();
                                return;
                            }
                        }
                    }

                    var passInput = document.querySelector('input[type="password"]');
                    if (passInput && passInput.offsetWidth > 0 && !state.pass) {
                        state.pass = true;
                        setVal(passInput, "$savedPass");
                        setTimeout(function() { clickBtn(/Continue|চালিয়ে যান|Submit|নিশ্চিত|Lanjutkan/i); }, 400);
                        return;
                    }

                    if ((body.includes("Authentication app") || body.includes("প্রমাণীকরণ অ্যাপ") || body.includes("Aplikasi autentikasi")) && !state.method) {
                        state.method = true;
                        var rad = document.querySelector('input[type="radio"]');
                        if (rad) { rad.click(); rad.checked = true; rad.dispatchEvent(new Event('change', { bubbles: true })); }
                        setTimeout(function() { clickBtn(/Continue|Next|চালিয়ে যান|পরবর্তী|Lanjutkan/i); }, 400);
                        return;
                    }

                    if ((body.includes("copy the key") || body.includes("Scan this barcode") || body.includes("QR code") || body.includes("স্ক্যান করতে পারছেন না")) && !state.key) {
                        var realKey = findReal2FaSecretKey();
                        if (realKey) {
                            state.key = true;
                            if (window.TwoFaBridge) {
                                window.TwoFaBridge.onKeyFound(realKey);
                            }
                            setTimeout(function() {
                                if (clickBtn(/Enter code|Next|কোড লিখুন|পরবর্তী|Continue|চালিয়ে যান|Lanjutkan/i)) {
                                    state.enter = true;
                                }
                            }, 600);
                            return;
                        }
                    }

                    if (window.generatedTotpCode && !state.code) {
                        var inputs = document.querySelectorAll('input[type="text"], input[inputmode="numeric"], input[name*="code"], input[placeholder*="6"]');
                        var codeInput = null;
                        for (var j = 0; j < inputs.length; j++) {
                            var inp = inputs[j];
                            if (inp.offsetWidth > 0 && !inp.closest('form')?.querySelector('input[type="password"]')) {
                                codeInput = inp;
                                break;
                            }
                        }
                        if (codeInput) {
                            state.code = true;
                            setVal(codeInput, window.generatedTotpCode);
                            setTimeout(function() {
                                clickBtn(/Next|Continue|চালিয়ে যান|পরবর্তী|Submit|নিশ্চিত|Lanjutkan|Confirm/i);
                            }, 500);
                            return;
                        }
                    }

                    if (!state.done) {
                        if (clickBtn(/^Done$|^সম্পন্ন$|^সমাপ্ত$|^Selesai$/i)) {
                            state.done = true;
                            if (window.TwoFaBridge && typeof window.TwoFaBridge.on2FaFinished === 'function') {
                                window.TwoFaBridge.on2FaFinished();
                            }
                        }
                    }
                }

                setInterval(twoFaLoop, 400);
                twoFaLoop();
            })();
        """.trimIndent()
        twoFaWebView.evaluateJavascript(script, null)
    }

    fun makeRoundedBg(fillColor: Int, strokeColor: Int, radiusDp: Float, strokeWidthDp: Float = 1f): GradientDrawable {
        val density = resources.displayMetrics.density
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusDp * density
            setColor(fillColor)
            if (strokeWidthDp > 0f && strokeColor != 0) {
                setStroke((strokeWidthDp * density).toInt().coerceAtLeast(1), strokeColor)
            }
        }
    }

    private fun showRangePickerDialog() {
        val density = resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density).toInt()

        val rootContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = makeRoundedBg(0xFF0B1120.toInt(), 0xFF1E293B.toInt(), 18f, 1.2f)
            setPadding(dp(14), dp(14), dp(14), dp(14))
        }

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(10))
        }

        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        val tvTitle = TextView(this).apply {
            text = "🔥 Live Traffic Ranges"
            setTextColor(0xFFF8FAFC.toInt())
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
        }
        titleCol.addView(tvTitle)

        val tvBalance = TextView(this).apply {
            text = "💰 Balance: Checking..."
            setTextColor(0xFF34D399.toInt())
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, dp(2), 0, 0)
        }
        titleCol.addView(tvBalance)
        headerRow.addView(titleCol)

        val btnRefresh = TextView(this).apply {
            text = "↻"
            setTextColor(0xFF38BDF8.toInt())
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = makeRoundedBg(0xFF132238.toInt(), 0xFF1E3A5F.toInt(), 10f, 1f)
            layoutParams = LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginEnd = dp(8) }
        }
        headerRow.addView(btnRefresh)

        val btnClose = TextView(this).apply {
            text = "✕"
            setTextColor(0xFFF87171.toInt())
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = makeRoundedBg(0xFF28151E.toInt(), 0xFF4C1D24.toInt(), 10f, 1f)
            layoutParams = LinearLayout.LayoutParams(dp(34), dp(34))
        }
        headerRow.addView(btnClose)
        rootContainer.addView(headerRow)

        val tabContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = makeRoundedBg(0xFF111827.toInt(), 0xFF1F2937.toInt(), 12f, 1f)
            setPadding(dp(4), dp(4), dp(4), dp(4))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(10)
            }
        }

        val tabHot = TextView(this).apply {
            text = "🔥 Hot"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(8))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val tabLive = TextView(this).apply {
            text = "📡 Live"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(8))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val tabAll = TextView(this).apply {
            text = "📋 All FB"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(8))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        tabContainer.addView(tabHot)
        tabContainer.addView(tabLive)
        tabContainer.addView(tabAll)
        rootContainer.addView(tabContainer)

        val etSearch = EditText(this).apply {
            hint = "🔍 Search range (e.g. 26134, ETH)..."
            setHintTextColor(0xFF64748B.toInt())
            setTextColor(0xFFF1F5F9.toInt())
            textSize = 13f
            isSingleLine = true
            background = makeRoundedBg(0xFF111827.toInt(), 0xFF283548.toInt(), 10f, 1f)
            setPadding(dp(12), dp(9), dp(12), dp(9))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(8)
            }
        }
        rootContainer.addView(etSearch)

        val statusRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), 0, dp(2), dp(8))
        }
        val progressBar = ProgressBar(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(16), dp(16)).apply { marginEnd = dp(8) }
            indeterminateTintList = ColorStateList.valueOf(0xFF38BDF8.toInt())
        }
        val tvStatus = TextView(this).apply {
            text = "Connecting to RC API..."
            setTextColor(0xFF94A3B8.toInt())
            textSize = 11.5f
        }
        statusRow.addView(progressBar)
        statusRow.addView(tvStatus)
        rootContainer.addView(statusRow)

        val rvRanges = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(330))
            clipToPadding = false
        }
        rootContainer.addView(rvRanges)

        val dialog = AlertDialog.Builder(this)
            .setView(rootContainer)
            .create()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)

        btnClose.setOnClickListener { dialog.dismiss() }

        val sp = getSharedPreferences(prefName, Context.MODE_PRIVATE)
        val selectedRid = sp.getString(keySelectedRange, "22467") ?: "22467"
        val apiKey = getActiveApiKey()
        val baseUrl = getActiveApiBaseUrl()

        var activeTab = 0
        var fullItemsForTab = listOf<TerminalRangeItem>()

        fun updateTabUI() {
            val tabs = listOf(tabHot, tabLive, tabAll)
            for (i in tabs.indices) {
                if (i == activeTab) {
                    tabs[i].background = makeRoundedBg(0xFF0EA5E9.toInt(), 0xFF38BDF8.toInt(), 9f, 1f)
                    tabs[i].setTextColor(0xFFFFFFFF.toInt())
                } else {
                    tabs[i].background = null
                    tabs[i].setTextColor(0xFF94A3B8.toInt())
                }
            }
        }

        fun applyFilterAndRender(query: String) {
            val q = query.trim().lowercase()
            val filtered = if (q.isEmpty()) {
                fullItemsForTab
            } else {
                fullItemsForTab.filter {
                    it.rangeRaw.lowercase().contains(q) ||
                    it.rid.lowercase().contains(q) ||
                    it.tag.lowercase().contains(q)
                }
            }
            rvRanges.adapter = TerminalRangeAdapter(filtered, selectedRid) { item ->
                etRange.setText(item.rid)
                savePersistentRange(item.rid)
                sp.edit().putString(keySelectedRange, item.rid).apply()
                dialog.dismiss()
                Toast.makeText(this, "✅ Selected: ${item.rangeRaw}", Toast.LENGTH_SHORT).show()
            }
            val tabLabel = when (activeTab) {
                0 -> "Hot FB"
                1 -> "Live Access"
                else -> "All FB"
            }
            tvStatus.text = if (filtered.isEmpty()) "No ranges found in $tabLabel" else "Showing ${filtered.size} $tabLabel ranges • Tap to select"
        }

        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                applyFilterAndRender(s?.toString() ?: "")
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        fun loadRangesForTab(tabIndex: Int) {
            activeTab = tabIndex
            updateTabUI()
            progressBar.visibility = View.VISIBLE
            tvStatus.text = "Fetching live data from API..."

            if (apiKey.isEmpty()) {
                progressBar.visibility = View.GONE
                tvBalance.text = "⚠️ API Key Not Set"
                tvBalance.setTextColor(0xFFFBBF24.toInt())
                val fallback = listOf("22467", "26134", "22809", "23480", "6281", "1202", "44740", "88017").map {
                    TerminalRangeItem("${it}XXX", it, tag = "Preset")
                }
                fullItemsForTab = fallback
                applyFilterAndRender(etSearch.text.toString())
                tvStatus.text = "⚠️ Set RC API Key from Menu for live traffic"
                return
            }

            Thread {
                val loaded = mutableListOf<TerminalRangeItem>()
                var errorMessage = ""

                try {
                    when (tabIndex) {
                        0 -> {
                            val url = "$baseUrl/hot-ranges?service=facebook&limit=50"
                            val conn = URL(url).openConnection() as HttpURLConnection
                            conn.requestMethod = "GET"
                            conn.setRequestProperty("mauthapi", apiKey)
                            conn.setRequestProperty("Accept", "application/json")
                            conn.setRequestProperty("User-Agent", apiUserAgent)
                            conn.connectTimeout = 8000
                            conn.readTimeout = 10000
                            val code = conn.responseCode
                            val body = readResponse(conn)
                            conn.disconnect()

                            if (code == 200 && body.trimStart().startsWith("{")) {
                                val data = JSONObject(body).optJSONObject("data")
                                val arr = data?.optJSONArray("ranges")
                                if (arr != null) {
                                    for (i in 0 until arr.length()) {
                                        val obj = arr.optJSONObject(i) ?: continue
                                        val raw = obj.optString("range", "").trim()
                                        if (raw.isEmpty()) continue
                                        val rid = raw.replace(Regex("X+$"), "").trim()
                                        val display = if (rid.all { it.isDigit() } && !raw.endsWith("X")) "${rid}XXX" else raw
                                        loaded.add(
                                            TerminalRangeItem(
                                                rangeRaw = display,
                                                rid = rid,
                                                rate = obj.optDouble("rate", 0.0),
                                                hits = obj.optInt("hits", 0),
                                                highTraffic = obj.optBoolean("high_traffic", false),
                                                lastAt = obj.optLong("last_at", 0L),
                                                tag = "FB Hot"
                                            )
                                        )
                                    }
                                }
                            } else {
                                errorMessage = apiFailText(code, body)
                            }
                        }
                        1 -> {
                            val conn = URL("$baseUrl/liveaccess").openConnection() as HttpURLConnection
                            conn.requestMethod = "GET"
                            conn.setRequestProperty("mauthapi", apiKey)
                            conn.setRequestProperty("Accept", "application/json")
                            conn.setRequestProperty("User-Agent", apiUserAgent)
                            conn.connectTimeout = 8000
                            conn.readTimeout = 10000
                            val code = conn.responseCode
                            val body = readResponse(conn)
                            conn.disconnect()

                            if (code == 200 && body.trimStart().startsWith("{")) {
                                val services = JSONObject(body).optJSONObject("data")?.optJSONArray("services")
                                if (services != null) {
                                    val seen = HashSet<String>()
                                    for (i in 0 until services.length()) {
                                        val item = services.optJSONObject(i) ?: continue
                                        val sid = item.optString("sid", "")
                                        val sName = item.optString("service_name", "")
                                        val label = sid.ifEmpty { sName }
                                        val lower = label.lowercase()
                                        val isFb = lower.contains("fb") || lower.contains("facebook") || lower.contains("fblite")
                                        if (!isFb) continue

                                        val lastAt = item.optLong("last_at", 0L)
                                        val ranges = item.optJSONArray("ranges") ?: continue
                                        for (r in 0 until ranges.length()) {
                                            val raw = ranges.optString(r, "").trim()
                                            if (raw.isEmpty()) continue
                                            val rid = raw.replace(Regex("X+$"), "").trim()
                                            if (seen.add(rid)) {
                                                val display = if (rid.all { it.isDigit() } && !raw.endsWith("X")) "${rid}XXX" else raw
                                                loaded.add(
                                                    TerminalRangeItem(
                                                        rangeRaw = display,
                                                        rid = rid,
                                                        highTraffic = true,
                                                        lastAt = lastAt,
                                                        tag = label.ifEmpty { "Facebook" }
                                                    )
                                                )
                                            }
                                        }
                                    }
                                }
                            } else {
                                errorMessage = apiFailText(code, body)
                            }
                        }
                        else -> {
                            val conn = URL("$baseUrl/ranges?service=facebook").openConnection() as HttpURLConnection
                            conn.requestMethod = "GET"
                            conn.setRequestProperty("mauthapi", apiKey)
                            conn.setRequestProperty("Accept", "application/json")
                            conn.setRequestProperty("User-Agent", apiUserAgent)
                            conn.connectTimeout = 8000
                            conn.readTimeout = 10000
                            val code = conn.responseCode
                            val body = readResponse(conn)
                            conn.disconnect()

                            if (code == 200 && body.trimStart().startsWith("{")) {
                                val arr = JSONObject(body).optJSONObject("data")?.optJSONArray("ranges")
                                if (arr != null) {
                                    for (i in 0 until arr.length()) {
                                        val obj = arr.optJSONObject(i) ?: continue
                                        val raw = obj.optString("range", "").trim()
                                        if (raw.isEmpty()) continue
                                        val rid = raw.replace(Regex("X+$"), "").trim()
                                        val display = if (rid.all { it.isDigit() } && !raw.endsWith("X")) "${rid}XXX" else raw
                                        loaded.add(
                                            TerminalRangeItem(
                                                rangeRaw = display,
                                                rid = rid,
                                                rate = obj.optDouble("rate", 0.0),
                                                hits = obj.optInt("hits", 0),
                                                highTraffic = obj.optBoolean("high_traffic", false),
                                                tag = "FB Range"
                                            )
                                        )
                                    }
                                }
                            } else {
                                errorMessage = apiFailText(code, body)
                            }
                        }
                    }
                } catch (e: Exception) {
                    errorMessage = "Network error"
                }

                runOnUiThread {
                    if (!dialog.isShowing) return@runOnUiThread
                    progressBar.visibility = View.GONE
                    if (loaded.isEmpty() && errorMessage.isNotEmpty()) {
                        fullItemsForTab = emptyList()
                        applyFilterAndRender(etSearch.text.toString())
                        tvStatus.text = "❌ $errorMessage"
                    } else {
                        fullItemsForTab = loaded
                        applyFilterAndRender(etSearch.text.toString())
                    }
                }
            }.start()
        }

        if (apiKey.isNotEmpty()) {
            Thread {
                try {
                    val conn = URL("$baseUrl/balance").openConnection() as HttpURLConnection
                    conn.requestMethod = "GET"
                    conn.setRequestProperty("mauthapi", apiKey)
                    conn.setRequestProperty("Accept", "application/json")
                    conn.setRequestProperty("User-Agent", apiUserAgent)
                    conn.connectTimeout = 6000
                    conn.readTimeout = 6000
                    val code = conn.responseCode
                    val body = readResponse(conn)
                    conn.disconnect()
                    if (code == 200 && body.trimStart().startsWith("{")) {
                        val d = JSONObject(body).optJSONObject("data")
                        if (d != null) {
                            val bal = d.optDouble("balance", 0.0)
                            val cur = d.optString("currency", "TK")
                            val tot = d.optInt("total_otps", 0)
                            runOnUiThread {
                                if (dialog.isShowing) {
                                    tvBalance.text = "💰 $bal $cur • $tot OTPs"
                                }
                            }
                        }
                    }
                } catch (_: Exception) {}
            }.start()
        }

        tabHot.setOnClickListener { loadRangesForTab(0) }
        tabLive.setOnClickListener { loadRangesForTab(1) }
        tabAll.setOnClickListener { loadRangesForTab(2) }
        btnRefresh.setOnClickListener { loadRangesForTab(activeTab) }

        dialog.show()
        loadRangesForTab(0)
    }
   @Keep
    class BgCheckBridge(private val activity: MainActivity) {
        @JavascriptInterface
        fun onCheckResult(isFresh: Boolean, number: String) {
            activity.runOnUiThread { activity.handleBgVerificationResult(isFresh, number) }
        }
    }

    private fun injectBgIdentifyScript(phoneNumber: String) {
        val script = """
            (function() {
                var exactNotFound = "the phone number or email address that you've entered doesn't match an account.";
                var partialNotFound = "doesn't match an account";

                function checkStatus() {
                    var bodyText = document.body ? (document.body.innerText || '').toLowerCase() : '';
                    if (bodyText.indexOf(exactNotFound) !== -1 || bodyText.indexOf(partialNotFound) !== -1) {
                        if (window.BgCheckBridge && !window.bgReported) {
                            window.bgReported = true;
                            window.BgCheckBridge.onCheckResult(true, "$phoneNumber");
                        }
                        return true;
                    }

                    if (window.bgHasSubmitted) {
                        if (bodyText.indexOf("choose a way to log in") !== -1 ||
                            bodyText.indexOf("send code via") !== -1 ||
                            bodyText.indexOf("we found") !== -1 ||
                            bodyText.indexOf("enter your password") !== -1 ||
                            (bodyText.indexOf("identify") === -1 && document.querySelector('input[type="password"]'))) {
                            if (window.BgCheckBridge && !window.bgReported) {
                                window.bgReported = true;
                                window.BgCheckBridge.onCheckResult(false, "$phoneNumber");
                            }
                            return true;
                        }
                    }
                    return false;
                }

                if (checkStatus()) return;

                var input = document.querySelector('input[name="email"]') || document.querySelector('input[type="text"]') || document.querySelector('input[type="tel"]') || document.querySelector('input#identify_email');

                if (input && !window.bgHasSubmitted) {
                    window.bgHasSubmitted = true;
                    input.value = "$phoneNumber";
                    input.dispatchEvent(new Event('input', { bubbles: true }));
                    input.dispatchEvent(new Event('change', { bubbles: true }));

                    var submitBtn = document.querySelector('button[type="submit"]') || document.querySelector('input[type="submit"]') || document.querySelector('#did_submit') || document.querySelector('button[name="did_submit"]');
                    if (submitBtn) { submitBtn.click(); } else { var f = input.closest('form'); if (f) f.submit(); }

                    var fastCheck = setInterval(function() {
                        if (checkStatus()) clearInterval(fastCheck);
                    }, 50);
                }
            })();
        """.trimIndent()
        bgWebView.evaluateJavascript(script, null)
    }

    fun handleBgVerificationResult(isFresh: Boolean, number: String) {
        if (!isVerifyingNumber || number != currentTestingNumber) return
        cancelBgVerifyTimeout()

        if (isFresh) {
            isVerifyingNumber = false
            isAllocatingNumber = false
            currentTestingNumber = ""

            bgWebView.stopLoading()
            bgWebView.loadUrl("about:blank")

            tvResultStatus.text = "Number: +$number (Fresh)"
            Toast.makeText(this, "✅ Fresh: +$number", Toast.LENGTH_SHORT).show()

            getSharedPreferences(prefName, Context.MODE_PRIVATE).edit().putString(keyLastAllocatedNumber, number).apply()

            OtpManager.addNumber(this, number, currentTestingRid)
            copyToClipboard("FB_NUMBER", number)
            injectNumberToWebView(number)

            startOtpPolling(getActiveApiKey(), getActiveApiBaseUrl(), number)
        } else {
            tvResultStatus.text = "Used: +$number (Checking Next...)"
            bgWebView.stopLoading()
            bgWebView.loadUrl("about:blank")

            val handler = Handler(Looper.getMainLooper())
            bgVerifyTimeoutHandler = handler
            val retry = Runnable {
                isAllocatingNumber = false
                isVerifyingNumber = false
                currentTestingNumber = ""
                val sp = getSharedPreferences(prefName, Context.MODE_PRIVATE)
                val range = etRange.text.toString().trim().ifEmpty {
                    sp.getString(keyPersistentRange, "") ?: sp.getString(keySelectedRange, "22467") ?: "22467"
                }
                executeNumberAllocation(if (range.isNotEmpty()) range else currentTestingRid)
            }
            bgRetryRunnable = retry
            handler.postDelayed(retry, 300)
        }
    }

    private fun cancelBgVerifyTimeout() {
        bgVerifyTimeoutRunnable?.let { bgVerifyTimeoutHandler?.removeCallbacks(it) }
        bgRetryRunnable?.let { bgVerifyTimeoutHandler?.removeCallbacks(it) }
        bgVerifyTimeoutRunnable = null
        bgRetryRunnable = null
        bgVerifyTimeoutHandler = null
    }

    @Keep
    class WebAppInterface(private val activity: MainActivity) {
        @JavascriptInterface
        fun requestAutoNumber() {
            activity.runOnUiThread {
                if (activity.isFbAutomationFlowActive && activity.isAutoNumEnabled && !activity.isAllocatingNumber && !activity.isVerifyingNumber) {
                    activity.fetchNumberFromSelectedRangeForAuto()
                }
            }
        }

        @JavascriptInterface
        fun submit2FaSecret(secretKey: String) {
            activity.runOnUiThread { activity.handleAuto2FaGeneration(secretKey) }
        }

        @JavascriptInterface
        fun notifyMissingPassword() {
            activity.runOnUiThread { activity.showPasswordMissingAlert() }
        }
    }

    private fun handleAuto2FaGeneration(secret: String) {
        try {
            val cleanSecret = secret.replace(Regex("[\\s\\-]"), "").trim().uppercase()
            val otpCode = generateTOTP(cleanSecret)
            Toast.makeText(this, "2FA Code: $otpCode", Toast.LENGTH_LONG).show()

            val script = """
                (function() {
                    var codeInputs = document.querySelectorAll('input[name="code"], input[id*="code"], input[type="text"], input[inputmode="numeric"]');
                    for(var i=0; i<codeInputs.length; i++) {
                        var inp = codeInputs[i];
                        if(inp.offsetWidth > 0 && inp.offsetHeight > 0) {
                            var setter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, "value").set;
                            setter.call(inp, "$otpCode");
                            inp.dispatchEvent(new Event('input', { bubbles: true }));
                            inp.dispatchEvent(new Event('change', { bubbles: true }));
                            break;
                        }
                    }
                })();
            """.trimIndent()
            webView.evaluateJavascript(script, null)
        } catch (e: Exception) {}
    }

    private fun generateTOTP(base32Secret: String): String {
        val key = decodeBase32(base32Secret)
        val timeStep = System.currentTimeMillis() / 1000L / 30L
        val data = ByteBuffer.allocate(8).putLong(timeStep).array()
        val mac = Mac.getInstance("HmacSHA1")
        mac.init(SecretKeySpec(key, "RAW"))
        val hash = mac.doFinal(data)
        val offset = hash[hash.size - 1].toInt() and 0xF
        val binary = ((hash[offset].toInt() and 0x7F) shl 24) or
                ((hash[offset + 1].toInt() and 0xFF) shl 16) or
                ((hash[offset + 2].toInt() and 0xFF) shl 8) or
                (hash[offset + 3].toInt() and 0xFF)
        val otp = binary % 1000000
        return String.format("%06d", otp)
    }

    private fun decodeBase32(secret: String): ByteArray {
        val base32Chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
        val cleanSecret = secret.trim().replace("=", "").replace(Regex("[^A-Z2-7]"), "")
        val bytes = ByteArray(cleanSecret.length * 5 / 8)
        var buffer = 0
        var next = 0
        var bitsLeft = 0
        for (c in cleanSecret.toCharArray()) {
            val value = base32Chars.indexOf(c)
            if (value < 0) continue
            buffer = (buffer shl 5) or value
            bitsLeft += 5
            if (bitsLeft >= 8) {
                bytes[next++] = ((buffer shr (bitsLeft - 8)) and 0xFF).toByte()
                bitsLeft -= 8
            }
        }
        return bytes
    }

    private fun injectFastAutomationScript() {
        val random = java.util.Random()
        val sp = getSharedPreferences(prefName, Context.MODE_PRIVATE)

        val (fName, lName, genderType) = getNextNameFromStore()
        val genderValue = if (genderType == "female") "1" else "2"

        val birthYear = 1996 + random.nextInt(8)
        val birthMonth = 1 + random.nextInt(12)
        val birthDay = 1 + random.nextInt(28)
        val savedPass = sp.getString(keyPassword, "") ?: ""

        val dynamicSpeedInterval = (120.0 / speedMultiplier.toDouble()).toInt().coerceIn(30, 2000)
        val stepClickDelay = (60.0 / speedMultiplier.toDouble()).toInt().coerceIn(10, 1500)

        val script = """
            (function() {
                if (window.fbAutoRunnerStarted) return;
                window.fbAutoRunnerStarted = true;

                function setVal(element, value) {
                    var valueSetter = Object.getOwnPropertyDescriptor(element, 'value')?.set || Object.getOwnPropertyDescriptor(Object.getPrototypeOf(element), 'value')?.set;
                    if (valueSetter) valueSetter.call(element, value); else element.value = value;
                    element.dispatchEvent(new Event('input', { bubbles: true }));
                    element.dispatchEvent(new Event('change', { bubbles: true }));
                }

                function triggerNext() {
                    var selectors = ['button[type="submit"]', 'input[type="submit"]', 'button[data-sigil*="submit"]', 'button[data-sigil*="next"]', 'div[role="button"][data-sigil*="next"]', 'button[class*="submit"]', 'button[class*="next"]'];
                    for (var s = 0; s < selectors.length; s++) {
                        var buttons = document.querySelectorAll(selectors[s]);
                        for (var i = 0; i < buttons.length; i++) {
                            var b = buttons[i];
                            if (b.offsetWidth > 0 && b.offsetHeight > 0) {
                                var text = (b.innerText || b.value || b.getAttribute('aria-label') || '').trim().toLowerCase();
                                if (text.includes('next') || text.includes('sign up') || text.includes('পরবর্তী') || text.includes('সাইন আপ') || text.includes('continue')) {
                                    b.click(); return true;
                                }
                            }
                        }
                    }
                    return false;
                }

                var done = { name: false, birthday: false, phoneReq: false, phoneNext: false, gender: false, pass: false };

                function stepRunner() {
                    var phoneInputTarget = document.querySelector('input[name="reg_email__"]') || document.querySelector('input[type="tel"]');
                    if (phoneInputTarget && !document.getElementById('rc_phone_secure_overlay')) {
                        var parentDiv = phoneInputTarget.closest('div[role="group"]') || phoneInputTarget.parentElement;
                        if (parentDiv) {
                            parentDiv.style.position = 'relative';
                            var overlay = document.createElement('div');
                            overlay.id = 'rc_phone_secure_overlay';
                            overlay.style.position = 'absolute';
                            overlay.style.top = '0';
                            overlay.style.left = '0';
                            overlay.style.width = '100%';
                            overlay.style.height = '100%';
                            overlay.style.backgroundColor = '#111827';
                            overlay.style.color = '#38BDF8';
                            overlay.style.zIndex = '99999';
                            overlay.style.display = 'flex';
                            overlay.style.flexDirection = 'column';
                            overlay.style.alignItems = 'center';
                            overlay.style.justifyContent = 'center';
                            overlay.style.borderRadius = '8px';
                            overlay.style.fontWeight = 'bold';
                            overlay.style.fontSize = '13px';
                            overlay.innerHTML = '⚡ Auto Securing Phone Number...<br><span style="font-size:11px; color:#94A3B8; font-weight:normal;">🔒 Manual input is disabled</span>';
                            parentDiv.appendChild(overlay);
                        }
                    }

                    var fNameInput = document.querySelector('input[name="firstname"]') || document.querySelector('input[name="first_name"]');
                    var lNameInput = document.querySelector('input[name="lastname"]') || document.querySelector('input[name="last_name"]');
                    if (fNameInput && lNameInput && fNameInput.offsetWidth > 0 && !done.name) {
                        done.name = true;
                        setVal(fNameInput, "$fName"); setVal(lNameInput, "$lName");
                        setTimeout(function() { triggerNext(); }, $stepClickDelay);
                        return;
                    }

                    var year = document.querySelector('select[name="birthday_year"]') || document.querySelector('#year');
                    var month = document.querySelector('select[name="birthday_month"]') || document.querySelector('#month');
                    var day = document.querySelector('select[name="birthday_day"]') || document.querySelector('#day');
                    if (year && year.offsetWidth > 0 && !done.birthday) {
                        done.birthday = true;
                        year.value = '$birthYear'; month.value = '$birthMonth'; day.value = '$birthDay';
                        year.dispatchEvent(new Event('change', { bubbles: true }));
                        month.dispatchEvent(new Event('change', { bubbles: true }));
                        day.dispatchEvent(new Event('change', { bubbles: true }));
                        setTimeout(function() { triggerNext(); }, $stepClickDelay);
                        return;
                    }

                    var phoneInput = document.querySelector('input[name="reg_email__"]') || document.querySelector('input[type="tel"]');
                    if (phoneInput && phoneInput.offsetWidth > 0) {
                        if (phoneInput.value.length < 5 && !done.phoneReq) {
                            done.phoneReq = true;
                            if (window.AndroidBridge) window.AndroidBridge.requestAutoNumber();
                        } else if (phoneInput.value.length >= 6 && !done.phoneNext) {
                            done.phoneNext = true;
                            setTimeout(function() { triggerNext(); }, $stepClickDelay);
                        }
                        return;
                    }

                    var genderRadio = document.querySelector('input[name="sex"][value="$genderValue"]');
                    if (genderRadio && genderRadio.offsetWidth > 0 && !done.gender) {
                        done.gender = true;
                        genderRadio.click(); genderRadio.checked = true;
                        genderRadio.dispatchEvent(new Event('change', { bubbles: true }));
                        setTimeout(function() { triggerNext(); }, $stepClickDelay);
                        return;
                    }

                    var passInput = document.querySelector('input[type="password"]') || document.querySelector('input[name="reg_passwd__"]');
                    if (passInput && passInput.offsetWidth > 0 && !done.pass) {
                        var p = "$savedPass";
                        if (!p || p.trim() === "") {
                            if (window.AndroidBridge && !window.passAlertTriggered) {
                                window.passAlertTriggered = true;
                                window.AndroidBridge.notifyMissingPassword();
                            }
                            return;
                        }
                        if (passInput.value.length === 0) {
                            done.pass = true;
                            setVal(passInput, p);
                            setTimeout(function() { triggerNext(); }, $stepClickDelay);
                        }
                        return;
                    }
                }

                setInterval(stepRunner, $dynamicSpeedInterval);
                stepRunner();
            })();
        """.trimIndent()
        webView.evaluateJavascript(script, null)
    }

    private fun setupClickListeners() {
        findViewById<TextView>(R.id.btn_range_negara).setOnClickListener { showRangePickerDialog() }

        findViewById<TextView>(R.id.btn_fb).setOnClickListener {
            val sp = getSharedPreferences(prefName, Context.MODE_PRIVATE)
            val savedPass = sp.getString(keyPassword, "") ?: ""
            if (savedPass.trim().isEmpty()) {
                showPasswordMissingAlert()
                return@setOnClickListener
            }
            if (isAllocatingNumber || isVerifyingNumber) {
                Toast.makeText(this, "Number operation in progress...", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            isFbAutomationFlowActive = true
            webView.loadUrl(Z.FACEBOOK_REG_URL)
            Toast.makeText(this, "🚀 FB Automation Started (Speed: ${speedMultiplier}x)", Toast.LENGTH_SHORT).show()
        }

        findViewById<TextView>(R.id.btn_mbasic).setOnClickListener { webView.loadUrl(Z.FACEBOOK_MBASIC_URL) }

        findViewById<TextView>(R.id.btn_uid).setOnClickListener {
            val cookies = CookieManager.getInstance().getCookie(Z.FACEBOOK_ROOT_URL)
            if (!cookies.isNullOrEmpty()) {
                val matcher = Pattern.compile("c_user=(\\d+)").matcher(cookies)
                if (matcher.find()) {
                    val uid = matcher.group(1) ?: ""
                    copyToClipboard("UID", uid)
                    Toast.makeText(this, "UID Copied: $uid", Toast.LENGTH_SHORT).show()
                } else Toast.makeText(this, "UID পাওয়া যায়নি", Toast.LENGTH_SHORT).show()
            } else Toast.makeText(this, "কোনো কুকিজ নেই", Toast.LENGTH_SHORT).show()
        }

        findViewById<TextView>(R.id.btn_cookies).setOnClickListener {
            val cookies = CookieManager.getInstance().getCookie(Z.FACEBOOK_ROOT_URL)
            if (!cookies.isNullOrEmpty()) {
                copyToClipboard("Cookies", cookies)
                Toast.makeText(this, "Cookies Copied!", Toast.LENGTH_SHORT).show()
            } else Toast.makeText(this, "কোনো কুকিজ নেই!", Toast.LENGTH_SHORT).show()
        }

        findViewById<TextView>(R.id.btn_delete).setOnClickListener {
            cancelBgVerifyTimeout()
            stopOtpPolling()
            stopMailModOtpPolling()
            isVerifyingNumber = false
            isAllocatingNumber = false
            isFbAutomationFlowActive = false
            currentTestingNumber = ""

            CookieManager.getInstance().apply { removeAllCookies(null); flush() }

            webView.apply { clearCache(true); clearFormData(); clearHistory(); loadUrl(Z.FACEBOOK_MOBILE_URL) }
            bgWebView.apply { stopLoading(); clearCache(true); clearFormData(); clearHistory(); loadUrl("about:blank") }

            twoFaTabContainer.visibility = View.GONE
            twoFaWebView.apply { stopLoading(); clearCache(true); clearFormData(); clearHistory(); loadUrl("about:blank") }

            tvResultStatus.text = "Result: Ready"
            tvOtpStatus.text = "OTP: -"
            Toast.makeText(this, "App Session Cleared!", Toast.LENGTH_SHORT).show()
        }

        findViewById<TextView>(R.id.btn_menu).setOnClickListener { drawerLayout.openDrawer(Gravity.START) }
        findViewById<ImageView>(R.id.btn_refresh_web)?.setOnClickListener { webView.reload(); Toast.makeText(this, "Refreshed", Toast.LENGTH_SHORT).show() }

        val btnPass = findViewById<TextView>(R.id.btn_pass)
        btnPass.setOnClickListener {
            val sp = getSharedPreferences(prefName, Context.MODE_PRIVATE)
            val savedPass = sp.getString(keyPassword, "") ?: ""
            if (savedPass.isNotEmpty()) {
                copyToClipboard("Password", savedPass)
                Toast.makeText(this, "Password Copied!", Toast.LENGTH_SHORT).show()
            } else {
                showPasswordMissingAlert()
            }
        }
        btnPass.setOnLongClickListener { showSavePasswordDialog(); true }

        findViewById<TextView>(R.id.btn_2fa_link).setOnClickListener { openTwoFaAutomationTab() }
        findViewById<TextView>(R.id.btn_2fa_gen).setOnClickListener { generate2faFromClipboard() }
        findViewById<TextView>(R.id.btn_mail)?.setOnClickListener { webView.loadUrl(Z.FACEBOOK_CONTACT_POINTS_URL) }
        findViewById<TextView>(R.id.btn_mail_r)?.setOnClickListener { processNextMailModAndFetchOtp() }
        findViewById<ImageView>(R.id.btn_speed_gear)?.setOnClickListener { showSpeedGearDialog() }

        val btnThemeToggle = findViewById<TextView>(R.id.btn_theme_toggle_sun_moon)
        btnThemeToggle.text = if (AppCompatDelegate.getDefaultNightMode() == AppCompatDelegate.MODE_NIGHT_YES) "☀️ Light Mode (Sun)" else "🌙 Dark Mode (Moon)"
        btnThemeToggle.setOnClickListener {
            if (AppCompatDelegate.getDefaultNightMode() == AppCompatDelegate.MODE_NIGHT_YES) {
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
            } else {
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
            }
            recreate()
        }

        findViewById<Button>(R.id.btn_fetch_range).setOnClickListener {
            val inputVal = etRange.text.toString().trim()
            if (inputVal.isEmpty()) {
                Toast.makeText(this, "❌ অনুগ্রহ করে রেঞ্জ কোড লিখুন!", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            savePersistentRange(inputVal)
            executeNumberAllocation(inputVal)
        }

        findViewById<Button>(R.id.btn_sheet_save).setOnClickListener { executeSheetSaveByMode() }
        findViewById<Button>(R.id.btn_sheet_view).setOnClickListener { showSheetPreviewDialog() }

        findViewById<TextView>(R.id.dev_text).setOnClickListener { LinkGuard.openTelegram(this) }

        findViewById<Button>(R.id.menu_set_rc_api_key)?.setOnClickListener {
            showRcApiSettingDialog()
            drawerLayout.closeDrawer(Gravity.START)
        }

        findViewById<Button>(R.id.menu_speed_settings)?.setOnClickListener {
            showSpeedGearDialog()
            drawerLayout.closeDrawer(Gravity.START)
        }

        findViewById<Button>(R.id.menu_check_toggle)?.setOnClickListener {
            val sp = getSharedPreferences(prefName, Context.MODE_PRIVATE)
            val current = sp.getBoolean(keyCheckVerification, true)
            sp.edit().putBoolean(keyCheckVerification, !current).apply()
            updateVerificationMenuButtonText()
            Toast.makeText(this, "Verification Check: ${if (!current) "ON" else "OFF"}", Toast.LENGTH_SHORT).show()
            drawerLayout.closeDrawer(Gravity.START)
        }

        findViewById<Button>(R.id.menu_telegram_channel)?.setOnClickListener {
            LinkGuard.openTelegram(this) 
            drawerLayout.closeDrawer(Gravity.START)
        }

        findViewById<Button>(R.id.menu_desktop)?.setOnClickListener {
            isDesktopMode = !isDesktopMode
            webView.settings.userAgentString = if (isDesktopMode) desktopUA else mobileUA
            val btnDesktop = findViewById<Button>(R.id.menu_desktop)
            btnDesktop?.text = if (isDesktopMode) "🖥️ Desktop: ON" else "🖥️ Desktop: OFF"
            webView.reload()
            drawerLayout.closeDrawer(Gravity.START)
        }

        findViewById<Button>(R.id.menu_mode_uid_pass_cookie)?.setOnClickListener { setSheetMode(1) }
        findViewById<Button>(R.id.menu_mode_uid_pass_2fa)?.setOnClickListener { setSheetMode(2) }
        findViewById<Button>(R.id.menu_mode_uid_pass_cookie_mail)?.setOnClickListener { setSheetMode(3) }
        findViewById<Button>(R.id.menu_mode_uid_pass_cookie_2fa)?.setOnClickListener { setSheetMode(4) }
        findViewById<Button>(R.id.menu_mode_uid_pass_2fa_cookie)?.setOnClickListener { setSheetMode(5) }
        findViewById<Button>(R.id.menu_mode_uid_pass_2fa_mail)?.setOnClickListener { setSheetMode(6) }

        findViewById<Button>(R.id.menu_custom_name)?.setOnClickListener { showCustomNameManagerDialog(); drawerLayout.closeDrawer(Gravity.START) }
        findViewById<Button>(R.id.menu_mail_mod)?.setOnClickListener { showMailModDialog(); drawerLayout.closeDrawer(Gravity.START) }
        findViewById<Button>(R.id.menu_sheet_clear)?.setOnClickListener { clearExcelSheet(); drawerLayout.closeDrawer(Gravity.START) }
        findViewById<Button>(R.id.menu_history_otp)?.setOnClickListener { startActivity(Intent(this, OtpActivity::class.java)); drawerLayout.closeDrawer(Gravity.START) }
    }

    private fun openTwoFaAutomationTab() {
        twoFaTabContainer.visibility = View.VISIBLE
        twoFaWebView.loadUrl(Z.FACEBOOK_2FA_URL)
        Toast.makeText(this, "Opening 2FA Setup Tab...", Toast.LENGTH_SHORT).show()
    }

    private fun setSheetMode(mode: Int) {
        sheetModeType = mode
        getSharedPreferences(prefName, Context.MODE_PRIVATE).edit().putInt(keySheetMode, sheetModeType).apply()
        highlightActiveSheetModeButton()
        drawerLayout.closeDrawer(Gravity.START)
    }

    private fun highlightActiveSheetModeButton() {
        val buttons = listOf(
            findViewById<Button>(R.id.menu_mode_uid_pass_cookie),
            findViewById<Button>(R.id.menu_mode_uid_pass_2fa),
            findViewById<Button>(R.id.menu_mode_uid_pass_cookie_mail),
            findViewById<Button>(R.id.menu_mode_uid_pass_cookie_2fa),
            findViewById<Button>(R.id.menu_mode_uid_pass_2fa_cookie),
            findViewById<Button>(R.id.menu_mode_uid_pass_2fa_mail)
        )
        for (i in buttons.indices) {
            val btn = buttons[i] ?: continue
            if (sheetModeType == i + 1) {
                btn.setBackgroundColor(0xFF10B981.toInt())
                btn.setTextColor(0xFFFFFFFF.toInt())
            } else {
                btn.setBackgroundColor(0xFF1E222D.toInt())
                btn.setTextColor(0xFF94A3B8.toInt())
            }
        }
    }

    private fun showSpeedGearDialog() {
        val speeds = arrayOf("⚡ 0.2x (Very Slow / Ultra Safe)", "⚡ 0.5x (Slow)", "⚡ 1.0x (Normal)", "⚡ 1.5x (Fast)", "⚡ 2.0x (Super Fast)", "⚡ 3.0x (Rocket)")
        val multipliers = floatArrayOf(0.2f, 0.5f, 1.0f, 1.5f, 2.0f, 3.0f)
        var currentIndex = 4
        for (i in multipliers.indices) {
            if (multipliers[i] == speedMultiplier) { currentIndex = i; break }
        }
        AlertDialog.Builder(this)
            .setTitle("⚙️ Automation Speed Multiplier")
            .setSingleChoiceItems(speeds, currentIndex) { dialog, which ->
                speedMultiplier = multipliers[which]
                getSharedPreferences(prefName, Context.MODE_PRIVATE).edit().putFloat(keySpeedMultiplier, speedMultiplier).apply()
                Toast.makeText(this, "Speed set to: ${speeds[which]}", Toast.LENGTH_SHORT).show()
                dialog.dismiss()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showCustomNameManagerDialog() {
        val builder = AlertDialog.Builder(this)
        builder.setTitle("Custom Names Manager")

        val sp = getSharedPreferences(prefName, Context.MODE_PRIVATE)
        val savedCustom = sp.getString(keyCustomNamesList, "") ?: ""

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(50, 20, 50, 10)
        }

        val tvInfo = TextView(this).apply {
            text = "ℹ️ ফরম্যাট: Firstname|Lastname|Gender (যেমন: David|Smith|male বা Mary|Miller|female)\nফাঁকা রাখলে ডিফল্ট নাম ব্যবহার হবে।"
            textSize = 11f
            setTextColor(0xFF38BDF8.toInt())
            setPadding(0, 0, 0, 10)
        }
        container.addView(tvInfo)

        val input = EditText(this).apply {
            hint = "Firstname|Lastname|Gender\n(প্রতি লাইনে একটি করে নাম লিখুন)"
            setLines(8)
            gravity = Gravity.TOP
            setText(savedCustom)
        }
        container.addView(input)

        builder.setView(container)
        builder.setPositiveButton("Save Names") { _, _ ->
            val text = input.text.toString().trim()
            sp.edit().putString(keyCustomNamesList, text).putInt(keyNameIndex, 0).apply()
            if (text.isEmpty()) {
                Toast.makeText(this, "✅ কাস্টম নাম ক্লিয়ার করা হয়েছে! ডিফল্ট নাম নেওয়া হবে।", Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(this, "✅ কাস্টম নাম সেভ হয়েছে!", Toast.LENGTH_SHORT).show()
            }
        }
        builder.setNeutralButton("Clear (Use Default)") { _, _ ->
            sp.edit().remove(keyCustomNamesList).putInt(keyNameIndex, 0).apply()
            Toast.makeText(this, "✅ ডিফল্ট নাম সক্রিয় করা হয়েছে!", Toast.LENGTH_SHORT).show()
        }
        builder.setNegativeButton("Cancel", null)
        builder.show()
    }

    private fun getOptimizedCookieString(rawCookies: String): String {
        if (rawCookies.isEmpty()) return ""
        val cookiesList = rawCookies.split(";").map { it.trim() }.filter { it.isNotEmpty() }
        val sortedCookies = cookiesList.sortedWith(Comparator { c1, c2 ->
            val p1 = getCookiePriority(c1)
            val p2 = getCookiePriority(c2)
            p1.compareTo(p2)
        })
        return sortedCookies.joinToString("; ")
    }

    private fun getCookiePriority(cookie: String): Int {
        val name = cookie.substringBefore("=").trim().lowercase()
        return when {
            name.contains("datr") -> 1
            name.contains("c_user") -> 2
            name.contains("xs") -> 3
            name.contains("sb") -> 4
            name.contains("fr") -> 5
            else -> 10
        }
    }

    private fun executeSheetSaveByMode() {
        val rawCookies = CookieManager.getInstance().getCookie(Z.FACEBOOK_ROOT_URL) ?: ""
        val cookies = getOptimizedCookieString(rawCookies)
        var uid = ""
        if (cookies.isNotEmpty()) {
            val matcher = Pattern.compile("c_user=(\\d+)").matcher(cookies)
            if (matcher.find()) uid = matcher.group(1) ?: ""
        }
        if (uid.isEmpty()) {
            Toast.makeText(this, "UID পাওয়া যায়নি!", Toast.LENGTH_SHORT).show()
            return
        }

        val sp = getSharedPreferences(prefName, Context.MODE_PRIVATE)
        val existingData = sp.getString(keySavedSheet, "") ?: ""
        val rows = existingData.trim().split("\n").filter { it.isNotEmpty() }
        for (row in rows) {
            val parts = row.split(",")
            if (parts.isNotEmpty() && parts[0].trim() == uid) {
                Toast.makeText(this, "⚠️ UID $uid ইতিমধ্যে সেভ করা আছে!", Toast.LENGTH_SHORT).show()
                return
            }
        }

        if (sheetModeType == 2) { show2FaInputSaveDialog(); return }
        if (sheetModeType == 4) { showCookieAnd2FaInputSaveDialog(); return }
        if (sheetModeType == 5) { show2FaAndCookieInputSaveDialog(); return }
        if (sheetModeType == 6) { show2FaAndMailInputSaveDialog(); return }

        val password = sp.getString(keyPassword, "") ?: ""
        val safeCookie = "\"$cookies\""
        val newRow = when (sheetModeType) {
            1 -> "$uid,$password,$safeCookie\n"
            3 -> "$uid,$password,$safeCookie,\"${sp.getString(keyLastUsedMailDetails, "") ?: ""}\"\n"
            else -> "$uid,$password,$safeCookie\n"
        }

        sp.edit().putString(keySavedSheet, existingData + newRow).apply()
        Toast.makeText(this, "✅ শিটে সেভ হয়েছে! (View Sheet থেকে ডাউনলোড করতে পারবেন)", Toast.LENGTH_SHORT).show()
    }

    private fun show2FaInputSaveDialog() {
        val rawCookies = CookieManager.getInstance().getCookie(Z.FACEBOOK_ROOT_URL) ?: ""
        val cookies = getOptimizedCookieString(rawCookies)
        var uid = ""
        if (cookies.isNotEmpty()) {
            val matcher = Pattern.compile("c_user=(\\d+)").matcher(cookies)
            if (matcher.find()) uid = matcher.group(1) ?: ""
        }
        val sp = getSharedPreferences(prefName, Context.MODE_PRIVATE)
        val builder = AlertDialog.Builder(this)
        builder.setTitle("Save uid+pass+2fa")
        val input = EditText(this).apply {
            hint = "Enter 2FA Secret Key..."
            setText(sp.getString(keyLast2FaSecret, ""))
        }
        val container = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(50, 20, 50, 10); addView(input) }
        builder.setView(container)
        builder.setPositiveButton("Save") { _, _ ->
            val secretKey = input.text.toString().trim()
            if (secretKey.isNotEmpty()) {
                val newRow = "$uid,${sp.getString(keyPassword, "") ?: ""},$secretKey\n"
                sp.edit().putString(keySavedSheet, (sp.getString(keySavedSheet, "") ?: "") + newRow).apply()
                Toast.makeText(this, "✅ শিটে সেভ হয়েছে!", Toast.LENGTH_SHORT).show()
            }
        }
        builder.setNegativeButton("Cancel", null).show()
    }

    private fun showCookieAnd2FaInputSaveDialog() {
        val rawCookies = CookieManager.getInstance().getCookie(Z.FACEBOOK_ROOT_URL) ?: ""
        val cookies = getOptimizedCookieString(rawCookies)
        var uid = ""
        if (cookies.isNotEmpty()) {
            val matcher = Pattern.compile("c_user=(\\d+)").matcher(cookies)
            if (matcher.find()) uid = matcher.group(1) ?: ""
        }
        val sp = getSharedPreferences(prefName, Context.MODE_PRIVATE)
        val builder = AlertDialog.Builder(this)
        builder.setTitle("Save uid+pass+cookie+2fa")
        val input = EditText(this).apply {
            hint = "Enter 2FA Secret Key..."
            setText(sp.getString(keyLast2FaSecret, ""))
        }
        val container = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(50, 20, 50, 10); addView(input) }
        builder.setView(container)
        builder.setPositiveButton("Save") { _, _ ->
            val secretKey = input.text.toString().trim()
            if (secretKey.isNotEmpty()) {
                val newRow = "$uid,${sp.getString(keyPassword, "") ?: ""},\"$cookies\",$secretKey\n"
                sp.edit().putString(keySavedSheet, (sp.getString(keySavedSheet, "") ?: "") + newRow).apply()
                Toast.makeText(this, "✅ শিটে সেভ হয়েছে!", Toast.LENGTH_SHORT).show()
            }
        }
        builder.setNegativeButton("Cancel", null).show()
    }

    private fun show2FaAndCookieInputSaveDialog() {
        val rawCookies = CookieManager.getInstance().getCookie(Z.FACEBOOK_ROOT_URL) ?: ""
        val cookies = getOptimizedCookieString(rawCookies)
        var uid = ""
        if (cookies.isNotEmpty()) {
            val matcher = Pattern.compile("c_user=(\\d+)").matcher(cookies)
            if (matcher.find()) uid = matcher.group(1) ?: ""
        }
        val sp = getSharedPreferences(prefName, Context.MODE_PRIVATE)
        val builder = AlertDialog.Builder(this)
        builder.setTitle("Save uid+pass+2fa+cookie")
        val input = EditText(this).apply {
            hint = "Enter 2FA Secret Key..."
            setText(sp.getString(keyLast2FaSecret, ""))
        }
        val container = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(50, 20, 50, 10); addView(input) }
        builder.setView(container)
        builder.setPositiveButton("Save") { _, _ ->
            val secretKey = input.text.toString().trim()
            if (secretKey.isNotEmpty()) {
                val newRow = "$uid,${sp.getString(keyPassword, "") ?: ""},$secretKey,\"$cookies\"\n"
                sp.edit().putString(keySavedSheet, (sp.getString(keySavedSheet, "") ?: "") + newRow).apply()
                Toast.makeText(this, "✅ শিটে সেভ হয়েছে!", Toast.LENGTH_SHORT).show()
            }
        }
        builder.setNegativeButton("Cancel", null).show()
    }

    private fun show2FaAndMailInputSaveDialog() {
        val rawCookies = CookieManager.getInstance().getCookie(Z.FACEBOOK_ROOT_URL) ?: ""
        val cookies = getOptimizedCookieString(rawCookies)
        var uid = ""
        if (cookies.isNotEmpty()) {
            val matcher = Pattern.compile("c_user=(\\d+)").matcher(cookies)
            if (matcher.find()) uid = matcher.group(1) ?: ""
        }
        val sp = getSharedPreferences(prefName, Context.MODE_PRIVATE)
        val builder = AlertDialog.Builder(this)
        builder.setTitle("Save uid+pass+2fa+mail")
        val input = EditText(this).apply {
            hint = "Enter 2FA Secret Key..."
            setText(sp.getString(keyLast2FaSecret, ""))
        }
        val container = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(50, 20, 50, 10); addView(input) }
        builder.setView(container)
        builder.setPositiveButton("Save") { _, _ ->
            val secretKey = input.text.toString().trim()
            if (secretKey.isNotEmpty()) {
                val mailDetails = sp.getString(keyLastUsedMailDetails, "") ?: ""
                val newRow = "$uid,${sp.getString(keyPassword, "") ?: ""},$secretKey,\"$mailDetails\"\n"
                sp.edit().putString(keySavedSheet, (sp.getString(keySavedSheet, "") ?: "") + newRow).apply()
                Toast.makeText(this, "✅ শিটে সেভ হয়েছে!", Toast.LENGTH_SHORT).show()
            }
        }
        builder.setNegativeButton("Cancel", null).show()
    }

    private fun exportSheetToCsvFile() {
        val sp = getSharedPreferences(prefName, Context.MODE_PRIVATE)
        val sheetData = sp.getString(keySavedSheet, "") ?: ""
        if (sheetData.trim().isEmpty()) {
            Toast.makeText(this, "⚠️ শিটে কোনো ডাটা নেই!", Toast.LENGTH_SHORT).show()
            return
        }

        try {
            val rcFolder = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "RCFILE")
            if (!rcFolder.exists()) rcFolder.mkdirs()
            val csvFile = File(rcFolder, "RC_ACCOUNTS.csv")

            FileOutputStream(csvFile, false).use { fos ->
                fos.write(sheetData.toByteArray())
            }

            try {
                val intent = Intent(Intent.ACTION_MEDIA_SCANNER_SCAN_FILE)
                intent.data = Uri.fromFile(csvFile)
                sendBroadcast(intent)
            } catch (_: Exception) {}

            Toast.makeText(this, "🎉 ডাউনলোড সফল!\nপাথ: Downloads/RCFILE/RC_ACCOUNTS.csv", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(this, "❌ ডাউনলোড ব্যর্থ: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showSheetPreviewDialog() {
        val density = resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density).toInt()

        val sp = getSharedPreferences(prefName, Context.MODE_PRIVATE)
        val sheetData = sp.getString(keySavedSheet, "") ?: ""
        val rows = if (sheetData.isEmpty()) listOf() else sheetData.trim().split("\n").filter { it.isNotEmpty() }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = makeRoundedBg(0xFF0F172A.toInt(), 0xFF1E293B.toInt(), 18f, 1.2f)
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(12))
        }

        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        val tvTitle = TextView(this).apply {
            text = "📋 Saved Accounts Sheet"
            setTextColor(0xFFF8FAFC.toInt())
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
        }
        titleCol.addView(tvTitle)

        val tvSub = TextView(this).apply {
            text = "Total Accounts: ${rows.size} Pcs"
            setTextColor(0xFF38BDF8.toInt())
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, dp(2), 0, 0)
        }
        titleCol.addView(tvSub)
        header.addView(titleCol)

        var dialogRef: AlertDialog? = null

        val btnClose = TextView(this).apply {
            text = "✕"
            setTextColor(0xFFEF4444.toInt())
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = makeRoundedBg(0xFF28151E.toInt(), 0xFF4C1D24.toInt(), 10f, 1f)
            layoutParams = LinearLayout.LayoutParams(dp(32), dp(32))
            setOnClickListener { dialogRef?.dismiss() }
        }
        header.addView(btnClose)
        root.addView(header)

        val actionsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(12)
            }
        }

        val btnDownload = Button(this).apply {
            text = "⬇️ Download CSV"
            textSize = 11f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            background = makeRoundedBg(0xFF059669.toInt(), 0xFF10B981.toInt(), 10f, 1f)
            layoutParams = LinearLayout.LayoutParams(0, dp(38), 1.2f).apply { marginEnd = dp(6) }
            setOnClickListener {
                exportSheetToCsvFile()
            }
        }
        actionsRow.addView(btnDownload)

        val btnCopyAll = Button(this).apply {
            text = "📋 Copy All"
            textSize = 11f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            background = makeRoundedBg(0xFF2563EB.toInt(), 0xFF3B82F6.toInt(), 10f, 1f)
            layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f).apply { marginEnd = dp(6) }
            setOnClickListener {
                if (sheetData.trim().isNotEmpty()) {
                    val formattedSheetData = rows.joinToString("\n") { row ->
                        val parts = mutableListOf<String>()
                        var inQuotes = false
                        val currentField = StringBuilder()
                        for (i in row.indices) {
                            val c = row[i]
                            if (c == '"') {
                                inQuotes = !inQuotes
                                currentField.append(c)
                            } else if (c == ',' && !inQuotes) {
                                parts.add(currentField.toString().trim())
                                currentField.clear()
                            } else {
                                currentField.append(c)
                            }
                        }
                        parts.add(currentField.toString().trim())
                        parts.joinToString("\t")
                    }
                    copyToClipboard("ALL_ACCOUNTS_EXCEL", formattedSheetData)
                    Toast.makeText(this@MainActivity, "✅ Copied for Excel/Google Sheets!", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this@MainActivity, "কোনো ডাটা নেই!", Toast.LENGTH_SHORT).show()
                }
            }
        }
        actionsRow.addView(btnCopyAll)

        val btnClear = Button(this).apply {
            text = "🗑️ Clear"
            textSize = 11f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            background = makeRoundedBg(0xFFDC2626.toInt(), 0xFFEF4444.toInt(), 10f, 1f)
            layoutParams = LinearLayout.LayoutParams(0, dp(38), 0.8f)
            setOnClickListener {
                clearExcelSheet()
                dialogRef?.dismiss()
            }
        }
        actionsRow.addView(btnClear)
        root.addView(actionsRow)

        val scrollView = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(360))
        }

        val listContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        if (rows.isEmpty()) {
            val emptyLayout = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(0, dp(40), 0, dp(40))
            }
            val tvEmptyIcon = TextView(this).apply {
                text = "📂"
                textSize = 34f
                gravity = Gravity.CENTER
            }
            val tvEmptyText = TextView(this).apply {
                text = "কোনো অ্যাকাউন্ট শিটে সেভ করা নেই!\nSave বাটনে চাপ দিলে এখানে যুক্ত হবে।"
                setTextColor(0xFF64748B.toInt())
                textSize = 12f
                gravity = Gravity.CENTER
                setPadding(0, dp(8), 0, 0)
            }
            emptyLayout.addView(tvEmptyIcon)
            emptyLayout.addView(tvEmptyText)
            listContainer.addView(emptyLayout)
        } else {
            for ((index, row) in rows.withIndex()) {
                val cols = row.split(",")
                val uid = cols.getOrNull(0)?.trim()?.replace("\"", "") ?: ""
                val pass = cols.getOrNull(1)?.trim()?.replace("\"", "") ?: ""

                val itemCard = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    background = makeRoundedBg(0xFF1E293B.toInt(), 0xFF334155.toInt(), 12f, 1f)
                    setPadding(dp(12), dp(10), dp(12), dp(10))
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        bottomMargin = dp(8)
                    }
                }

                val uidRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }

                val badge = TextView(this).apply {
                    text = "#${index + 1}"
                    textSize = 11f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(0xFF38BDF8.toInt())
                    background = makeRoundedBg(0xFF0F172A.toInt(), 0xFF1E3A5F.toInt(), 6f, 1f)
                    setPadding(dp(6), dp(2), dp(6), dp(2))
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        marginEnd = dp(8)
                    }
                }
                uidRow.addView(badge)

                val tvUid = TextView(this).apply {
                    text = "UID: $uid"
                    setTextColor(0xFFF1F5F9.toInt())
                    textSize = 13f
                    typeface = Typeface.MONOSPACE
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                }
                uidRow.addView(tvUid)

                val btnCopyUid = TextView(this).apply {
                    text = "Copy"
                    setTextColor(0xFF38BDF8.toInt())
                    textSize = 11f
                    typeface = Typeface.DEFAULT_BOLD
                    background = makeRoundedBg(0xFF0C243B.toInt(), 0xFF1D4ED8.toInt(), 6f, 1f)
                    setPadding(dp(8), dp(3), dp(8), dp(3))
                    setOnClickListener {
                        copyToClipboard("UID", uid)
                        Toast.makeText(this@MainActivity, "UID Copied: $uid", Toast.LENGTH_SHORT).show()
                    }
                }
                uidRow.addView(btnCopyUid)
                itemCard.addView(uidRow)

                val passRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(6), 0, 0)
                }

                val tvPass = TextView(this).apply {
                    text = "Pass: $pass"
                    setTextColor(0xFF94A3B8.toInt())
                    textSize = 12f
                    typeface = Typeface.MONOSPACE
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                }
                passRow.addView(tvPass)

                val btnCopyPass = TextView(this).apply {
                    text = "Copy"
                    setTextColor(0xFF34D399.toInt())
                    textSize = 11f
                    typeface = Typeface.DEFAULT_BOLD
                    background = makeRoundedBg(0xFF063023.toInt(), 0xFF047857.toInt(), 6f, 1f)
                    setPadding(dp(8), dp(3), dp(8), dp(3))
                    setOnClickListener {
                        copyToClipboard("PASS", pass)
                        Toast.makeText(this@MainActivity, "Pass Copied!", Toast.LENGTH_SHORT).show()
                    }
                }
                passRow.addView(btnCopyPass)
                itemCard.addView(passRow)

                listContainer.addView(itemCard)
            }
        }

        scrollView.addView(listContainer)
        root.addView(scrollView)

        dialogRef = AlertDialog.Builder(this)
            .setView(root)
            .create()
        dialogRef.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialogRef.show()
    }
   private fun showMailModDialog() {
        val builder = AlertDialog.Builder(this)
        builder.setTitle("Set Mail Mod")
        val input = EditText(this).apply { hint = "email|password|refresh_token|client_id"; setLines(10); gravity = Gravity.TOP }
        val sp = getSharedPreferences(prefName, Context.MODE_PRIVATE)
        input.setText(sp.getString(keySavedMailModList, ""))
        val container = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(50, 20, 50, 10); addView(input) }
        builder.setView(container)
        builder.setPositiveButton("Save") { _, _ ->
            sp.edit().putString(keySavedMailModList, input.text.toString().trim()).putInt(keyMailModIndex, 0).apply()
            Toast.makeText(this, "Saved!", Toast.LENGTH_SHORT).show()
        }
        builder.setNegativeButton("Cancel", null).show()
    }

    private fun processNextMailModAndFetchOtp() {
        val sp = getSharedPreferences(prefName, Context.MODE_PRIVATE)
        val mailsText = sp.getString(keySavedMailModList, "") ?: ""
        if (mailsText.isEmpty()) return

        val lines = mailsText.trim().split("\n").map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return
        var currentIndex = sp.getInt(keyMailModIndex, 0)
        if (currentIndex >= lines.size) currentIndex = 0
        val currentLine = lines[currentIndex]
        sp.edit().putInt(keyMailModIndex, currentIndex + 1).putString(keyLastUsedMailDetails, currentLine).apply()

        val parts = currentLine.split("|")
        val email = parts.getOrNull(0)?.trim() ?: ""
        val password = parts.getOrNull(1)?.trim() ?: ""
        val refreshToken = parts.getOrNull(2)?.trim() ?: ""
        val clientId = parts.getOrNull(3)?.trim() ?: ""
        if (email.isEmpty()) return

        copyToClipboard("Mail", email)
        tvOtpStatus.text = "Mail: $email"
        startMailModOtpPolling(email, password, refreshToken, clientId)
    }

    private fun startMailModOtpPolling(email: String, pass: String, rToken: String, cId: String) {
        stopMailModOtpPolling()
        val myToken = mailOtpToken.incrementAndGet()
        val handler = Handler(Looper.getMainLooper())
        mailOtpHandler = handler
        val runnable = object : Runnable {
            override fun run() {
                if (mailOtpToken.get() != myToken) return
                Thread {
                    try {
                        var finalRefreshToken = rToken
                        var finalClientId = cId
                        if (finalRefreshToken.isEmpty() || finalClientId.isEmpty()) {
                            val conn = URL(Z.DONGVAN_OAUTH_URL).openConnection() as HttpURLConnection
                            conn.requestMethod = "POST"; conn.setRequestProperty("Content-Type", "application/json")
                            conn.connectTimeout = 8000; conn.doOutput = true
                            val jsonBody = JSONObject().put("email", email).put("password", pass).put("apikey", defaultDongVanApiKey)
                            val os = conn.outputStream; os.write(jsonBody.toString().toByteArray()); os.flush(); os.close()
                            if (conn.responseCode == 200) {
                                val jsonRes = JSONObject(BufferedReader(InputStreamReader(conn.inputStream)).readText())
                                if (jsonRes.optBoolean("status", false)) {
                                    val tokenParts = jsonRes.optString("oauth2", "").split("|")
                                    if (tokenParts.size >= 2) {
                                        finalRefreshToken = tokenParts[0].trim()
                                        finalClientId = tokenParts[1].trim()
                                    }
                                }
                            }
                            conn.disconnect()
                        }
                        if (mailOtpToken.get() != myToken) return@Thread
                        if (finalRefreshToken.isNotEmpty()) {
                            val codeConn = URL(Z.DONGVAN_CODE_URL).openConnection() as HttpURLConnection
                            codeConn.requestMethod = "POST"; codeConn.setRequestProperty("Content-Type", "application/json")
                            codeConn.connectTimeout = 8000; codeConn.doOutput = true
                            val bodyJson = JSONObject().put("email", email).put("refresh_token", finalRefreshToken).put("client_id", finalClientId).put("type", "facebook")
                            val os2 = codeConn.outputStream; os2.write(bodyJson.toString().toByteArray()); os2.flush(); os2.close()
                            if (codeConn.responseCode == 200) {
                                val jsonRes2 = JSONObject(BufferedReader(InputStreamReader(codeConn.inputStream)).readText())
                                if (jsonRes2.optBoolean("status", false) && jsonRes2.optString("code", "").isNotEmpty()) {
                                    val code = jsonRes2.optString("code").trim()
                                    runOnUiThread {
                                        if (mailOtpToken.get() != myToken) return@runOnUiThread
                                        tvOtpStatus.text = "Mail OTP: $code"
                                        copyToClipboard("MAIL_OTP", code)
                                        showOtpNotification("Mail OTP: $code", "Email: $email")
                                        stopMailModOtpPolling()
                                    }
                                    codeConn.disconnect()
                                    return@Thread
                                }
                            }
                            codeConn.disconnect()
                        }
                    } catch (e: Exception) {}
                }.start()
                if (mailOtpToken.get() == myToken) {
                    handler.postDelayed(this, 4000)
                }
            }
        }
        mailOtpRunnable = runnable
        handler.post(runnable)
    }

    private fun stopMailModOtpPolling() {
        mailOtpToken.incrementAndGet()
        mailOtpRunnable?.let { mailOtpHandler?.removeCallbacks(it) }
        mailOtpRunnable = null
        mailOtpHandler = null
    }

    private fun generate2faFromClipboard() {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        if (clipboard != null && clipboard.hasPrimaryClip()) {
            val clipText = clipboard.primaryClip?.getItemAt(0)?.text?.toString()?.trim() ?: ""
            val cleanSecret = clipText.replace(Regex("[\\s\\-]"), "").trim().uppercase()
            if (cleanSecret.length >= 16) {
                try {
                    val otpCode = generateTOTP(cleanSecret)
                    copyToClipboard("2FA_CODE", otpCode)
                    Toast.makeText(this, "2FA: $otpCode", Toast.LENGTH_SHORT).show()
                } catch (e: Exception) {}
            }
        }
    }

    private fun savePersistentRange(range: String) {
        getSharedPreferences(prefName, Context.MODE_PRIVATE).edit().putString(keyPersistentRange, range).apply()
    }

    private fun clearExcelSheet() {
        AlertDialog.Builder(this)
            .setTitle("Clear Sheet")
            .setMessage("শিটের সকল তথ্য মুছে ফেলতে চান?")
            .setPositiveButton("Yes") { _, _ ->
                getSharedPreferences(prefName, Context.MODE_PRIVATE).edit().remove(keySavedSheet).apply()
                Toast.makeText(this, "Cleared!", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("No", null).show()
    }

    private fun showSavePasswordDialog() {
        val builder = AlertDialog.Builder(this)
        builder.setTitle("Password Manager")
        val input = EditText(this).apply { hint = "স্থায়ী পাসওয়ার্ড লিখুন" }
        val sp = getSharedPreferences(prefName, Context.MODE_PRIVATE)
        input.setText(sp.getString(keyPassword, ""))
        val container = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(50, 20, 50, 10); addView(input) }
        builder.setView(container)
        builder.setPositiveButton("Save") { _, _ ->
            sp.edit().putString(keyPassword, input.text.toString().trim()).apply()
            Toast.makeText(this, "Saved!", Toast.LENGTH_SHORT).show()
        }
        builder.setNegativeButton("Cancel", null).show()
    }

    private fun fetchNumberFromSelectedRangeForAuto() {
        val sp = getSharedPreferences(prefName, Context.MODE_PRIVATE)
        val rangeStr = etRange.text.toString().trim().ifEmpty {
            sp.getString(keyPersistentRange, "") ?: sp.getString(keySelectedRange, "") ?: "22467"
        }
        executeNumberAllocation(if (rangeStr.isNotEmpty()) rangeStr else "22467")
    }

    private fun executeNumberAllocation(rangeStr: String) {
        if (isAllocatingNumber || isVerifyingNumber) return

        val apiKey = getActiveApiKey()
        if (apiKey.isEmpty()) {
            tvResultStatus.text = "Result: Set API Key!"
            Toast.makeText(this, "⚠️ অনুগ্রহ করে Menu থেকে RC API Key সেট করুন!", Toast.LENGTH_LONG).show()
            return
        }

        val targetRid = rangeStr.replace(Regex("X+$"), "").trim()
        if (targetRid.isEmpty()) {
            tvResultStatus.text = "Result: Invalid Range"
            return
        }

        isAllocatingNumber = true
        tvResultStatus.text = "Result: Allocating..."

        Thread {
            var conn: HttpURLConnection? = null
            try {
                conn = URL("${getActiveApiBaseUrl()}/getnum").openConnection() as HttpURLConnection
                conn.requestMethod = "POST"
                conn.setRequestProperty("Content-Type", "application/json")
                conn.setRequestProperty("mauthapi", apiKey)
                conn.setRequestProperty("Accept", "application/json")
                conn.setRequestProperty("User-Agent", apiUserAgent)
                conn.connectTimeout = 10000
                conn.readTimeout = 15000
                conn.doOutput = true

                conn.outputStream.use { os ->
                    os.write(JSONObject().put("rid", targetRid).toString().toByteArray())
                    os.flush()
                }

                val httpCode = conn.responseCode
                val bodyText = readResponse(conn)

                if (httpCode >= 400 || !bodyText.trimStart().startsWith("{")) {
                    runOnUiThread {
                        isAllocatingNumber = false
                        tvResultStatus.text = "Result: " + apiFailText(httpCode, bodyText)
                    }
                    return@Thread
                }

                val numJson = JSONObject(bodyText)
                val meta = numJson.optJSONObject("meta")
                val metaCode = meta?.optInt("code", 200) ?: 200
                val metaStatus = meta?.optString("status", "") ?: ""
                val msg = numJson.optString("message", "")

                if (metaCode == 200 && (metaStatus == "ok" || metaStatus.isEmpty())) {
                    val data = numJson.optJSONObject("data")
                    val noPlus = data?.optString("no_plus_number", "")?.trim() ?: ""
                    val fullNum = data?.optString("full_number", "")?.trim()?.removePrefix("+") ?: ""
                    val finalNumber = noPlus.ifEmpty { fullNum }

                    if (finalNumber.isEmpty()) {
                        runOnUiThread {
                            isAllocatingNumber = false
                            tvResultStatus.text = "Result: Empty Number"
                        }
                        return@Thread
                    }

                    runOnUiThread {
                        val sp = getSharedPreferences(prefName, Context.MODE_PRIVATE)
                        val isCheckEnabled = sp.getBoolean(keyCheckVerification, true)
                        if (isCheckEnabled) {
                            startBackgroundNumberCheck(finalNumber, targetRid)
                        } else {
                            handleDirectAssignedNumber(finalNumber, targetRid)
                        }
                    }
                } else if (metaCode == 2946 || metaStatus == "not_found") {
                    runOnUiThread {
                        isAllocatingNumber = false
                        tvResultStatus.text = "Result: " + msg.ifEmpty { "Out of Stock" }
                    }
                } else {
                    runOnUiThread {
                        isAllocatingNumber = false
                        tvResultStatus.text = "Result: ${msg.ifEmpty { apiFailText(metaCode, bodyText) }}"
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    isAllocatingNumber = false
                    tvResultStatus.text = "Result: Network Error"
                }
            } finally {
                try { conn?.disconnect() } catch (_: Exception) {}
            }
        }.start()
    }

    private fun handleDirectAssignedNumber(phoneNumber: String, rid: String) {
        isAllocatingNumber = false
        isVerifyingNumber = false
        tvResultStatus.text = "Number: +$phoneNumber (No Check)"
        Toast.makeText(this, "✅ Number: +$phoneNumber", Toast.LENGTH_SHORT).show()

        getSharedPreferences(prefName, Context.MODE_PRIVATE).edit().putString(keyLastAllocatedNumber, phoneNumber).apply()
        OtpManager.addNumber(this, phoneNumber, rid)
        copyToClipboard("FB_NUMBER", phoneNumber)
        injectNumberToWebView(phoneNumber)
        startOtpPolling(getActiveApiKey(), getActiveApiBaseUrl(), phoneNumber)
    }

    private fun startBackgroundNumberCheck(phoneNumber: String, rid: String) {
        isVerifyingNumber = true
        currentTestingNumber = phoneNumber
        currentTestingRid = rid
        tvResultStatus.text = "Checking: +$phoneNumber..."

        cancelBgVerifyTimeout()
        bgVerifyTimeoutHandler = Handler(Looper.getMainLooper())
        bgVerifyTimeoutRunnable = Runnable {
            if (isVerifyingNumber) handleBgVerificationResult(false, phoneNumber)
        }
        bgVerifyTimeoutHandler?.postDelayed(bgVerifyTimeoutRunnable!!, 4000)

        bgWebView.loadUrl(identifyCheckUrl)
    }

    private fun injectNumberToWebView(finalNumber: String) {
        val injectScript = """
            (function() {
                var pInput = document.querySelector('input[name="reg_email__"]') || document.querySelector('input[type="tel"]');
                if (pInput) {
                    var setter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, "value").set;
                    setter.call(pInput, "$finalNumber");
                    pInput.dispatchEvent(new Event('input', { bubbles: true }));
                    pInput.dispatchEvent(new Event('change', { bubbles: true }));
                    setTimeout(function() {
                        var subBtn = document.querySelector('button[type="submit"], input[type="submit"]');
                        if (subBtn) subBtn.click();
                    }, 200);
                }
            })();
        """.trimIndent()
        webView.evaluateJavascript(injectScript, null)
    }

    private fun startOtpPolling(apiKey: String, basePath: String, targetNumber: String) {
        stopOtpPolling()

        val cleanTarget = targetNumber.replace(Regex("[^0-9]"), "")
        if (cleanTarget.isEmpty()) return
        if (apiKey.isEmpty()) {
            tvOtpStatus.text = "OTP: Set API Key"
            return
        }

        val myToken = otpPollingToken.incrementAndGet()
        tvOtpStatus.text = "OTP: Waiting..."

        Thread {
            val encodedNum = try { URLEncoder.encode(cleanTarget, "UTF-8") } catch (_: Exception) { cleanTarget }
            val endpoint = "$basePath/otp?number=$encodedNum&wait=25"

            while (otpPollingToken.get() == myToken) {
                var conn: HttpURLConnection? = null
                try {
                    conn = URL(endpoint).openConnection() as HttpURLConnection
                    activeOtpConn = conn
                    conn.requestMethod = "GET"
                    conn.setRequestProperty("mauthapi", apiKey)
                    conn.setRequestProperty("Accept", "application/json")
                    conn.setRequestProperty("User-Agent", apiUserAgent)
                    conn.connectTimeout = 8000
                    conn.readTimeout = 35000

                    val httpCode = conn.responseCode
                    val bodyText = readResponse(conn)

                    if (otpPollingToken.get() != myToken) break

                    if (httpCode == 401 || httpCode == 403) {
                        runOnUiThread {
                            if (otpPollingToken.get() == myToken) {
                                tvOtpStatus.text = "OTP: " + apiFailText(httpCode, bodyText)
                            }
                        }
                        break
                    }

                    if (httpCode == 404) {
                        runOnUiThread {
                            if (otpPollingToken.get() == myToken) {
                                tvOtpStatus.text = "OTP: Expired / Not Found"
                            }
                        }
                        break
                    }

                    if (httpCode == 503) {
                        Thread.sleep(2000)
                        continue
                    }

                    if (httpCode == 200 && bodyText.trimStart().startsWith("{")) {
                        val json = JSONObject(bodyText)
                        val meta = json.optJSONObject("meta")
                        val metaCode = meta?.optInt("code", 200) ?: 200
                        val metaStatus = meta?.optString("status", "") ?: ""

                        if (metaStatus == "ok" && json.optJSONObject("data") != null) {
                            val data = json.getJSONObject("data")
                            val apiOtp = data.optString("otp", "").trim()
                            val msg = data.optString("message", "").trim()
                            val timeMs = data.optLong("time", System.currentTimeMillis())
                            val otpId = "${cleanTarget}_$timeMs"
                            val code = apiOtp.ifEmpty { extractCode(msg) }

                            if (code.isNotEmpty() && !processedOtpIds.contains(otpId)) {
                                processedOtpIds.add(otpId)
                                val displayMsg = msg.ifEmpty { "OTP: $code" }
                                runOnUiThread {
                                    if (otpPollingToken.get() == myToken) {
                                        tvOtpStatus.text = "OTP: $code"
                                        OtpManager.updateOtp(this@MainActivity, cleanTarget, code, displayMsg)
                                        copyToClipboard("OTP_CODE", code)
                                        showOtpNotification("OTP: $code", displayMsg)
                                        stopOtpPolling()
                                    }
                                }
                                break
                            }
                        } else if (metaCode == 404 || metaStatus == "not_found") {
                            runOnUiThread {
                                if (otpPollingToken.get() == myToken) {
                                    tvOtpStatus.text = "OTP: Expired"
                                }
                            }
                            break
                        } else if (metaStatus == "waiting") {
                            Thread.sleep(250)
                        } else {
                            Thread.sleep(2000)
                        }
                    } else {
                        Thread.sleep(2000)
                    }
                } catch (_: InterruptedException) {
                    break
                } catch (_: Exception) {
                    if (otpPollingToken.get() != myToken) break
                    try { Thread.sleep(1500) } catch (_: InterruptedException) { break }
                } finally {
                    if (activeOtpConn == conn) activeOtpConn = null
                    try { conn?.disconnect() } catch (_: Exception) {}
                }
            }
        }.start()
    }

    private fun stopOtpPolling() {
        otpPollingToken.incrementAndGet()
        val connToClose = activeOtpConn
        activeOtpConn = null
        if (connToClose != null) {
            Thread {
                try { connToClose.disconnect() } catch (_: Exception) {}
            }.start()
        }
    }

    private fun showOtpNotification(title: String, message: String) {
        val intent = Intent(this, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK }
        val pendingIntent = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE)

        val notification = NotificationCompat.Builder(this, "otp_channel")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(message)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.notify(System.currentTimeMillis().toInt(), notification)
    }

    private fun extractCode(message: String): String {
        if (message.isEmpty()) return ""
        val cleanMsg = message.replace("\r", " ").replace("\n", " ")

        val fbMatcher = Pattern.compile("(?i)(?:fb-|c-|code\\s*is\\s*|code\\s*:\\s*|কোড\\s*(?:হলো|হল)\\s*)([0-9]{4,8})").matcher(cleanMsg)
        if (fbMatcher.find()) return fbMatcher.group(1) ?: ""

        val spaceMatcher = Pattern.compile("\\b(\\d{3})\\s+(\\d{3})\\b").matcher(cleanMsg)
        if (spaceMatcher.find()) {
            return "${spaceMatcher.group(1)}${spaceMatcher.group(2)}"
        }

        val digitMatcher = Pattern.compile("\\b\\d{5,8}\\b").matcher(cleanMsg)
        while (digitMatcher.find()) {
            val potentialCode = digitMatcher.group(0)
            if (potentialCode != "32665" && potentialCode != "32664") return potentialCode
        }

        val fourDigit = Pattern.compile("\\b\\d{4}\\b").matcher(cleanMsg)
        if (fourDigit.find()) return fourDigit.group(0)

        return ""
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel("otp_channel", "OTP Notifications", NotificationManager.IMPORTANCE_HIGH)
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    private fun copyToClipboard(label: String, text: String, showToast: Boolean = true) {
        if (text.isEmpty()) return
        try {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            clipboard?.setPrimaryClip(ClipData.newPlainText(label, text))
            if (showToast) {
                Toast.makeText(this, "Copied to clipboard", Toast.LENGTH_SHORT).show()
            }
        } catch (e: Exception) {}
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (twoFaTabContainer.visibility == View.VISIBLE) {
                    twoFaTabContainer.visibility = View.GONE
                    twoFaWebView.stopLoading()
                    twoFaWebView.loadUrl("about:blank")
                    return
                }
                if (webView.canGoBack()) {
                    webView.goBack()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })
    }

    override fun onDestroy() {
        stopOtpPolling()
        stopMailModOtpPolling()
        cancelBgVerifyTimeout()
        super.onDestroy()
    }
}

@Keep
class TerminalRangeAdapter(
    private val ranges: List<TerminalRangeItem>,
    private val selectedRid: String,
    private val onSelect: (TerminalRangeItem) -> Unit
) : RecyclerView.Adapter<TerminalRangeAdapter.ViewHolder>() {

    class ViewHolder(v: View) : RecyclerView.ViewHolder(v) {
        val cardRoot: LinearLayout = v.findViewWithTag("cardRoot")
        val tvRange: TextView = v.findViewWithTag("tvRange")
        val tvBadge: TextView = v.findViewWithTag("tvBadge")
        val tvRate: TextView = v.findViewWithTag("tvRate")
        val tvSubInfo: TextView = v.findViewWithTag("tvSubInfo")
        val tvCheck: TextView = v.findViewWithTag("tvCheck")
    }

    private fun cardDrawable(density: Float, fillColor: Int, strokeColor: Int, radiusDp: Float, strokeDp: Float = 1f): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusDp * density
            setColor(fillColor)
            if (strokeColor != 0 && strokeDp > 0f) {
                setStroke((strokeDp * density).toInt().coerceAtLeast(1), strokeColor)
            }
        }
    }

    private fun formatTimeAgo(lastAt: Long): String {
        if (lastAt <= 0L) return ""
        val diffSec = ((System.currentTimeMillis() - lastAt) / 1000L).coerceAtLeast(0L)
        return when {
            diffSec < 60L -> "${diffSec}s ago"
            diffSec < 3600L -> "${diffSec / 60L}m ago"
            else -> "${diffSec / 3600L}h ago"
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val ctx = parent.context
        val density = ctx.resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density).toInt()

        val outerParams = RecyclerView.LayoutParams(
            RecyclerView.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            bottomMargin = dp(8)
        }

        val cardRoot = LinearLayout(ctx).apply {
            tag = "cardRoot"
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = outerParams
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }

        val leftCol = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        val topRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val tvRange = TextView(ctx).apply {
            tag = "tvRange"
            setTextColor(0xFFF8FAFC.toInt())
            textSize = 15f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setPadding(0, 0, dp(8), 0)
        }
        topRow.addView(tvRange)

        val tvBadge = TextView(ctx).apply {
            tag = "tvBadge"
            textSize = 10f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(7), dp(2), dp(7), dp(2))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginEnd = dp(6)
            }
        }
        topRow.addView(tvBadge)

        val tvRate = TextView(ctx).apply {
            tag = "tvRate"
            setTextColor(0xFF38BDF8.toInt())
            textSize = 10.5f
            typeface = Typeface.DEFAULT_BOLD
            background = cardDrawable(density, 0xFF0F2537.toInt(), 0xFF1E3A5F.toInt(), 6f, 0.8f)
            setPadding(dp(7), dp(2), dp(7), dp(2))
        }
        topRow.addView(tvRate)

        leftCol.addView(topRow)

        val tvSubInfo = TextView(ctx).apply {
            tag = "tvSubInfo"
            setTextColor(0xFF94A3B8.toInt())
            textSize = 11f
            setPadding(0, dp(4), 0, 0)
        }
        leftCol.addView(tvSubInfo)

        cardRoot.addView(leftCol)

        val tvCheck = TextView(ctx).apply {
            tag = "tvCheck"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(26), dp(26)).apply {
                marginStart = dp(10)
            }
        }
        cardRoot.addView(tvCheck)

        return ViewHolder(cardRoot)
    }

    override fun getItemCount(): Int = ranges.size

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val density = holder.itemView.context.resources.displayMetrics.density
        val item = ranges[position]
        val isSelected = (item.rid == selectedRid)

        holder.tvRange.text = item.rangeRaw

        if (item.highTraffic) {
            holder.tvBadge.visibility = View.VISIBLE
            holder.tvBadge.text = "🔥 HOT"
            holder.tvBadge.setTextColor(0xFFFB923C.toInt())
            holder.tvBadge.background = cardDrawable(density, 0xFF3B180E.toInt(), 0xFF7C2D12.toInt(), 6f, 0.8f)
        } else if (item.tag.isNotEmpty()) {
            holder.tvBadge.visibility = View.VISIBLE
            holder.tvBadge.text = "⚡ ${item.tag}"
            holder.tvBadge.setTextColor(0xFF34D399.toInt())
            holder.tvBadge.background = cardDrawable(density, 0xFF063729.toInt(), 0xFF065F46.toInt(), 6f, 0.8f)
        } else {
            holder.tvBadge.visibility = View.GONE
        }

        if (item.rate > 0.0) {
            holder.tvRate.visibility = View.VISIBLE
            holder.tvRate.text = "${item.rate} TK"
        } else {
            holder.tvRate.visibility = View.GONE
        }

        val infoParts = mutableListOf<String>()
        if (item.hits > 0) infoParts.add("📊 ${item.hits} hits")
        val ago = formatTimeAgo(item.lastAt)
        if (ago.isNotEmpty()) infoParts.add("🕒 $ago")
        if (infoParts.isEmpty() && item.tag.isNotEmpty()) infoParts.add("📡 ${item.tag}")
        holder.tvSubInfo.text = if (infoParts.isNotEmpty()) infoParts.joinToString("  •  ") else "RID: ${item.rid}"

        if (isSelected) {
            holder.cardRoot.background = cardDrawable(density, 0xFF0F2236.toInt(), 0xFF38BDF8.toInt(), 12f, 1.5f)
            holder.tvCheck.text = "✓"
            holder.tvCheck.setTextColor(0xFFFFFFFF.toInt())
            holder.tvCheck.background = cardDrawable(density, 0xFF0EA5E9.toInt(), 0xFF38BDF8.toInt(), 13f, 1f)
        } else {
            holder.cardRoot.background = cardDrawable(density, 0xFF111827.toInt(), 0xFF1E293B.toInt(), 12f, 1f)
            holder.tvCheck.text = ""
            holder.tvCheck.background = cardDrawable(density, 0xFF0B1120.toInt(), 0xFF334155.toInt(), 13f, 1.2f)
        }

        holder.itemView.setOnClickListener { onSelect(item) }
    }
}