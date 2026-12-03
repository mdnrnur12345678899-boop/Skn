package com.example.viewmodel

import android.app.Application
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.BalanceResult
import com.example.data.FacebookLanguages
import com.example.data.FbLanguageOption
import com.example.data.IntegrityGuard
import com.example.data.NoticeItem
import com.example.data.NoticeManager
import com.example.data.NumberAllocResult
import com.example.data.OtpManager
import com.example.data.PpCategory
import com.example.data.ProfilePhotoBank
import com.example.data.RcApiClient
import com.example.data.TerminalRangeItem
import com.example.data.TotpHelper
import com.example.data.Z
import com.example.data.copyToClipboard
import com.example.service.BackgroundPollingEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Random
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.regex.Pattern

sealed interface ActiveDialog {
    data object None : ActiveDialog
    data object RangePicker : ActiveDialog
    data object RcApiKey : ActiveDialog
    data object SpeedSelector : ActiveDialog
    data object Notices : ActiveDialog
    data object PasswordManager : ActiveDialog
    data object NamesManager : ActiveDialog
    data object MailMod : ActiveDialog
    data object SheetPreview : ActiveDialog
    data object OtpHistory : ActiveDialog
    data object LanguagePicker : ActiveDialog
    data object AutoPpPicker : ActiveDialog
    data class TwoFaSavePrompt(
        val uid: String,
        val cookies: String,
        val mode: Int
    ) : ActiveDialog
}

sealed interface WebCommand {
    data class LoadMainUrl(val url: String) : WebCommand
    data object ReloadMain : WebCommand
    data object GoBackMain : WebCommand
    data class EvalMainJs(val script: String) : WebCommand
    data class SetUserAgent(val ua: String) : WebCommand
    data class ApplyFbLocale(val locale: String, val reloadCurrent: Boolean) : WebCommand
    data object ClearSession : WebCommand
    data class ClearAndLoadBgCheck(val slotIndex: Int, val url: String) : WebCommand
    data class EvalBgJs(val slotIndex: Int, val script: String) : WebCommand
    data class StopBgCheck(val slotIndex: Int) : WebCommand
    data object StopAllBgChecks : WebCommand
    data class OpenTwoFaTab(val url: String) : WebCommand
    data class EvalTwoFaJs(val script: String) : WebCommand
    data object CloseTwoFaTab : WebCommand
    data class OpenAutoPpTab(val url: String) : WebCommand
    data class EvalAutoPpJs(val script: String) : WebCommand
    data class NativeTapAutoPp(val xRatio: Float, val yRatio: Float) : WebCommand
    data object CloseAutoPpTab : WebCommand
    data class ExportCsv(val csvData: String) : WebCommand
}

data class MainUiState(
    val rangeInput: String = "22467",
    val selectedRid: String = "22467",
    val resultStatus: String = "Result: Ready",
    val otpStatus: String = "OTP: -",
    val isDarkTheme: Boolean = true,
    val isDesktopMode: Boolean = false,
    val isCheckEnabled: Boolean = true,
    val speedMultiplier: Float = 2.0f,
    val sheetModeType: Int = 1,
    val fbLocale: String = "en_US",
    val rcApiKey: String = Z.DEFAULT_RC_API_KEY,
    val rcBaseUrl: String = Z.RC_BASE_URL,
    val savedPassword: String = "",
    val customNamesList: String = "",
    val mailModList: String = "",
    val dongVanApiKey: String = "",
    val savedSheetData: String = "",
    val last2FaSecret: String = "",
    val isAllocatingNumber: Boolean = false,
    val isVerifyingNumber: Boolean = false,
    val isFbAutomationFlowActive: Boolean = false,
    val isTwoFaTabOpen: Boolean = false,
    val isAutoPpTabOpen: Boolean = false,
    val autoPpCategory: PpCategory? = null,
    val autoPpPhotoIndex: Int = 0,
    val autoPpStatus: String = "Idle",
    val autoPpFilePath: String = "",
    val slot0Number: String = "",
    val slot0Status: String = "Idle",
    val slot1Number: String = "",
    val slot1Status: String = "Idle",
    val activeDialog: ActiveDialog = ActiveDialog.None,
    // Range Picker dialog state
    val rangeTabIndex: Int = 0,
    val rangeSearchQuery: String = "",
    val isRangesLoading: Boolean = false,
    val rangeStatusText: String = "Connecting to RC API...",
    val rangeBalanceText: String = "Checking...",
    val rangeItems: List<TerminalRangeItem> = emptyList(),
    // Startup notice popup (once per unseen notice ID until crossed out)
    val startupNoticePopup: NoticeItem? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val sp = appContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    private val _uiState = MutableStateFlow(loadInitialState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private val _webCommands = MutableSharedFlow<WebCommand>(extraBufferCapacity = 48)
    val webCommands: SharedFlow<WebCommand> = _webCommands.asSharedFlow()

    // Dual concurrent check slots (0 and 1)
    private val allocSessionToken = AtomicLong(0L)
    private val sessionWinnerClaimed = AtomicBoolean(false)
    private val currentTestingNumbers = arrayOf("", "")
    private val currentTestingRids = arrayOf("", "")
    private val slotErrorRetries = intArrayOf(0, 0)
    private val bgSlotJobs = arrayOf<Job?>(null, null)
    private val bgSlotTimeoutJobs = arrayOf<Job?>(null, null)

    private val mailOtpToken = AtomicLong(0L)
    private var mailOtpJob: Job? = null
    private var autoPpTimeoutJob: Job? = null

    private var fullRangesForTab: List<TerminalRangeItem> = emptyList()
    private var startupNoticeDismissedThisLaunch = false
    private var lastObservedOtpSeq = 0L

    var mobileUserAgent: String = ""

    private val defaultNameList = listOf(
        "David|Smith|male", "James|Johnson|male", "John|Williams|male", "Robert|Brown|male", "Michael|Jones|male",
        "William|Garcia|male", "Mary|Miller|female", "Patricia|Davis|female", "Jennifer|Rodriguez|female", "Linda|Martinez|female",
        "Elizabeth|Hernandez|female", "Barbara|Lopez|female", "Susan|Gonzalez|female", "Jessica|Wilson|female", "Sarah|Anderson|female"
    )

    init {
        OtpManager.loadFromPrefs(appContext)
        NoticeManager.ensureLoaded(appContext)
        BackgroundPollingEngine.ensureChannels(appContext)
        BackgroundPollingEngine.ensureNoticesPolling(appContext)

        val immediateUnseen = NoticeManager.getUnseenStartupNotice(appContext)
        if (immediateUnseen != null) {
            _uiState.update { it.copy(startupNoticePopup = immediateUnseen) }
        }

        viewModelScope.launch {
            try {
                BackgroundPollingEngine.fetchAndProcessNotices(appContext)
            } catch (_: Exception) {}
        }

        viewModelScope.launch {
            OtpManager.liveStatus.collect { live ->
                if (live != null && live.eventSeq > lastObservedOtpSeq) {
                    lastObservedOtpSeq = live.eventSeq
                    _uiState.update { it.copy(otpStatus = live.statusText) }
                    if (live.isReceived && live.otpCode.isNotEmpty()) {
                        showToast("✅ OTP Auto-Copied: ${live.otpCode}")
                    }
                }
            }
        }

        viewModelScope.launch {
            NoticeManager.notices.collect {
                if (!startupNoticeDismissedThisLaunch) {
                    val unseen = NoticeManager.getUnseenStartupNotice(appContext)
                    if (unseen != null && _uiState.value.startupNoticePopup?.id != unseen.id) {
                        _uiState.update { it.copy(startupNoticePopup = unseen) }
                    }
                }
            }
        }
    }

    private fun loadInitialState(): MainUiState {
        val savedPersistentRange = sp.getString(KEY_PERSISTENT_RANGE, "") ?: ""
        val savedSelected = sp.getString(KEY_SELECTED_RANGE, "") ?: ""
        val initialRange = savedPersistentRange.ifEmpty { savedSelected.ifEmpty { "22467" } }
        if (savedPersistentRange.isEmpty()) {
            sp.edit().putString(KEY_PERSISTENT_RANGE, initialRange).apply()
        }
        val savedNumber = sp.getString(KEY_LAST_ALLOCATED_NUMBER, "") ?: ""
        val initialResult = if (savedNumber.isNotEmpty()) "Number: +$savedNumber" else "Result: Ready"

        val storedKey = (sp.getString(KEY_RC_API_KEY, "") ?: "").trim()
        val effectiveKey = storedKey.ifEmpty {
            sp.edit().putString(KEY_RC_API_KEY, Z.DEFAULT_RC_API_KEY).apply()
            Z.DEFAULT_RC_API_KEY
        }

        if (sp.contains(KEY_RC_BASE_URL)) {
            sp.edit().remove(KEY_RC_BASE_URL).apply()
        }

        val storedLocale = (sp.getString(KEY_FB_LOCALE, "en_US") ?: "en_US").trim().ifEmpty { "en_US" }

        return MainUiState(
            rangeInput = initialRange,
            selectedRid = savedSelected.ifEmpty { initialRange },
            resultStatus = initialResult,
            isDarkTheme = sp.getBoolean(KEY_IS_DARK_THEME, true),
            isCheckEnabled = sp.getBoolean(KEY_CHECK_VERIFICATION, true),
            speedMultiplier = sp.getFloat(KEY_SPEED_MULTIPLIER, 2.0f),
            sheetModeType = sp.getInt(KEY_SHEET_MODE, 1),
            fbLocale = storedLocale,
            rcApiKey = effectiveKey,
            rcBaseUrl = Z.RC_BASE_URL,
            savedPassword = sp.getString(KEY_PASSWORD, "") ?: "",
            customNamesList = sp.getString(KEY_CUSTOM_NAMES_LIST, "") ?: "",
            mailModList = sp.getString(KEY_SAVED_MAIL_MOD_LIST, "") ?: "",
            dongVanApiKey = sp.getString(KEY_DONGVAN_API_KEY, "") ?: "",
            savedSheetData = sp.getString(KEY_SAVED_SHEET, "") ?: "",
            last2FaSecret = sp.getString(KEY_LAST_2FA_SECRET, "") ?: ""
        )
    }

    fun updateRangeInput(value: String) {
        _uiState.update { it.copy(rangeInput = value) }
        sp.edit().putString(KEY_PERSISTENT_RANGE, value).apply()
    }

    fun openDialog(dialog: ActiveDialog) {
        _uiState.update { it.copy(activeDialog = dialog) }
        if (dialog is ActiveDialog.RangePicker) {
            loadRangesForTab(_uiState.value.rangeTabIndex)
            refreshBalance()
        } else if (dialog is ActiveDialog.Notices) {
            NoticeManager.markAllRead(appContext)
            refreshNotices()
        } else if (dialog is ActiveDialog.SpeedSelector) {
            refreshNotices()
        }
    }

    fun dismissDialog() {
        _uiState.update { it.copy(activeDialog = ActiveDialog.None) }
    }

    fun openNoticesDialogFromNotification() {
        startupNoticeDismissedThisLaunch = true
        _uiState.value.startupNoticePopup?.let {
            NoticeManager.dismissStartupPopup(appContext, it.id)
        }
        NoticeManager.markAllRead(appContext)
        _uiState.update {
            it.copy(
                startupNoticePopup = null,
                activeDialog = ActiveDialog.Notices
            )
        }
        refreshNotices()
    }

    fun dismissStartupNoticePopup() {
        val current = _uiState.value.startupNoticePopup
        startupNoticeDismissedThisLaunch = true
        if (current != null) {
            NoticeManager.dismissStartupPopup(appContext, current.id)
        }
        _uiState.update { it.copy(startupNoticePopup = null) }
    }

    fun refreshNotices() {
        viewModelScope.launch {
            BackgroundPollingEngine.fetchAndProcessNotices(appContext)
        }
    }

    fun toggleTheme() {
        val next = !_uiState.value.isDarkTheme
        sp.edit().putBoolean(KEY_IS_DARK_THEME, next).apply()
        _uiState.update { it.copy(isDarkTheme = next) }
    }

    fun selectFacebookLanguage(option: FbLanguageOption) {
        sp.edit().putString(KEY_FB_LOCALE, option.locale).apply()
        _uiState.update {
            it.copy(
                fbLocale = option.locale,
                activeDialog = ActiveDialog.None
            )
        }
        _webCommands.tryEmit(WebCommand.ApplyFbLocale(option.locale, reloadCurrent = true))
        showToast("🌐 Language: ${option.nativeName} (${option.locale})")
    }

    fun toggleCheckVerification() {
        val next = !_uiState.value.isCheckEnabled
        sp.edit().putBoolean(KEY_CHECK_VERIFICATION, next).apply()
        _uiState.update { it.copy(isCheckEnabled = next) }
        showToast("Verification Check: ${if (next) "ON (2x Parallel)" else "OFF"}")
    }

    fun toggleDesktopMode() {
        val next = !_uiState.value.isDesktopMode
        _uiState.update { it.copy(isDesktopMode = next) }
        val ua = if (next) DESKTOP_UA else mobileUserAgent
        _webCommands.tryEmit(WebCommand.SetUserAgent(ua))
        _webCommands.tryEmit(WebCommand.ReloadMain)
        showToast(if (next) "Desktop Mode: ON" else "Desktop Mode: OFF")
    }

    fun setSheetMode(mode: Int) {
        sp.edit().putInt(KEY_SHEET_MODE, mode).apply()
        _uiState.update { it.copy(sheetModeType = mode) }
    }

    fun setSpeedMultiplier(speed: Float) {
        sp.edit().putFloat(KEY_SPEED_MULTIPLIER, speed).apply()
        _uiState.update { it.copy(speedMultiplier = speed, activeDialog = ActiveDialog.None) }
        showToast("Speed set to: ${speed}x")
    }

    fun saveRcApiConfig(apiKey: String): Boolean {
        val cleanKey = apiKey.trim()
        if (cleanKey.isNotEmpty() && (cleanKey.length != 15 || !cleanKey.startsWith(Z.KEY_PREFIX, ignoreCase = true))) {
            showToast("❌ Invalid API Key format (15 chars required)")
            return false
        }
        sp.edit()
            .putString(KEY_RC_API_KEY, cleanKey)
            .remove(KEY_RC_BASE_URL)
            .apply()
        _uiState.update { it.copy(rcApiKey = cleanKey, rcBaseUrl = Z.RC_BASE_URL, activeDialog = ActiveDialog.None) }
        refreshNotices()
        showToast("✅ RC API Key সফলভাবে সেভ করা হয়েছে।")
        return true
    }

    fun savePassword(pass: String) {
        val clean = pass.trim()
        sp.edit().putString(KEY_PASSWORD, clean).apply()
        _uiState.update { it.copy(savedPassword = clean, activeDialog = ActiveDialog.None) }
        showToast("Saved!")
    }

    fun saveCustomNames(namesText: String) {
        val clean = namesText.trim()
        sp.edit().putString(KEY_CUSTOM_NAMES_LIST, clean).putInt(KEY_NAME_INDEX, 0).apply()
        _uiState.update { it.copy(customNamesList = clean, activeDialog = ActiveDialog.None) }
        if (clean.isEmpty()) {
            showToast("✅ কাস্টম নাম ক্লিয়ার করা হয়েছে! ডিফল্ট নাম নেওয়া হবে।")
        } else {
            showToast("✅ কাস্টম নাম সেভ হয়েছে!")
        }
    }

    fun clearCustomNames() {
        sp.edit().remove(KEY_CUSTOM_NAMES_LIST).putInt(KEY_NAME_INDEX, 0).apply()
        _uiState.update { it.copy(customNamesList = "", activeDialog = ActiveDialog.None) }
        showToast("✅ ডিফল্ট নাম সক্রিয় করা হয়েছে!")
    }

    fun saveMailMod(listText: String, apiKey: String) {
        val cleanList = listText.trim()
        val cleanApi = apiKey.trim()
        sp.edit()
            .putString(KEY_SAVED_MAIL_MOD_LIST, cleanList)
            .putString(KEY_DONGVAN_API_KEY, cleanApi)
            .putInt(KEY_MAIL_MOD_INDEX, 0)
            .apply()
        _uiState.update {
            it.copy(mailModList = cleanList, dongVanApiKey = cleanApi, activeDialog = ActiveDialog.None)
        }
        showToast("Saved!")
    }

    fun onFbButtonClick() {
        if (_uiState.value.savedPassword.trim().isEmpty()) {
            _uiState.update { it.copy(resultStatus = "⚠️ Pass Set করুন!") }
            showToast("⚠️ স্থায়ী পাসওয়ার্ড সেট করা নেই! দয়া করে পাসওয়ার্ড সেট করুন।")
            openDialog(ActiveDialog.PasswordManager)
            return
        }
        if (_uiState.value.isAllocatingNumber || _uiState.value.isVerifyingNumber) {
            showToast("Number operation in progress...")
            return
        }
        val locale = _uiState.value.fbLocale
        val langName = FacebookLanguages.findByLocale(locale).nativeName
        _uiState.update { it.copy(isFbAutomationFlowActive = true) }
        _webCommands.tryEmit(WebCommand.ApplyFbLocale(locale, reloadCurrent = false))
        _webCommands.tryEmit(WebCommand.LoadMainUrl("${Z.FACEBOOK_REG_URL}locale=$locale"))
        showToast("🚀 FB Automation ($langName • ${_uiState.value.speedMultiplier}x)")
    }

    fun onMbasicClick() {
        _webCommands.tryEmit(WebCommand.LoadMainUrl(Z.FACEBOOK_MBASIC_URL))
    }

    fun onAutoPpClick() {
        openDialog(ActiveDialog.AutoPpPicker)
    }

    fun startAutoPpUpload(category: PpCategory) {
        dismissDialog()
        autoPpTimeoutJob?.cancel()
        viewModelScope.launch {
            val idx = ProfilePhotoBank.advanceAndGetIndex(appContext, category)
            val file = withContext(Dispatchers.IO) {
                ProfilePhotoBank.generateUploadFile(appContext, category, idx)
            }
            val alreadyOpen = _uiState.value.isAutoPpTabOpen
            _uiState.update {
                it.copy(
                    isAutoPpTabOpen = true,
                    autoPpCategory = category,
                    autoPpPhotoIndex = idx,
                    autoPpFilePath = file.absolutePath,
                    autoPpStatus = "Processing...",
                    resultStatus = "Auto PP: Processing..."
                )
            }
            if (alreadyOpen) {
                _webCommands.tryEmit(WebCommand.OpenAutoPpTab(Z.FACEBOOK_PROFILE_DESKTOP_URL))
            }
            autoPpTimeoutJob = viewModelScope.launch {
                delay(45_000L)
                if (_uiState.value.isAutoPpTabOpen) {
                    _uiState.update {
                        it.copy(
                            isAutoPpTabOpen = false,
                            autoPpStatus = "Timeout",
                            autoPpFilePath = "",
                            resultStatus = "Auto PP: Retry (Timeout)"
                        )
                    }
                    _webCommands.tryEmit(WebCommand.CloseAutoPpTab)
                    showToast("⚠️ Auto PP Timeout — আবার চেষ্টা করুন")
                }
            }
            showToast("⏳ Auto PP: Processing...")
        }
    }

    fun closeAutoPpTab() {
        autoPpTimeoutJob?.cancel()
        autoPpTimeoutJob = null
        _uiState.update {
            it.copy(
                isAutoPpTabOpen = false,
                autoPpStatus = "Idle",
                autoPpFilePath = ""
            )
        }
        _webCommands.tryEmit(WebCommand.CloseAutoPpTab)
    }

    fun onAutoPpPageFinished(url: String?) {
        if (!_uiState.value.isAutoPpTabOpen) return
        if (url != null && url.contains(Z.FB_DOMAIN)) {
            _webCommands.tryEmit(WebCommand.EvalAutoPpJs(buildAutoPpAutomationScript()))
        }
    }

    fun onAutoPpStatusUpdate(status: String) {
        if (_uiState.value.isAutoPpTabOpen && status.isNotBlank()) {
            if (status.contains("Log in to Facebook", ignoreCase = true) ||
                status.equals("LOGIN_REQUIRED", ignoreCase = true)
            ) {
                autoPpTimeoutJob?.cancel()
                autoPpTimeoutJob = null
                _uiState.update {
                    it.copy(
                        isAutoPpTabOpen = false,
                        autoPpStatus = "Login Required",
                        autoPpFilePath = "",
                        resultStatus = "Auto PP: Login First ⚠️"
                    )
                }
                _webCommands.tryEmit(WebCommand.CloseAutoPpTab)
                showToast("⚠️ আগে Main Web-এ Facebook লগইন করুন!")
                return
            }
            // Hide click-by-click steps: always display generic Processing...
            _uiState.update {
                it.copy(
                    autoPpStatus = "Processing...",
                    resultStatus = "Auto PP: Processing..."
                )
            }
        }
    }

    fun onAutoPpCompleted() {
        autoPpTimeoutJob?.cancel()
        autoPpTimeoutJob = null
        _uiState.update {
            it.copy(
                isAutoPpTabOpen = false,
                autoPpStatus = "✅ Profile Photo Uploaded & Saved!",
                autoPpFilePath = "",
                resultStatus = "Auto PP: Uploaded ✅"
            )
        }
        _webCommands.tryEmit(WebCommand.CloseAutoPpTab)
        _webCommands.tryEmit(WebCommand.ReloadMain)
        showToast("🎉 Profile Picture Uploaded! Refreshing...")
    }

    fun requestAutoPpNativeTap(xRatio: Float, yRatio: Float) {
        _webCommands.tryEmit(WebCommand.NativeTapAutoPp(xRatio, yRatio))
    }

    fun onBackOrReloadWeb() {
        _webCommands.tryEmit(WebCommand.GoBackMain)
    }

    fun onUidClick(cookies: String?) {
        if (!cookies.isNullOrEmpty()) {
            val matcher = Pattern.compile("c_user=(\\d+)").matcher(cookies)
            if (matcher.find()) {
                val uid = matcher.group(1) ?: ""
                copyToClipboard(appContext, "UID", uid, showToast = false)
                showToast("UID Copied: $uid")
            } else {
                showToast("UID পাওয়া যায়নি")
            }
        } else {
            showToast("কোনো কুকিজ নেই")
        }
    }

    fun onCookiesClick(cookies: String?) {
        if (!cookies.isNullOrEmpty()) {
            copyToClipboard(appContext, "Cookies", cookies, showToast = false)
            showToast("Cookies Copied!")
        } else {
            showToast("কোনো কুকিজ নেই!")
        }
    }

    fun onPassTap() {
        val pass = _uiState.value.savedPassword
        if (pass.isNotEmpty()) {
            copyToClipboard(appContext, "Password", pass, showToast = false)
            showToast("Password Copied!")
        } else {
            _uiState.update { it.copy(resultStatus = "⚠️ Pass Set করুন!") }
            showToast("⚠️ স্থায়ী পাসওয়ার্ড সেট করা নেই! দয়া করে পাসওয়ার্ড সেট করুন।")
            openDialog(ActiveDialog.PasswordManager)
        }
    }

    fun on2FaTabClick() {
        _uiState.update { it.copy(isTwoFaTabOpen = true) }
        _webCommands.tryEmit(WebCommand.OpenTwoFaTab(Z.FACEBOOK_2FA_URL))
        showToast("Opening 2FA Setup Tab...")
    }

    fun closeTwoFaTab() {
        _uiState.update { it.copy(isTwoFaTabOpen = false) }
        _webCommands.tryEmit(WebCommand.CloseTwoFaTab)
    }

    fun on2FaGenFromClipboard(clipText: String) {
        val cleanSecret = clipText.replace(Regex("[\\s\\-]"), "").trim().uppercase()
        if (cleanSecret.length >= 16) {
            try {
                val otpCode = TotpHelper.generateTOTP(cleanSecret)
                copyToClipboard(appContext, "2FA_CODE", otpCode, showToast = false)
                _uiState.update { it.copy(otpStatus = "2FA: $otpCode") }
                showToast("2FA: $otpCode")
            } catch (_: Exception) {
                showToast("Invalid 2FA Secret Key in clipboard")
            }
        } else {
            showToast("Copy a valid 2FA secret key first")
        }
    }

    fun onDeleteSessionClick() {
        cancelAllBgChecks()
        stopOtpPolling()
        stopMailModOtpPolling()
        autoPpTimeoutJob?.cancel()
        autoPpTimeoutJob = null
        _uiState.update {
            it.copy(
                isVerifyingNumber = false,
                isAllocatingNumber = false,
                isFbAutomationFlowActive = false,
                isTwoFaTabOpen = false,
                isAutoPpTabOpen = false,
                autoPpStatus = "Idle",
                autoPpFilePath = "",
                resultStatus = "Result: Ready",
                otpStatus = "OTP: -"
            )
        }
        _webCommands.tryEmit(WebCommand.ClearSession)
        _webCommands.tryEmit(WebCommand.ApplyFbLocale(_uiState.value.fbLocale, reloadCurrent = false))
        showToast("App Session Cleared!")
    }

    fun onGetManualClick() {
        val inputVal = _uiState.value.rangeInput.trim()
        if (inputVal.isEmpty()) {
            showToast("❌ অনুগ্রহ করে রেঞ্জ কোড লিখুন!")
            return
        }
        sp.edit().putString(KEY_PERSISTENT_RANGE, inputVal).apply()
        executeNumberAllocation(inputVal)
    }

    fun onRangeSelected(item: TerminalRangeItem) {
        sp.edit()
            .putString(KEY_PERSISTENT_RANGE, item.rid)
            .putString(KEY_SELECTED_RANGE, item.rid)
            .apply()
        _uiState.update {
            it.copy(
                rangeInput = item.rid,
                selectedRid = item.rid,
                activeDialog = ActiveDialog.None
            )
        }
        showToast("✅ Selected: ${item.rangeRaw}")
    }

    fun onRangeSearchQueryChange(query: String) {
        _uiState.update { it.copy(rangeSearchQuery = query) }
        applyRangeFilter()
    }

    fun loadRangesForTab(tabIndex: Int) {
        _uiState.update {
            it.copy(
                rangeTabIndex = tabIndex,
                isRangesLoading = true,
                rangeStatusText = "Fetching live data from API..."
            )
        }
        val apiKey = _uiState.value.rcApiKey.trim()
        val baseUrl = _uiState.value.rcBaseUrl.trim()

        if (apiKey.isEmpty()) {
            val fallback = listOf("22467", "26134", "22809", "23480", "6281", "1202", "44740", "88017").map {
                TerminalRangeItem("${it}XXX", it, tag = "Preset")
            }
            fullRangesForTab = fallback
            _uiState.update {
                it.copy(
                    isRangesLoading = false,
                    rangeBalanceText = "⚠️ API Key Not Set",
                    rangeStatusText = "⚠️ Set RC API Key from Menu for live traffic"
                )
            }
            applyRangeFilter()
            return
        }

        viewModelScope.launch {
            val res = RcApiClient.fetchRanges(baseUrl, apiKey, tabIndex)
            fullRangesForTab = res.items
            _uiState.update { it.copy(isRangesLoading = false) }
            if (res.items.isEmpty() && res.error.isNotEmpty()) {
                _uiState.update {
                    it.copy(
                        rangeItems = emptyList(),
                        rangeStatusText = "❌ ${res.error}"
                    )
                }
            } else {
                applyRangeFilter()
            }
        }
    }

    private fun refreshBalance() {
        val apiKey = _uiState.value.rcApiKey.trim()
        val baseUrl = _uiState.value.rcBaseUrl.trim()
        if (apiKey.isEmpty()) {
            _uiState.update { it.copy(rangeBalanceText = "⚠️ API Key Not Set") }
            return
        }
        viewModelScope.launch {
            val bal: BalanceResult = RcApiClient.fetchBalance(baseUrl, apiKey)
            if (bal.success) {
                _uiState.update {
                    it.copy(rangeBalanceText = "💰 ${bal.balance} ${bal.currency} • ${bal.totalOtps} OTPs")
                }
            }
        }
    }

    private fun applyRangeFilter() {
        val q = _uiState.value.rangeSearchQuery.trim().lowercase()
        val filtered = if (q.isEmpty()) {
            fullRangesForTab
        } else {
            fullRangesForTab.filter {
                it.rangeRaw.lowercase().contains(q) ||
                    it.rid.lowercase().contains(q) ||
                    it.tag.lowercase().contains(q)
            }
        }
        val tabLabel = when (_uiState.value.rangeTabIndex) {
            0 -> "Hot FB"
            1 -> "Live Access"
            else -> "All FB"
        }
        val status = if (filtered.isEmpty()) {
            "No ranges found in $tabLabel"
        } else {
            "Showing ${filtered.size} $tabLabel ranges • Tap to select"
        }
        _uiState.update { it.copy(rangeItems = filtered, rangeStatusText = status) }
    }

    fun requestAutoNumberFromJs() {
        val state = _uiState.value
        if (state.isFbAutomationFlowActive && !state.isAllocatingNumber && !state.isVerifyingNumber) {
            val rangeStr = state.rangeInput.trim().ifEmpty { state.selectedRid.ifEmpty { "22467" } }
            executeNumberAllocation(rangeStr)
        }
    }

    private fun executeNumberAllocation(rangeStr: String) {
        val state = _uiState.value
        if (state.isAllocatingNumber || state.isVerifyingNumber) return

        val apiKey = state.rcApiKey.trim()
        if (apiKey.isEmpty()) {
            _uiState.update { it.copy(resultStatus = "Result: Set API Key!") }
            showToast("⚠️ অনুগ্রহ করে Menu থেকে RC API Key সেট করুন!")
            return
        }

        val targetRid = rangeStr.replace(Regex("X+$"), "").trim()
        if (targetRid.isEmpty()) {
            _uiState.update { it.copy(resultStatus = "Result: Invalid Range") }
            return
        }

        if (!state.isCheckEnabled) {
            // Single allocation without background verification
            _uiState.update {
                it.copy(isAllocatingNumber = true, resultStatus = "Result: Allocating...")
            }
            viewModelScope.launch {
                when (val res = RcApiClient.allocateNumber(state.rcBaseUrl, apiKey, targetRid)) {
                    is NumberAllocResult.Success -> handleDirectAssignedNumber(res.number, targetRid)
                    is NumberAllocResult.OutOfStock -> _uiState.update {
                        it.copy(isAllocatingNumber = false, resultStatus = "Result: ${res.message}")
                    }
                    is NumberAllocResult.Error -> _uiState.update {
                        it.copy(isAllocatingNumber = false, resultStatus = "Result: ${res.message}")
                    }
                }
            }
            return
        }

        // Concurrent 2x parallel number allocation & isolated browser verification
        cancelAllBgChecks()
        val mySession = allocSessionToken.incrementAndGet()
        sessionWinnerClaimed.set(false)
        _uiState.update {
            it.copy(
                isAllocatingNumber = true,
                isVerifyingNumber = true,
                slot0Number = "",
                slot0Status = "Allocating...",
                slot1Number = "",
                slot1Status = "Allocating...",
                resultStatus = "Checking (2x): Allocating..."
            )
        }

        startBgSlotAllocation(slotIndex = 0, session = mySession, baseUrl = state.rcBaseUrl, apiKey = apiKey, targetRid = targetRid)
        startBgSlotAllocation(slotIndex = 1, session = mySession, baseUrl = state.rcBaseUrl, apiKey = apiKey, targetRid = targetRid)
    }

    private fun startBgSlotAllocation(
        slotIndex: Int,
        session: Long,
        baseUrl: String,
        apiKey: String,
        targetRid: String
    ) {
        bgSlotJobs[slotIndex]?.cancel()
        bgSlotJobs[slotIndex] = viewModelScope.launch {
            if (allocSessionToken.get() != session || sessionWinnerClaimed.get()) return@launch
            updateSlotUi(slotIndex, "", "Allocating...")

            when (val res = RcApiClient.allocateNumber(baseUrl, apiKey, targetRid)) {
                is NumberAllocResult.Success -> {
                    if (allocSessionToken.get() != session || sessionWinnerClaimed.get()) return@launch
                    val phoneNumber = res.number
                    currentTestingNumbers[slotIndex] = phoneNumber
                    currentTestingRids[slotIndex] = targetRid
                    slotErrorRetries[slotIndex] = 0
                    updateSlotUi(slotIndex, phoneNumber, "Clearing & Loading...")
                    updateDualCheckingStatus()

                    bgSlotTimeoutJobs[slotIndex]?.cancel()
                    bgSlotTimeoutJobs[slotIndex] = viewModelScope.launch {
                        delay(15000L)
                        if (allocSessionToken.get() == session && !sessionWinnerClaimed.get() && currentTestingNumbers[slotIndex] == phoneNumber) {
                            handleBgVerificationResult(slotIndex, isFresh = false, number = phoneNumber)
                        }
                    }

                    _webCommands.tryEmit(WebCommand.ClearAndLoadBgCheck(slotIndex, Z.FACEBOOK_IDENTIFY_URL))
                }
                is NumberAllocResult.OutOfStock -> {
                    if (allocSessionToken.get() != session || sessionWinnerClaimed.get()) return@launch
                    currentTestingNumbers[slotIndex] = ""
                    updateSlotUi(slotIndex, "", res.message)
                    if (currentTestingNumbers[1 - slotIndex].isEmpty()) {
                        _uiState.update {
                            it.copy(
                                isAllocatingNumber = false,
                                isVerifyingNumber = false,
                                resultStatus = "Result: ${res.message}"
                            )
                        }
                    }
                }
                is NumberAllocResult.Error -> {
                    if (allocSessionToken.get() != session || sessionWinnerClaimed.get()) return@launch
                    currentTestingNumbers[slotIndex] = ""
                    updateSlotUi(slotIndex, "", res.message)
                    if (currentTestingNumbers[1 - slotIndex].isEmpty()) {
                        _uiState.update {
                            it.copy(
                                isAllocatingNumber = false,
                                isVerifyingNumber = false,
                                resultStatus = "Result: ${res.message}"
                            )
                        }
                    }
                }
            }
        }
    }

    private fun updateSlotUi(slotIndex: Int, number: String, status: String) {
        _uiState.update {
            if (slotIndex == 0) it.copy(slot0Number = number, slot0Status = status)
            else it.copy(slot1Number = number, slot1Status = status)
        }
    }

    private fun updateDualCheckingStatus() {
        val n0 = currentTestingNumbers[0]
        val n1 = currentTestingNumbers[1]
        val label = when {
            n0.isNotEmpty() && n1.isNotEmpty() -> "Checking 2x: +$n0 | +$n1"
            n0.isNotEmpty() -> "Checking [1]: +$n0..."
            n1.isNotEmpty() -> "Checking [2]: +$n1..."
            else -> "Checking (2x): Allocating..."
        }
        _uiState.update { it.copy(resultStatus = label) }
    }

    private fun handleDirectAssignedNumber(phoneNumber: String, rid: String) {
        _uiState.update {
            it.copy(
                isAllocatingNumber = false,
                isVerifyingNumber = false,
                resultStatus = "Number: +$phoneNumber (No Check)"
            )
        }
        showToast("✅ Number: +$phoneNumber")
        sp.edit().putString(KEY_LAST_ALLOCATED_NUMBER, phoneNumber).apply()
        OtpManager.addNumber(appContext, phoneNumber, rid)
        copyToClipboard(appContext, "FB_NUMBER", phoneNumber, showToast = false)
        injectNumberToWebView(phoneNumber)
        startOtpPolling(_uiState.value.rcApiKey, _uiState.value.rcBaseUrl, phoneNumber)
    }

    fun onBgPageFinished(slotIndex: Int) {
        if (slotIndex !in 0..1) return
        val num = currentTestingNumbers[slotIndex]
        if (_uiState.value.isVerifyingNumber && !sessionWinnerClaimed.get() && num.isNotEmpty()) {
            _webCommands.tryEmit(WebCommand.EvalBgJs(slotIndex, buildBgIdentifyScript(slotIndex, num)))
        }
    }

    fun onBgSubmitted(slotIndex: Int, phoneNumber: String) {
        if (slotIndex !in 0..1) return
        if (_uiState.value.isVerifyingNumber && !sessionWinnerClaimed.get() && currentTestingNumbers[slotIndex] == phoneNumber) {
            updateSlotUi(slotIndex, phoneNumber, "Checking FB...")
        }
    }

    fun handleBgSomethingWrong(slotIndex: Int, phoneNumber: String) {
        if (slotIndex !in 0..1) return
        if (!_uiState.value.isVerifyingNumber || sessionWinnerClaimed.get() || currentTestingNumbers[slotIndex] != phoneNumber) return

        val retries = slotErrorRetries[slotIndex]
        if (retries < 2) {
            slotErrorRetries[slotIndex] = retries + 1
            updateSlotUi(slotIndex, phoneNumber, "Resetting (${retries + 1})...")
            val session = allocSessionToken.get()
            bgSlotTimeoutJobs[slotIndex]?.cancel()
            bgSlotTimeoutJobs[slotIndex] = viewModelScope.launch {
                delay(15000L)
                if (allocSessionToken.get() == session && !sessionWinnerClaimed.get() && currentTestingNumbers[slotIndex] == phoneNumber) {
                    handleBgVerificationResult(slotIndex, isFresh = false, number = phoneNumber)
                }
            }
            _webCommands.tryEmit(WebCommand.ClearAndLoadBgCheck(slotIndex, Z.FACEBOOK_IDENTIFY_URL))
        } else {
            handleBgVerificationResult(slotIndex, isFresh = false, number = phoneNumber)
        }
    }

    fun handleBgVerificationResult(slotIndex: Int, isFresh: Boolean, number: String) {
        if (slotIndex !in 0..1) return
        if (!_uiState.value.isVerifyingNumber || number != currentTestingNumbers[slotIndex]) return

        bgSlotTimeoutJobs[slotIndex]?.cancel()

        if (isFresh) {
            if (!sessionWinnerClaimed.compareAndSet(false, true)) {
                return
            }
            val rid = currentTestingRids[slotIndex]
            updateSlotUi(slotIndex, number, "Fresh ✅")
            cancelAllBgChecks()

            _uiState.update {
                it.copy(
                    isVerifyingNumber = false,
                    isAllocatingNumber = false,
                    resultStatus = "Number: +$number (Fresh)"
                )
            }
            showToast("✅ Browser ${slotIndex + 1} Fresh: +$number")
            sp.edit().putString(KEY_LAST_ALLOCATED_NUMBER, number).apply()
            OtpManager.addNumber(appContext, number, rid)
            copyToClipboard(appContext, "FB_NUMBER", number, showToast = false)
            injectNumberToWebView(number)
            startOtpPolling(_uiState.value.rcApiKey, _uiState.value.rcBaseUrl, number)
        } else {
            if (sessionWinnerClaimed.get()) return
            val session = allocSessionToken.get()
            val rid = currentTestingRids[slotIndex].ifEmpty {
                _uiState.value.rangeInput.trim().ifEmpty { "22467" }
            }
            currentTestingNumbers[slotIndex] = ""
            updateSlotUi(slotIndex, number, "Used ❌")
            _webCommands.tryEmit(WebCommand.StopBgCheck(slotIndex))
            _uiState.update { it.copy(resultStatus = "Used: +$number (Retrying Browser ${slotIndex + 1})...") }

            val state = _uiState.value
            bgSlotJobs[slotIndex]?.cancel()
            bgSlotJobs[slotIndex] = viewModelScope.launch {
                delay(250L)
                if (allocSessionToken.get() == session && !sessionWinnerClaimed.get()) {
                    startBgSlotAllocation(
                        slotIndex = slotIndex,
                        session = session,
                        baseUrl = state.rcBaseUrl,
                        apiKey = state.rcApiKey.trim(),
                        targetRid = rid
                    )
                }
            }
        }
    }

    private fun cancelAllBgChecks() {
        allocSessionToken.incrementAndGet()
        for (i in 0..1) {
            bgSlotJobs[i]?.cancel()
            bgSlotJobs[i] = null
            bgSlotTimeoutJobs[i]?.cancel()
            bgSlotTimeoutJobs[i] = null
            currentTestingNumbers[i] = ""
            currentTestingRids[i] = ""
            slotErrorRetries[i] = 0
        }
        _webCommands.tryEmit(WebCommand.StopAllBgChecks)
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
        _webCommands.tryEmit(WebCommand.EvalMainJs(injectScript))
    }

    private fun startOtpPolling(apiKey: String, basePath: String, targetNumber: String) {
        BackgroundPollingEngine.startOtpPolling(appContext, basePath, apiKey, targetNumber)
    }

    private fun stopOtpPolling() {
        BackgroundPollingEngine.stopOtpPolling()
    }

    fun onMailRClick() {
        val mailsText = _uiState.value.mailModList
        if (mailsText.isEmpty()) {
            showToast("⚠️ Mail Mod সেট করা নেই! Menu থেকে Mail Mod যোগ করুন।")
            openDialog(ActiveDialog.MailMod)
            return
        }
        val lines = mailsText.trim().split("\n").map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return

        var currentIndex = sp.getInt(KEY_MAIL_MOD_INDEX, 0)
        if (currentIndex >= lines.size) currentIndex = 0
        val currentLine = lines[currentIndex]
        sp.edit()
            .putInt(KEY_MAIL_MOD_INDEX, currentIndex + 1)
            .putString(KEY_LAST_USED_MAIL_DETAILS, currentLine)
            .apply()

        val parts = currentLine.split("|")
        val email = parts.getOrNull(0)?.trim() ?: ""
        val password = parts.getOrNull(1)?.trim() ?: ""
        val refreshToken = parts.getOrNull(2)?.trim() ?: ""
        val clientId = parts.getOrNull(3)?.trim() ?: ""
        if (email.isEmpty()) return

        copyToClipboard(appContext, "Mail", email, showToast = false)
        _uiState.update { it.copy(otpStatus = "Mail: $email") }
        showToast("Mail Copied: $email")
        startMailModOtpPolling(email, password, refreshToken, clientId)
    }

    private fun startMailModOtpPolling(email: String, pass: String, rToken: String, cId: String) {
        stopMailModOtpPolling()
        val myToken = mailOtpToken.incrementAndGet()
        val dvApiKey = _uiState.value.dongVanApiKey.ifEmpty { Z.DEFAULT_DONGVAN_API_KEY }

        mailOtpJob = viewModelScope.launch {
            while (isActive && mailOtpToken.get() == myToken) {
                val code = RcApiClient.fetchDongVanOtp(email, pass, rToken, cId, dvApiKey)
                if (mailOtpToken.get() != myToken) break
                if (!code.isNullOrEmpty()) {
                    _uiState.update { it.copy(otpStatus = "Mail OTP: $code") }
                    OtpManager.setPendingAutoCopyOtp(appContext, code)
                    copyToClipboard(appContext, "MAIL_OTP", code, showToast = false)
                    BackgroundPollingEngine.showOtpNotification(appContext, code, "Email: $email")
                    stopMailModOtpPolling()
                    break
                }
                delay(4000L)
            }
        }
    }

    private fun stopMailModOtpPolling() {
        mailOtpToken.incrementAndGet()
        mailOtpJob?.cancel()
        mailOtpJob = null
    }

    fun handleTwoFaKeyExtracted(secretKey: String) {
        try {
            val cleanKey = secretKey.trim().uppercase()
            val rawForTotp = cleanKey.replace(Regex("[\\s\\-]"), "")
            val otpCode = TotpHelper.generateTOTP(rawForTotp)

            sp.edit().putString(KEY_LAST_2FA_SECRET, cleanKey).apply()
            _uiState.update { it.copy(last2FaSecret = cleanKey) }

            copyToClipboard(appContext, "2FA_SECRET", cleanKey, showToast = false)
            showToast("Key: $cleanKey\nCode: $otpCode")
            _webCommands.tryEmit(WebCommand.EvalTwoFaJs("window.generatedTotpCode = '$otpCode';"))
        } catch (_: Exception) {}
    }

    fun handleAuto2FaGeneration(secret: String) {
        try {
            val cleanSecret = secret.replace(Regex("[\\s\\-]"), "").trim().uppercase()
            val otpCode = TotpHelper.generateTOTP(cleanSecret)
            showToast("2FA Code: $otpCode")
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
            _webCommands.tryEmit(WebCommand.EvalMainJs(script))
        } catch (_: Exception) {}
    }

    fun onSaveSheetClick(rawCookies: String?) {
        val cookies = getOptimizedCookieString(rawCookies ?: "")
        var uid = ""
        if (cookies.isNotEmpty()) {
            val matcher = Pattern.compile("c_user=(\\d+)").matcher(cookies)
            if (matcher.find()) uid = matcher.group(1) ?: ""
        }
        if (uid.isEmpty()) {
            showToast("UID পাওয়া যায়নি!")
            return
        }

        val existingData = _uiState.value.savedSheetData
        val rows = existingData.trim().split("\n").filter { it.isNotEmpty() }
        for (row in rows) {
            val parts = row.split(",")
            if (parts.isNotEmpty() && parts[0].trim() == uid) {
                showToast("⚠️ UID $uid ইতিমধ্যে সেভ করা আছে!")
                return
            }
        }

        val mode = _uiState.value.sheetModeType
        if (mode == 2 || mode == 4 || mode == 5 || mode == 6) {
            openDialog(ActiveDialog.TwoFaSavePrompt(uid = uid, cookies = cookies, mode = mode))
            return
        }

        val password = _uiState.value.savedPassword
        val safeCookie = "\"$cookies\""
        val lastMail = sp.getString(KEY_LAST_USED_MAIL_DETAILS, "") ?: ""
        val newRow = when (mode) {
            1 -> "$uid,$password,$safeCookie\n"
            3 -> "$uid,$password,$safeCookie,\"$lastMail\"\n"
            else -> "$uid,$password,$safeCookie\n"
        }
        appendSheetRow(newRow)
    }

    fun saveTwoFaPromptRow(uid: String, cookies: String, mode: Int, secretKey: String) {
        val cleanSecret = secretKey.trim()
        if (cleanSecret.isEmpty()) {
            showToast("2FA Secret Key দিন!")
            return
        }
        val password = _uiState.value.savedPassword
        val lastMail = sp.getString(KEY_LAST_USED_MAIL_DETAILS, "") ?: ""
        val newRow = when (mode) {
            2 -> "$uid,$password,$cleanSecret\n"
            4 -> "$uid,$password,\"$cookies\",$cleanSecret\n"
            5 -> "$uid,$password,$cleanSecret,\"$cookies\"\n"
            6 -> "$uid,$password,$cleanSecret,\"$lastMail\"\n"
            else -> "$uid,$password,\"$cookies\"\n"
        }
        appendSheetRow(newRow)
        dismissDialog()
    }

    private fun appendSheetRow(newRow: String) {
        val updated = _uiState.value.savedSheetData + newRow
        sp.edit().putString(KEY_SAVED_SHEET, updated).apply()
        _uiState.update { it.copy(savedSheetData = updated) }
        showToast("✅ শিটে সেভ হয়েছে! (View Sheet থেকে ডাউনলোড করতে পারবেন)")
    }

    fun clearSheetData() {
        sp.edit().remove(KEY_SAVED_SHEET).apply()
        _uiState.update { it.copy(savedSheetData = "") }
        showToast("Cleared!")
    }

    fun exportSheetCsv() {
        val data = _uiState.value.savedSheetData
        if (data.trim().isEmpty()) {
            showToast("⚠️ শিটে কোনো ডাটা নেই!")
            return
        }
        _webCommands.tryEmit(WebCommand.ExportCsv(data))
    }

    fun copyAllSheetExcelFormat() {
        val sheetData = _uiState.value.savedSheetData
        if (sheetData.trim().isEmpty()) {
            showToast("কোনো ডাটা নেই!")
            return
        }
        val rows = sheetData.trim().split("\n").filter { it.isNotEmpty() }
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
        copyToClipboard(appContext, "ALL_ACCOUNTS_EXCEL", formattedSheetData, showToast = false)
        showToast("✅ Copied for Excel/Google Sheets!")
    }

    fun onMainWebPageFinished(url: String?) {
        val isRegPage = url != null && (
            url.contains(Z.FB_LIMITED_REG_PATH) ||
                url.contains(Z.FB_REG_PATH) ||
                url.contains("mreg") ||
                url.contains("r.php") ||
                url.contains("/registration")
            )
        if (isRegPage || (_uiState.value.isFbAutomationFlowActive && url != null && url.contains(Z.FB_DOMAIN))) {
            _webCommands.tryEmit(WebCommand.EvalMainJs(buildFbAutomationScript()))
        }
    }

    fun onTwoFaPageFinished() {
        _webCommands.tryEmit(WebCommand.EvalTwoFaJs(buildTwoFaAutomationScript()))
    }

    private fun buildAutoPpAutomationScript(): String {
        return """
            (function() {
                if (window.autoPpRunnerActive) return;
                window.autoPpRunnerActive = true;

                var step = {
                    clickedAvatar: false,
                    avatarTryTicks: 0,
                    avatarRetries: 0,
                    clickedChoose: false,
                    chooseTryTicks: 0,
                    chooseRetries: 0,
                    triggeredUpload: false,
                    uploadTryTicks: 0,
                    uploadRetries: 0,
                    saveSeenTicks: 0,
                    clickedSave: false,
                    saveWaitTicks: 0,
                    done: false,
                    ticks: 0
                };

                function report(msg) {
                    if (window.AutoPpBridge && typeof window.AutoPpBridge.onStatus === 'function') {
                        window.AutoPpBridge.onStatus(msg);
                    }
                }

                function getBtnText(el) {
                    return (el.innerText || el.textContent || el.value || el.getAttribute('aria-label') || '').trim();
                }

                function isVisible(el) {
                    if (!el) return false;
                    var rect = el.getBoundingClientRect ? el.getBoundingClientRect() : null;
                    return (el.offsetWidth > 0 && el.offsetHeight > 0) || (rect && rect.width > 0 && rect.height > 0);
                }

                function isEnabled(el) {
                    return el && !el.disabled && el.getAttribute('aria-disabled') !== 'true';
                }

                function tapElement(el) {
                    try { el.scrollIntoView({ block: 'nearest', inline: 'nearest' }); } catch (e) {}
                    var rect = el.getBoundingClientRect();
                    var vv = window.visualViewport;
                    var xRatio, yRatio;
                    if (vv && vv.width > 0 && vv.height > 0) {
                        xRatio = (rect.left + rect.width / 2 - vv.offsetLeft) / vv.width;
                        yRatio = (rect.top + rect.height / 2 - vv.offsetTop) / vv.height;
                    } else {
                        xRatio = (rect.left + rect.width / 2) / (window.innerWidth || 1);
                        yRatio = (rect.top + rect.height / 2) / (window.innerHeight || 1);
                    }
                    if (window.AutoPpBridge && typeof window.AutoPpBridge.tapAtRatio === 'function' &&
                        xRatio > 0.01 && xRatio < 0.99 && yRatio > 0.01 && yRatio < 0.99) {
                        window.AutoPpBridge.tapAtRatio(xRatio, yRatio);
                    } else {
                        el.click();
                    }
                }

                var isRunningStep = false;
                function autoPpLoop() {
                    if (step.done || isRunningStep) return;
                    isRunningStep = true;
                    try {
                        step.ticks++;

                        // Auto-dismiss cookie consent modal if present
                        var cookieBtns = document.querySelectorAll('div[role="dialog"] button, div[role="dialog"] div[role="button"]');
                        for (var c = 0; c < cookieBtns.length; c++) {
                            var cTxt = getBtnText(cookieBtns[c]);
                            if (isVisible(cookieBtns[c]) && isEnabled(cookieBtns[c]) &&
                                /^(Allow all cookies|Accept all|Allow essential and optional cookies)$/i.test(cTxt)) {
                                cookieBtns[c].click();
                                return;
                            }
                        }

                        // Check login gate
                        var loginPass = document.querySelector('input[name="pass"], input#pass');
                        var loginEmail = document.querySelector('input[name="email"], input#email');
                        if (loginPass && loginEmail && isVisible(loginPass)) {
                            report("LOGIN_REQUIRED");
                            return;
                        }

                        // Step 5: Wait for dialog to close after clicking Save
                        if (step.clickedSave) {
                            var dialog = document.querySelector('div[role="dialog"]');
                            if (!dialog) {
                                step.done = true;
                                report("Profile Picture Upload Completed!");
                                setTimeout(function() {
                                    if (window.AutoPpBridge && typeof window.AutoPpBridge.onCompleted === 'function') {
                                        window.AutoPpBridge.onCompleted();
                                    }
                                }, 300);
                                return;
                            }
                            if ((step.ticks - step.saveWaitTicks) === 12) {
                                // Nudge Save once again if modal is still open
                                var retrySave = document.querySelectorAll('div[role="dialog"] div[role="button"], div[role="dialog"] button');
                                for (var rs = 0; rs < retrySave.length; rs++) {
                                    if (isVisible(retrySave[rs]) && isEnabled(retrySave[rs]) &&
                                        /^(Save|Save photo|Save picture|সেভ করুন|সংরক্ষণ করুন|সেভ|Simpan|Guardar|Enregistrer|Speichern|Salvar|Salva|Сохранить|حفظ|Lưu|บันทึก|保存|저장)$/i.test(getBtnText(retrySave[rs]))) {
                                        retrySave[rs].click();
                                        break;
                                    }
                                }
                            }
                            if (step.ticks - step.saveWaitTicks > 35) {
                                step.done = true;
                                if (window.AutoPpBridge && typeof window.AutoPpBridge.onCompleted === 'function') {
                                    window.AutoPpBridge.onCompleted();
                                }
                            }
                            return;
                        }

                        // Step 4: Look for Save button inside preview/cropper dialog once photo is chosen
                        if (window.autoPpFileChosen || step.triggeredUpload) {
                            var saveCandidates = document.querySelectorAll('div[role="dialog"] div[role="button"], div[role="dialog"] button, div[role="button"], button');
                            for (var i = 0; i < saveCandidates.length; i++) {
                                var sBtn = saveCandidates[i];
                                var sTxt = getBtnText(sBtn);
                                if (isVisible(sBtn) && isEnabled(sBtn) &&
                                    /^(Save|Save photo|Save picture|সেভ করুন|সংরক্ষণ করুন|সেভ|Simpan|Guardar|Enregistrer|Speichern|Salvar|Salva|Сохранить|حفظ|Lưu|บันทึก|保存|저장)$/i.test(sTxt)) {
                                    if (step.saveSeenTicks === 0) {
                                        step.saveSeenTicks = step.ticks;
                                        report("Saving Profile Picture...");
                                        return;
                                    }
                                    if (step.ticks - step.saveSeenTicks >= 1) {
                                        step.clickedSave = true;
                                        step.saveWaitTicks = step.ticks;
                                        report("Saving Profile Picture...");
                                        sBtn.click();
                                        tapElement(sBtn);
                                    }
                                    return;
                                }
                            }
                        }

                        // Retry upload trigger if file chooser wasn't called yet (~1.2s at 180ms ticks = 7 ticks)
                        if (step.triggeredUpload && !window.autoPpFileChosen && (step.ticks - step.uploadTryTicks) >= 7 && step.uploadRetries < 8) {
                            step.triggeredUpload = false;
                            step.uploadRetries++;
                        }

                        // Step 3: Inside "Choose profile picture" / "Update profile picture" dialog, perform real native tap on Upload photo
                        if ((step.clickedChoose || document.querySelector('div[role="dialog"]')) && !step.triggeredUpload && !window.autoPpFileChosen) {
                            var uploadBtns = document.querySelectorAll('div[role="dialog"] div[role="button"], div[role="dialog"] button, div[role="dialog"] span, div[role="button"], button');
                            for (var u = 0; u < uploadBtns.length; u++) {
                                var ub = uploadBtns[u];
                                var uTxt = getBtnText(ub);
                                var clickableUb = ub.closest('[role="button"], button, label');
                                if (clickableUb && isVisible(clickableUb) && uTxt.length < 40 &&
                                    /(upload photo|upload picture|upload from device|ছবি আপলোড|ফটো আপলোড|unggah foto|subir foto|ajouter une photo|foto hochladen|carregar foto|загрузить фото|تحميل صورة|tải ảnh lên|อัปโหลดรูป)/i.test(uTxt)) {
                                    if (isEnabled(clickableUb)) {
                                        step.triggeredUpload = true;
                                        step.uploadTryTicks = step.ticks;
                                        report("Auto Uploading Photo...");
                                        tapElement(clickableUb);
                                        return;
                                    }
                                }
                            }

                            var dialogInputs = document.querySelectorAll('div[role="dialog"] input[type="file"]');
                            for (var f = 0; f < dialogInputs.length; f++) {
                                var inp = dialogInputs[f];
                                if (inp && (!inp.files || inp.files.length === 0)) {
                                    step.triggeredUpload = true;
                                    step.uploadTryTicks = step.ticks;
                                    report("Auto Uploading Photo...");
                                    inp.click();
                                    return;
                                }
                            }
                        }

                        // Retry Choose menu item if dialog didn't appear
                        if (step.clickedChoose && !document.querySelector('div[role="dialog"]') && !window.autoPpFileChosen && (step.ticks - step.chooseTryTicks) >= 6 && step.chooseRetries < 5) {
                            step.clickedChoose = false;
                            step.chooseRetries++;
                        }

                        // Step 2: Click "Choose profile picture" / "Update profile picture" from the menu opened by avatar click
                        if (step.clickedAvatar && !step.clickedChoose) {
                            var menuItems = document.querySelectorAll('div[role="menuitem"], a[role="menuitem"], div[role="menu"] div[role="button"], div[role="menu"] a, div[role="button"], a[role="button"], span');
                            for (var m = 0; m < menuItems.length; m++) {
                                var mi = menuItems[m];
                                var clickTarget = mi.closest('[role="menuitem"], [role="button"], a');
                                var mTxt = (mi.innerText || '').trim();
                                if (clickTarget && isVisible(clickTarget) && mTxt.length > 0 && mTxt.length < 45 &&
                                    /^(Choose profile picture|Select profile picture|Update profile picture|Add profile picture|Change profile picture|প্রোফাইল ছবি বাছাই করুন|প্রোফাইল ছবি বেছে নিন|প্রোফাইল ছবি পরিবর্তন করুন|প্রোফাইল ছবি আপডেট করুন|প্রোফাইল ছবি যোগ করুন|Pilih foto profil|Elegir foto de perfil|Choisir une photo de perfil|Selecionar foto do perfil|Profilbild auswählen|Выбрать фото профиля|اختر صورة الملف الشخصي|Chọn ảnh đại diện|เลือกรูปโปรไฟล์)$/i.test(mTxt)) {
                                    step.clickedChoose = true;
                                    step.chooseTryTicks = step.ticks;
                                    report("Selecting Choose Profile Picture...");
                                    if (step.chooseRetries === 0) {
                                        clickTarget.click();
                                    } else {
                                        tapElement(clickTarget);
                                    }
                                    return;
                                }
                            }
                        }

                        // Retry Avatar click if menu didn't appear
                        if (step.clickedAvatar && !step.clickedChoose && !document.querySelector('div[role="dialog"]') && (step.ticks - step.avatarTryTicks) >= 6 && step.avatarRetries < 5) {
                            step.clickedAvatar = false;
                            step.avatarRetries++;
                        }

                        // Step 1: On Desktop Profile page, click profile avatar / camera icon
                        if (!step.clickedAvatar) {
                            var avatarSelectors = [
                                'div[aria-label*="Update profile picture" i]',
                                'div[aria-label*="Add a profile picture" i]',
                                'div[aria-label*="Change profile picture" i]',
                                'div[aria-label*="Profile picture actions" i]',
                                'div[aria-label*="profile picture" i][role="button"]',
                                'a[aria-label*="profile picture" i]',
                                'div[role="button"][aria-label*="প্রোফাইল ছবি" i]',
                                'div[role="button"][aria-label*="Foto profil" i]'
                            ];
                            for (var s = 0; s < avatarSelectors.length; s++) {
                                var target = document.querySelector(avatarSelectors[s]);
                                if (isVisible(target)) {
                                    step.clickedAvatar = true;
                                    step.avatarTryTicks = step.ticks;
                                    report("Opening Profile Picture Picker...");
                                    if (step.avatarRetries === 0) {
                                        target.click();
                                    } else {
                                        tapElement(target);
                                    }
                                    return;
                                }
                            }
                        }
                    } finally {
                        isRunningStep = false;
                    }
                }

                if (window.MutationObserver && document.body) {
                    var obsScheduled = false;
                    var obs = new MutationObserver(function() {
                        if (step.done || obsScheduled) return;
                        obsScheduled = true;
                        setTimeout(function() {
                            obsScheduled = false;
                            autoPpLoop();
                        }, 70);
                    });
                    obs.observe(document.body, { childList: true, subtree: true });
                }

                setInterval(autoPpLoop, 180);
                setTimeout(autoPpLoop, 120);
            })();
        """.trimIndent()
    }

    private fun getNextNameFromStore(): Triple<String, String, String> {
        val customNamesStr = _uiState.value.customNamesList
        if (customNamesStr.trim().isNotEmpty()) {
            val lines = customNamesStr.trim().split("\n").map { it.trim() }.filter { it.isNotEmpty() }
            if (lines.isNotEmpty()) {
                var currentIndex = sp.getInt(KEY_NAME_INDEX, 0)
                if (currentIndex >= lines.size) currentIndex = 0
                val line = lines[currentIndex]
                sp.edit().putInt(KEY_NAME_INDEX, currentIndex + 1).apply()

                val parts = if (line.contains("|")) line.split("|") else line.split(" ")
                val fName = parts.getOrNull(0)?.trim() ?: "David"
                val lName = parts.getOrNull(1)?.trim() ?: "Smith"
                val gender = parts.getOrNull(2)?.trim()?.lowercase() ?: "male"
                return Triple(fName, lName, if (gender.startsWith("f")) "female" else "male")
            }
        }

        var currentIndex = sp.getInt(KEY_NAME_INDEX, 0)
        if (currentIndex >= defaultNameList.size) currentIndex = 0
        val line = defaultNameList[currentIndex]
        sp.edit().putInt(KEY_NAME_INDEX, currentIndex + 1).apply()

        val parts = if (line.contains("|")) line.split("|") else line.split(" ")
        val fName = parts.getOrNull(0)?.trim() ?: "David"
        val lName = parts.getOrNull(1)?.trim() ?: "Smith"
        val gender = parts.getOrNull(2)?.trim()?.lowercase() ?: "male"
        return Triple(fName, lName, if (gender.startsWith("f")) "female" else "male")
    }

    private fun getOptimizedCookieString(rawCookies: String): String {
        if (rawCookies.isEmpty()) return ""
        val cookiesList = rawCookies.split(";").map { it.trim() }.filter { it.isNotEmpty() }
        val sortedCookies = cookiesList.sortedWith { c1, c2 ->
            getCookiePriority(c1).compareTo(getCookiePriority(c2))
        }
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

    private fun buildFbAutomationScript(): String {
        val random = Random()
        val (fName, lName, genderType) = getNextNameFromStore()
        val genderValue = if (genderType == "female") "1" else "2"
        val birthYear = 1996 + random.nextInt(8)
        val birthMonth = 1 + random.nextInt(12)
        val birthDay = 1 + random.nextInt(28)
        val savedPass = _uiState.value.savedPassword
        val speed = _uiState.value.speedMultiplier.toDouble()

        val dynamicSpeedInterval = (120.0 / speed).toInt().coerceIn(30, 2000)
        val stepClickDelay = (60.0 / speed).toInt().coerceIn(10, 1500)

        return """
            (function() {
                if (window.fbAutoRunnerStarted) return;
                window.fbAutoRunnerStarted = true;

                function setVal(element, value) {
                    var valueSetter = Object.getOwnPropertyDescriptor(element, 'value')?.set || Object.getOwnPropertyDescriptor(Object.getPrototypeOf(element), 'value')?.set;
                    if (valueSetter) valueSetter.call(element, value); else element.value = value;
                    element.dispatchEvent(new Event('input', { bubbles: true }));
                    element.dispatchEvent(new Event('change', { bubbles: true }));
                }

                // Multilingual Next / Sign Up / Continue keywords covering all Facebook supported languages
                var positiveWords = [
                    'next', 'sign up', 'continue', 'get started', 'create',
                    'পরবর্তী', 'সাইন আপ', 'চালিয়ে যান', 'এগিয়ে যান',
                    'आगे', 'साइन अप', 'जारी रखें',
                    'lanjut', 'lanjutkan', 'daftar', 'berikutnya',
                    'siguiente', 'registrarte', 'continuar',
                    'suivant', 's’inscrire', 's\'inscrire', 'continuer',
                    'avançar', 'avancar', 'cadastre-se', 'cadastrar', 'continuar',
                    'weiter', 'registrieren', 'fortfahren',
                    'avanti', 'iscriviti', 'continua',
                    'ileri', 'kaydol', 'devam',
                    'tiếp', 'đăng ký', 'tiếp tục',
                    'ถัดไป', 'สมัคร', 'ดำเนินการต่อ',
                    'التالي', 'تسجيل', 'متابعة', 'إنشاء',
                    'далее', 'регистрация', 'продолжить',
                    'далі', 'реєстрація',
                    'seterusnya', 'daftar',
                    'susunod', 'mag-sign up', 'magpatuloy',
                    '次へ', '登録', '次へ進む',
                    '다음', '가입', '계속',
                    '下一步', '註冊', '注册', '继续', '繼續',
                    'آگے', 'سائن اپ', 'جاری رکھیں',
                    'بعدی', 'ثبت نام', 'ادامه',
                    'अर्को', 'साइन अप',
                    'पुढे', 'नोंदणी',
                    'அடுத்து', 'பதிவு',
                    'తదుపరి', 'సైన్ అప్',
                    'આગળ', 'સાઇન અપ',
                    'ਅੱਗੇ', 'ਸਾਈਨ ਅੱਪ',
                    'ಮುಂದೆ', 'ಸೈನ್ ಅಪ್',
                    'അടുത്തത്', 'സൈൻ അപ്പ്',
                    'ඉදිරියට', 'ලියාපදිංਚි',
                    'ရှေ့သို့', 'बनाएं',
                    'dalej', 'zarejestruj', 'volgende', 'nästa', 'neste', 'næste', 'seuraava', 'další', 'tovább', 'înainte', 'επόμενο'
                ];

                var negativeWords = ['log in', 'login', 'already have', 'back', 'cancel', 'লগ ইন', 'ফিরে যান', 'বাতিল', 'masuk', 'kembali', 'iniciar sesión', 'volver', 'se connecter', 'retour', 'entrar', 'voltar', 'anmelden', 'zurück', 'accedi', 'giriş', 'geri', 'đăng nhập', 'เข้าสู่ระบบ', 'تسجيل الدخول', 'войти', 'назад'];

                function triggerNext() {
                    var selectors = [
                        'button[type="submit"]',
                        'input[type="submit"]',
                        'button[name="submit"]',
                        'button[name="websubmit"]',
                        'button[data-sigil*="submit"]',
                        'button[data-sigil*="next"]',
                        'div[role="button"][data-sigil*="next"]',
                        'button[class*="submit"]',
                        'button[class*="next"]',
                        'div[role="button"]'
                    ];
                    var fallbackSubmit = null;
                    for (var s = 0; s < selectors.length; s++) {
                        var buttons = document.querySelectorAll(selectors[s]);
                        for (var i = 0; i < buttons.length; i++) {
                            var b = buttons[i];
                            if (b.offsetWidth > 0 && b.offsetHeight > 0 && !b.disabled) {
                                var text = (b.innerText || b.value || b.getAttribute('aria-label') || '').trim().toLowerCase();
                                var isNeg = negativeWords.some(function(w) { return text.includes(w); });
                                if (isNeg) continue;
                                var isPos = positiveWords.some(function(w) { return text.includes(w); });
                                if (isPos) {
                                    b.click();
                                    return true;
                                }
                                if (!fallbackSubmit && (b.type === 'submit' || b.tagName === 'BUTTON' || b.getAttribute('data-sigil'))) {
                                    fallbackSubmit = b;
                                }
                            }
                        }
                    }
                    if (fallbackSubmit) {
                        fallbackSubmit.click();
                        return true;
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
    }

    private fun buildBgIdentifyScript(slotIndex: Int, phoneNumber: String): String {
        return """
            (function() {
                var exactNotFound = "the phone number or email address that you've entered doesn't match an account.";
                var partialNotFound = "doesn't match an account";
                var otherNotFound = "no search results";

                function setVal(el, val) {
                    var setter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value')?.set ||
                        Object.getOwnPropertyDescriptor(Object.getPrototypeOf(el), 'value')?.set;
                    if (setter) setter.call(el, val); else el.value = val;
                    el.dispatchEvent(new Event('input', { bubbles: true }));
                    el.dispatchEvent(new Event('change', { bubbles: true }));
                }

                function checkStatus() {
                    var bodyText = document.body ? (document.body.innerText || '').toLowerCase() : '';
                    if (bodyText.indexOf("something went wrong") !== -1 ||
                        bodyText.indexOf("sorry, something went wrong") !== -1 ||
                        bodyText.indexOf("please try again later") !== -1) {
                        if (window.BgCheckBridge && !window.bgReported) {
                            window.bgReported = true;
                            window.BgCheckBridge.onSomethingWrong($slotIndex, "$phoneNumber");
                        }
                        return true;
                    }

                    var errBox = document.querySelector('#login_identify_search_error_msg, div[role="alert"]');
                    var errText = errBox ? (errBox.innerText || '').toLowerCase() : '';
                    if (bodyText.indexOf(exactNotFound) !== -1 ||
                        bodyText.indexOf(partialNotFound) !== -1 ||
                        bodyText.indexOf(otherNotFound) !== -1 ||
                        bodyText.indexOf("your search did not return any results") !== -1 ||
                        bodyText.indexOf("couldn't find your account") !== -1 ||
                        bodyText.indexOf("didn't match any account") !== -1 ||
                        errText.indexOf(partialNotFound) !== -1 ||
                        errText.indexOf("no search results") !== -1) {
                        if (window.BgCheckBridge && !window.bgReported) {
                            window.bgReported = true;
                            window.BgCheckBridge.onCheckResult($slotIndex, true, "$phoneNumber");
                        }
                        return true;
                    }

                    var hasRecoverUi = (
                        bodyText.indexOf("choose a way to log in") !== -1 ||
                        bodyText.indexOf("send code via") !== -1 ||
                        bodyText.indexOf("we found") !== -1 ||
                        bodyText.indexOf("try another way") !== -1 ||
                        bodyText.indexOf("enter your password") !== -1 ||
                        bodyText.indexOf("reset your password") !== -1 ||
                        bodyText.indexOf("is this your account") !== -1 ||
                        bodyText.indexOf("log in as") !== -1 ||
                        !!document.querySelector('input[name="recover_method"]')
                    );
                    var hasSearchInput = !!document.querySelector('input[name="email"], input#identify_email');
                    if (hasRecoverUi || (window.bgHasSubmitted && !hasSearchInput && !!document.querySelector('input[type="password"]'))) {
                        if (window.BgCheckBridge && !window.bgReported) {
                            window.bgReported = true;
                            window.BgCheckBridge.onCheckResult($slotIndex, false, "$phoneNumber");
                        }
                        return true;
                    }
                    return false;
                }

                if (checkStatus()) return;

                var input = document.querySelector('input[name="email"]') ||
                    document.querySelector('input#identify_email') ||
                    document.querySelector('input[type="tel"]') ||
                    document.querySelector('input[type="text"]');

                if (input && !window.bgHasSubmitted) {
                    window.bgHasSubmitted = true;
                    setVal(input, "$phoneNumber");
                    if (window.BgCheckBridge && typeof window.BgCheckBridge.onSubmitted === 'function') {
                        window.BgCheckBridge.onSubmitted($slotIndex, "$phoneNumber");
                    }

                    var submitBtn = document.querySelector('button[type="submit"]') ||
                        document.querySelector('input[type="submit"]') ||
                        document.querySelector('#did_submit') ||
                        document.querySelector('button[name="did_submit"]');
                    if (submitBtn) {
                        submitBtn.click();
                    } else {
                        var form = input.closest('form');
                        if (form) form.submit();
                    }

                    if (!window.bgFastPoll) {
                        window.bgFastPoll = setInterval(function() {
                            if (checkStatus()) {
                                clearInterval(window.bgFastPoll);
                                window.bgFastPoll = null;
                            }
                        }, 80);
                    }
                }
            })();
        """.trimIndent()
    }

    private fun buildTwoFaAutomationScript(): String {
        val savedPass = _uiState.value.savedPassword.ifEmpty { "Secure@1234Pass" }
        return """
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
                    var match = bodyText.match(/\b([A-Z2-7]{4}[\s\-]+[A-Z2-7]{4}[\s\-]+[A-Z2-7]{4}[\s\-]+[A-Z2-7]{4}[\s\-]+[A-Z2-7]{4}[\s\-]+[A-Z2-7]{4}[\s\-]+[A-Z2-7]{4}[\s\-]+[A-Z2-7]{4})\b/i);
                    if (match && match[1]) {
                        return match[1].trim();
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
                        setTimeout(function() { clickBtn(/Continue|চালিয়ে যান|Submit|নিশ্চিত|Lanjutkan|Siguiente|Suivant|Weiter|Avanti|Continuar|Tiếp tục|التالي|Далее/i); }, 400);
                        return;
                    }

                    var radios = document.querySelectorAll('input[type="radio"]');
                    if (radios.length > 0 && !state.method && !findReal2FaSecretKey()) {
                        state.method = true;
                        var rad = radios[0];
                        rad.click(); rad.checked = true; rad.dispatchEvent(new Event('change', { bubbles: true }));
                        setTimeout(function() { clickBtn(/Continue|Next|চালিয়ে যান|পরবর্তী|Lanjutkan|Siguiente|Suivant|Weiter|Avanti|Continuar|Tiếp tục|التالي|Далее/i); }, 400);
                        return;
                    }

                    if (!state.key) {
                        var realKey = findReal2FaSecretKey();
                        if (realKey) {
                            state.key = true;
                            if (window.TwoFaBridge) {
                                window.TwoFaBridge.onKeyFound(realKey);
                            }
                            setTimeout(function() {
                                if (clickBtn(/Enter code|Next|কোড লিখুন|পরবর্তী|Continue|চালিয়ে যান|Lanjutkan|Siguiente|Suivant|Weiter|Avanti|Continuar|Tiếp tục|التالي|Далее/i)) {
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
                                clickBtn(/Next|Continue|চালিয়ে যান|পরবর্তী|Submit|নিশ্চিত|Lanjutkan|Confirm|Siguiente|Suivant|Weiter|Avanti|Continuar|Tiếp tục|التالي|Далее/i);
                            }, 500);
                            return;
                        }
                    }

                    if (!state.done) {
                        if (clickBtn(/^Done$|^সম্পন্ন$|^সমাপ্ত$|^Selesai$|^Listo$|^Terminé$|^Fertig$|^Concluído$|^Готово$|^تم$/i)) {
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
    }

    fun showToast(msg: String) {
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(appContext, msg, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCleared() {
        stopMailModOtpPolling()
        autoPpTimeoutJob?.cancel()
        cancelAllBgChecks()
        super.onCleared()
    }

    companion object {
        private const val PREF_NAME = "FBToolSecretStore"
        private const val KEY_PASSWORD = "permanent_password"
        private const val KEY_SAVED_SHEET = "saved_excel_sheet_data_v12"
        private const val KEY_PERSISTENT_RANGE = "persistent_range_input"
        private const val KEY_SHEET_MODE = "sheet_mode_type_v1"
        private const val KEY_SPEED_MULTIPLIER = "automation_speed_multiplier_v1"
        private const val KEY_LAST_ALLOCATED_NUMBER = "last_allocated_number_v1"
        private const val KEY_LAST_2FA_SECRET = "last_saved_2fa_secret_key"
        private const val KEY_RC_API_KEY = "rc_api_key"
        private const val KEY_RC_BASE_URL = "rc_base_url_v1"
        private const val KEY_CHECK_VERIFICATION = "is_number_verification_enabled_v1"
        private const val KEY_SELECTED_RANGE = "selected_range_rid"
        private const val KEY_SAVED_MAIL_MOD_LIST = "saved_mail_mod_list_v1"
        private const val KEY_MAIL_MOD_INDEX = "saved_mail_mod_index_v1"
        private const val KEY_LAST_USED_MAIL_DETAILS = "last_used_mail_full_details_v1"
        private const val KEY_DONGVAN_API_KEY = "dongvan_api_key_v1"
        private const val KEY_CUSTOM_NAMES_LIST = "saved_custom_names_list_v1"
        private const val KEY_NAME_INDEX = "saved_custom_name_index_v1"
        private const val KEY_IS_DARK_THEME = "is_dark_theme_v1"
        private const val KEY_FB_LOCALE = "selected_fb_locale_v1"

        const val DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36"
    }
}
