package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.FacebookLanguages
import com.example.data.FbLanguageOption
import com.example.data.NoticeItem
import com.example.data.OtpRecord
import com.example.data.PpCategory
import com.example.data.ProfilePhotoBank
import com.example.data.TerminalRangeItem
import com.example.data.copyToClipboard
import com.example.ui.theme.BrandCyan
import com.example.viewmodel.ActiveDialog
import com.example.viewmodel.MainUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun RcDialogsHost(
    state: MainUiState,
    otpHistory: List<OtpRecord>,
    notices: List<NoticeItem>,
    noticeError: String,
    onDismiss: () -> Unit,
    onSelectRangeTab: (Int) -> Unit,
    onRangeSearchChange: (String) -> Unit,
    onSelectRange: (TerminalRangeItem) -> Unit,
    onSaveRcApi: (String) -> Boolean,
    onSelectSpeed: (Float) -> Unit,
    onRefreshNotices: () -> Unit,
    onOpenNoticeCenter: () -> Unit,
    onDismissStartupNotice: () -> Unit,
    onSavePassword: (String) -> Unit,
    onSaveCustomNames: (String) -> Unit,
    onClearCustomNames: () -> Unit,
    onSaveMailMod: (String, String) -> Unit,
    onExportCsv: () -> Unit,
    onCopyAllSheet: () -> Unit,
    onClearSheet: () -> Unit,
    onSaveTwoFaPrompt: (uid: String, cookies: String, mode: Int, secret: String) -> Unit,
    onClearOtpHistory: () -> Unit,
    onSelectFbLanguage: (FbLanguageOption) -> Unit,
    onSelectPpCategory: (PpCategory) -> Unit
) {
    when (val dialog = state.activeDialog) {
        ActiveDialog.None -> Unit
        ActiveDialog.RangePicker -> {
            RangePickerDialog(
                state = state,
                onDismiss = onDismiss,
                onSelectTab = onSelectRangeTab,
                onSearchChange = onRangeSearchChange,
                onSelect = onSelectRange
            )
        }
        ActiveDialog.RcApiKey -> {
            RcApiKeyDialog(
                currentKey = state.rcApiKey,
                onDismiss = onDismiss,
                onSave = onSaveRcApi
            )
        }
        ActiveDialog.SpeedSelector -> {
            SpeedMultiplierDialog(
                currentSpeed = state.speedMultiplier,
                notices = notices,
                noticeError = noticeError,
                onDismiss = onDismiss,
                onSelect = onSelectSpeed,
                onRefreshNotices = onRefreshNotices,
                onOpenAllNotices = onOpenNoticeCenter
            )
        }
        ActiveDialog.Notices -> {
            NoticeCenterDialog(
                notices = notices,
                noticeError = noticeError,
                onRefresh = onRefreshNotices,
                onDismiss = onDismiss
            )
        }
        ActiveDialog.PasswordManager -> {
            PasswordManagerDialog(
                currentPassword = state.savedPassword,
                onDismiss = onDismiss,
                onSave = onSavePassword
            )
        }
        ActiveDialog.NamesManager -> {
            NamesManagerDialog(
                currentNames = state.customNamesList,
                onDismiss = onDismiss,
                onSave = onSaveCustomNames,
                onClear = onClearCustomNames
            )
        }
        ActiveDialog.MailMod -> {
            MailModDialog(
                currentMailList = state.mailModList,
                currentDongVanKey = state.dongVanApiKey,
                onDismiss = onDismiss,
                onSave = onSaveMailMod
            )
        }
        ActiveDialog.SheetPreview -> {
            SheetPreviewDialog(
                sheetData = state.savedSheetData,
                onDismiss = onDismiss,
                onDownloadCsv = onExportCsv,
                onCopyAll = onCopyAllSheet,
                onClear = onClearSheet
            )
        }
        ActiveDialog.OtpHistory -> {
            OtpHistoryDialog(
                records = otpHistory,
                onDismiss = onDismiss,
                onClearHistory = onClearOtpHistory
            )
        }
        ActiveDialog.LanguagePicker -> {
            LanguagePickerDialog(
                currentLocale = state.fbLocale,
                onDismiss = onDismiss,
                onSelectLanguage = onSelectFbLanguage
            )
        }
        ActiveDialog.AutoPpPicker -> {
            AutoPpPickerDialog(
                onDismiss = onDismiss,
                onSelectCategory = onSelectPpCategory
            )
        }
        is ActiveDialog.TwoFaSavePrompt -> {
            TwoFaSavePromptDialog(
                mode = dialog.mode,
                defaultSecret = state.last2FaSecret,
                onDismiss = onDismiss,
                onSave = { secret ->
                    onSaveTwoFaPrompt(dialog.uid, dialog.cookies, dialog.mode, secret)
                }
            )
        }
    }

    val startupPopup = state.startupNoticePopup
    if (startupPopup != null && state.activeDialog == ActiveDialog.None) {
        StartupNoticePopupDialog(
            notice = startupPopup,
            onDismiss = onDismissStartupNotice,
            onViewAll = onOpenNoticeCenter
        )
    }
}

@Composable
private fun RangePickerDialog(
    state: MainUiState,
    onDismiss: () -> Unit,
    onSelectTab: (Int) -> Unit,
    onSearchChange: (String) -> Unit,
    onSelect: (TerminalRangeItem) -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF0B1120))
                .border(1.2.dp, Color(0xFF1E293B), RoundedCornerShape(18.dp))
                .padding(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "🔥 Live Traffic Ranges",
                        color = Color(0xFFF8FAFC),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = state.rangeBalanceText,
                        color = Color(0xFF34D399),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF132238))
                        .border(1.dp, Color(0xFF1E3A5F), RoundedCornerShape(10.dp))
                        .clickable { onSelectTab(state.rangeTabIndex) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = "Refresh Ranges",
                        tint = Color(0xFF38BDF8),
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF28151E))
                        .border(1.dp, Color(0xFF4C1D24), RoundedCornerShape(10.dp))
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Close",
                        tint = Color(0xFFF87171),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Tabs
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF111827))
                    .border(1.dp, Color(0xFF1F2937), RoundedCornerShape(12.dp))
                    .padding(4.dp)
            ) {
                val tabs = listOf("🔥 Hot", "📡 Live", "📋 All FB")
                tabs.forEachIndexed { idx, label ->
                    val active = state.rangeTabIndex == idx
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (active) Color(0xFF0EA5E9) else Color.Transparent)
                            .clickable { onSelectTab(idx) }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            color = if (active) Color.White else Color(0xFF94A3B8),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = state.rangeSearchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text("🔍 Search range (e.g. 26134, ETH)...", color = Color(0xFF64748B), fontSize = 13.sp) },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color(0xFFF1F5F9),
                    unfocusedTextColor = Color(0xFFF1F5F9),
                    focusedContainerColor = Color(0xFF111827),
                    unfocusedContainerColor = Color(0xFF111827),
                    focusedBorderColor = BrandCyan,
                    unfocusedBorderColor = Color(0xFF283548)
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (state.isRangesLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = Color(0xFF38BDF8)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(
                    text = state.rangeStatusText,
                    color = Color(0xFF94A3B8),
                    fontSize = 11.5.sp
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(330.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(state.rangeItems, key = { "${it.rid}_${it.rangeRaw}" }) { item ->
                    val isSelected = item.rid == state.selectedRid
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isSelected) Color(0xFF0F2236) else Color(0xFF111827))
                            .border(
                                width = if (isSelected) 1.5.dp else 1.dp,
                                color = if (isSelected) Color(0xFF38BDF8) else Color(0xFF1E293B),
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable { onSelect(item) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = item.rangeRaw,
                                    color = Color(0xFFF8FAFC),
                                    fontSize = 15.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                if (item.highTraffic) {
                                    RangeBadge(
                                        text = "🔥 HOT",
                                        textColor = Color(0xFFFB923C),
                                        bgColor = Color(0xFF3B180E),
                                        borderColor = Color(0xFF7C2D12)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                } else if (item.tag.isNotEmpty()) {
                                    RangeBadge(
                                        text = "⚡ ${item.tag}",
                                        textColor = Color(0xFF34D399),
                                        bgColor = Color(0xFF063729),
                                        borderColor = Color(0xFF065F46)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                }
                                if (item.rate > 0.0) {
                                    RangeBadge(
                                        text = "${item.rate} TK",
                                        textColor = Color(0xFF38BDF8),
                                        bgColor = Color(0xFF0F2537),
                                        borderColor = Color(0xFF1E3A5F)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            val infoParts = mutableListOf<String>()
                            if (item.hits > 0) infoParts.add("📊 ${item.hits} hits")
                            val ago = formatTimeAgo(item.lastAt)
                            if (ago.isNotEmpty()) infoParts.add("🕒 $ago")
                            if (infoParts.isEmpty() && item.tag.isNotEmpty()) infoParts.add("📡 ${item.tag}")
                            Text(
                                text = if (infoParts.isNotEmpty()) infoParts.joinToString("  •  ") else "RID: ${item.rid}",
                                color = Color(0xFF94A3B8),
                                fontSize = 11.sp
                            )
                        }

                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(if (isSelected) Color(0xFF0EA5E9) else Color(0xFF0B1120))
                                .border(
                                    width = 1.2.dp,
                                    color = if (isSelected) Color(0xFF38BDF8) else Color(0xFF334155),
                                    shape = CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = "Selected",
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RangeBadge(text: String, textColor: Color, bgColor: Color, borderColor: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bgColor)
            .border(0.8.dp, borderColor, RoundedCornerShape(6.dp))
            .padding(horizontal = 7.dp, vertical = 2.dp)
    ) {
        Text(
            text = text,
            color = textColor,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun RcApiKeyDialog(
    currentKey: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Boolean
) {
    var apiKey by remember { mutableStateOf(currentKey) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("⚡ Set RC API Key", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text("RC API Key (${com.example.data.Z.KEY_PREFIX}...)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_rc_api_key")
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSave(apiKey) }) {
                Text("Save API Key")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun SpeedMultiplierDialog(
    currentSpeed: Float,
    notices: List<NoticeItem>,
    noticeError: String,
    onDismiss: () -> Unit,
    onSelect: (Float) -> Unit,
    onRefreshNotices: () -> Unit,
    onOpenAllNotices: () -> Unit
) {
    val options = listOf(
        0.2f to "⚡ 0.2x (Very Slow / Ultra Safe)",
        0.5f to "⚡ 0.5x (Slow)",
        1.0f to "⚡ 1.0x (Normal)",
        1.5f to "⚡ 1.5x (Fast)",
        2.0f to "⚡ 2.0x (Super Fast)",
        3.0f to "⚡ 3.0x (Rocket)"
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF0F172A))
                .border(1.2.dp, Color(0xFF1E293B), RoundedCornerShape(18.dp))
                .padding(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "🛠️ Tools & Speed Settings",
                    color = Color(0xFFF8FAFC),
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF28151E))
                        .border(1.dp, Color(0xFF4C1D24), RoundedCornerShape(10.dp))
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Close",
                        tint = Color(0xFFEF4444),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            options.forEach { (value, label) ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onSelect(value) }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(selected = currentSpeed == value, onClick = { onSelect(value) })
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = label, color = Color(0xFFE2E8F0), fontSize = 13.sp)
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider(color = Color(0xFF1E293B))
            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.Campaign,
                    contentDescription = "Live Notices",
                    tint = Color(0xFFFBBF24),
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "📢 Project Notices (${notices.size})",
                    color = Color(0xFFFBBF24),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = onRefreshNotices,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier.height(28.dp)
                ) {
                    Text("Refresh", color = Color(0xFF38BDF8), fontSize = 11.5.sp)
                }
                if (notices.isNotEmpty()) {
                    TextButton(
                        onClick = onOpenAllNotices,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.height(28.dp)
                    ) {
                        Text("Open All", color = Color(0xFF34D399), fontSize = 11.5.sp)
                    }
                }
            }

            if (noticeError.isNotEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "⚠️ $noticeError",
                    color = Color(0xFFF87171),
                    fontSize = 11.sp
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            if (notices.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF111827))
                        .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(10.dp))
                        .padding(14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No project notices yet",
                        color = Color(0xFF64748B),
                        fontSize = 12.sp
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 175.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(notices.take(10), key = { it.id }) { notice ->
                        NoticeCardRow(notice = notice)
                    }
                }
            }
        }
    }
}

@Composable
private fun PasswordManagerDialog(
    currentPassword: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var pass by remember { mutableStateOf(currentPassword) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Password Manager", fontWeight = FontWeight.Bold) },
        text = {
            OutlinedTextField(
                value = pass,
                onValueChange = { pass = it },
                label = { Text("স্থায়ী পাসওয়ার্ড লিখুন") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("input_permanent_password")
            )
        },
        confirmButton = {
            Button(onClick = { onSave(pass) }) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun NamesManagerDialog(
    currentNames: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
    onClear: () -> Unit
) {
    var text by remember { mutableStateOf(currentNames) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Custom Names Manager", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "ℹ️ ফরম্যাট: Firstname|Lastname|Gender (যেমন: David|Smith|male বা Mary|Miller|female)\nফাঁকা রাখলে ডিফল্ট নাম ব্যবহার হবে।",
                    fontSize = 11.5.sp,
                    color = Color(0xFF38BDF8)
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = { Text("Firstname|Lastname|Gender\n(প্রতি লাইনে একটি করে নাম লিখুন)") },
                    minLines = 6,
                    maxLines = 9,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSave(text) }) { Text("Save Names") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onClear) { Text("Use Default") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}

@Composable
private fun MailModDialog(
    currentMailList: String,
    currentDongVanKey: String,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit
) {
    var mails by remember { mutableStateOf(currentMailList) }
    var apiKey by remember { mutableStateOf(currentDongVanKey) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Set Mail Mod (DongVan)", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = mails,
                    onValueChange = { mails = it },
                    label = { Text("email|password|refresh_token|client_id") },
                    minLines = 6,
                    maxLines = 9,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text("DongVan API Key (Optional if refresh_token given)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSave(mails, apiKey) }) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun TwoFaSavePromptDialog(
    mode: Int,
    defaultSecret: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var secret by remember { mutableStateOf(defaultSecret) }
    val title = when (mode) {
        2 -> "Save uid+pass+2fa"
        4 -> "Save uid+pass+cookie+2fa"
        5 -> "Save uid+pass+2fa+cookie"
        else -> "Save uid+pass+2fa+mail"
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            OutlinedTextField(
                value = secret,
                onValueChange = { secret = it },
                label = { Text("Enter 2FA Secret Key...") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(onClick = { onSave(secret) }) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun SheetPreviewDialog(
    sheetData: String,
    onDismiss: () -> Unit,
    onDownloadCsv: () -> Unit,
    onCopyAll: () -> Unit,
    onClear: () -> Unit
) {
    val context = LocalContext.current
    val rows = remember(sheetData) {
        if (sheetData.isEmpty()) emptyList()
        else sheetData.trim().split("\n").filter { it.isNotEmpty() }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF0F172A))
                .border(1.2.dp, Color(0xFF1E293B), RoundedCornerShape(18.dp))
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "📋 Saved Accounts Sheet",
                        color = Color(0xFFF8FAFC),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Total Accounts: ${rows.size} Pcs",
                        color = Color(0xFF38BDF8),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF28151E))
                        .border(1.dp, Color(0xFF4C1D24), RoundedCornerShape(10.dp))
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Close",
                        tint = Color(0xFFEF4444),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Button(
                    onClick = onDownloadCsv,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF059669)),
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    modifier = Modifier
                        .weight(1.2f)
                        .height(38.dp)
                ) {
                    Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("CSV", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = onCopyAll,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2563EB)),
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp)
                ) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Copy All", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = {
                        onClear()
                        onDismiss()
                    },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626)),
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    modifier = Modifier
                        .weight(0.85f)
                        .height(38.dp)
                ) {
                    Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Clear", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (rows.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text("📂", fontSize = 34.sp)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "কোনো অ্যাকাউন্ট শিটে সেভ করা নেই!\nSAVE বাটনে চাপ দিলে এখানে যুক্ত হবে।",
                        color = Color(0xFF64748B),
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(rows) { index, row ->
                        val cols = row.split(",")
                        val uid = cols.getOrNull(0)?.trim()?.replace("\"", "") ?: ""
                        val pass = cols.getOrNull(1)?.trim()?.replace("\"", "") ?: ""
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF1E293B))
                                .border(1.dp, Color(0xFF334155), RoundedCornerShape(12.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "#${index + 1}",
                                    color = Color(0xFF38BDF8),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color(0xFF0F172A))
                                        .border(1.dp, Color(0xFF1E3A5F), RoundedCornerShape(6.dp))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "UID: $uid",
                                    color = Color(0xFFF1F5F9),
                                    fontSize = 13.sp,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                SmallCopyPill(
                                    text = "Copy",
                                    color = Color(0xFF38BDF8),
                                    bg = Color(0xFF0C243B),
                                    border = Color(0xFF1D4ED8),
                                    onClick = { copyToClipboard(context, "UID", uid) }
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "Pass: $pass",
                                    color = Color(0xFF94A3B8),
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                SmallCopyPill(
                                    text = "Copy",
                                    color = Color(0xFF34D399),
                                    bg = Color(0xFF063023),
                                    border = Color(0xFF047857),
                                    onClick = { copyToClipboard(context, "PASS", pass) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OtpHistoryDialog(
    records: List<OtpRecord>,
    onDismiss: () -> Unit,
    onClearHistory: () -> Unit
) {
    val context = LocalContext.current
    val fmt = remember { SimpleDateFormat("hh:mm a, dd MMM", Locale.getDefault()) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF0F172A))
                .border(1.2.dp, Color(0xFF1E293B), RoundedCornerShape(18.dp))
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "📜 OTP History",
                        color = Color(0xFFF8FAFC),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${records.size} Records Saved",
                        color = Color(0xFFA78BFA),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                if (records.isNotEmpty()) {
                    OutlinedButton(
                        onClick = onClearHistory,
                        border = BorderStroke(1.dp, Color(0xFFEF4444)),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(32.dp)
                    ) {
                        Text("Clear", color = Color(0xFFF87171), fontSize = 11.sp)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF28151E))
                        .border(1.dp, Color(0xFF4C1D24), RoundedCornerShape(10.dp))
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Close",
                        tint = Color(0xFFEF4444),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (records.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(200.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text("📭", fontSize = 32.sp)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "No OTP records yet.\nAllocated numbers and received OTPs appear here.",
                        color = Color(0xFF64748B),
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(records, key = { "${it.number}_${it.timestamp}" }) { rec ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF1E293B))
                                .border(1.dp, Color(0xFF334155), RoundedCornerShape(12.dp))
                                .padding(12.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "+${rec.number}",
                                    color = Color(0xFFF8FAFC),
                                    fontSize = 13.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f)
                                )
                                if (rec.otp.isNotEmpty()) {
                                    SmallCopyPill(
                                        text = "OTP: ${rec.otp}",
                                        color = Color(0xFF34D399),
                                        bg = Color(0xFF063023),
                                        border = Color(0xFF047857),
                                        onClick = { copyToClipboard(context, "OTP", rec.otp) }
                                    )
                                } else {
                                    SmallCopyPill(
                                        text = "Copy Num",
                                        color = Color(0xFF38BDF8),
                                        bg = Color(0xFF0C243B),
                                        border = Color(0xFF1D4ED8),
                                        onClick = { copyToClipboard(context, "Number", rec.number) }
                                    )
                                }
                            }
                            if (rec.message.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = rec.message,
                                    color = Color(0xFF94A3B8),
                                    fontSize = 11.5.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Range: ${rec.rid}  •  ${fmt.format(Date(rec.timestamp))}",
                                color = Color(0xFF64748B),
                                fontSize = 10.5.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SmallCopyPill(
    text: String,
    color: Color,
    bg: Color,
    border: Color,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(6.dp),
        color = bg,
        border = BorderStroke(1.dp, border)
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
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

@Composable
private fun LanguagePickerDialog(
    currentLocale: String,
    onDismiss: () -> Unit,
    onSelectLanguage: (FbLanguageOption) -> Unit
) {
    var search by remember { mutableStateOf("") }
    val filtered = remember(search) {
        val q = search.trim().lowercase()
        if (q.isEmpty()) FacebookLanguages.all
        else FacebookLanguages.all.filter {
            it.englishName.lowercase().contains(q) ||
                it.nativeName.lowercase().contains(q) ||
                it.locale.lowercase().contains(q)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF0B1120))
                .border(1.2.dp, Color(0xFF1E293B), RoundedCornerShape(18.dp))
                .padding(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "🌐 Facebook Languages",
                        color = Color(0xFFF8FAFC),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${FacebookLanguages.all.size} supported locales • Auto adapts to selection",
                        color = Color(0xFF10B981),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF28151E))
                        .border(1.dp, Color(0xFF4C1D24), RoundedCornerShape(10.dp))
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Close",
                        tint = Color(0xFFEF4444),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text("🔍 Search language (e.g. Bangla, English, Arabic, Indo)...", color = Color(0xFF64748B), fontSize = 12.5.sp) },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color(0xFFF1F5F9),
                    unfocusedTextColor = Color(0xFFF1F5F9),
                    focusedContainerColor = Color(0xFF111827),
                    unfocusedContainerColor = Color(0xFF111827),
                    focusedBorderColor = Color(0xFF10B981),
                    unfocusedBorderColor = Color(0xFF283548)
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("search_fb_language")
            )

            Spacer(modifier = Modifier.height(10.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(360.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                items(filtered, key = { it.locale }) { item ->
                    val isSelected = item.locale.equals(currentLocale, ignoreCase = true)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isSelected) Color(0xFF063729) else Color(0xFF111827))
                            .border(
                                width = if (isSelected) 1.5.dp else 1.dp,
                                color = if (isSelected) Color(0xFF10B981) else Color(0xFF1E293B),
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable { onSelectLanguage(item) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.nativeName,
                                color = Color(0xFFF8FAFC),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${item.englishName}  •  ${item.locale}",
                                color = Color(0xFF94A3B8),
                                fontSize = 11.5.sp
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(if (isSelected) Color(0xFF10B981) else Color(0xFF0B1120))
                                .border(
                                    width = 1.2.dp,
                                    color = if (isSelected) Color(0xFF34D399) else Color(0xFF334155),
                                    shape = CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = "Selected",
                                    tint = Color.White,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AutoPpPickerDialog(
    onDismiss: () -> Unit,
    onSelectCategory: (PpCategory) -> Unit
) {
    val context = LocalContext.current
    var shuffleVersion by remember { mutableIntStateOf(0) }
    val currentIndices = remember(shuffleVersion) {
        mapOf(
            PpCategory.MALE to ProfilePhotoBank.currentIndex(context, PpCategory.MALE),
            PpCategory.FEMALE to ProfilePhotoBank.currentIndex(context, PpCategory.FEMALE),
            PpCategory.NATURE to ProfilePhotoBank.currentIndex(context, PpCategory.NATURE)
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF0B1120))
                .border(1.2.dp, Color(0xFF1E293B), RoundedCornerShape(18.dp))
                .padding(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "📸 Auto PP • Select Photo Pack",
                        color = Color(0xFFF8FAFC),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${PpCategory.TOTAL_BUILTIN_PHOTOS} Built-in Photos Ready • Desktop Auto Upload",
                        color = Color(0xFFFB923C),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF172554))
                        .border(1.dp, Color(0xFF2563EB), RoundedCornerShape(10.dp))
                        .clickable {
                            ProfilePhotoBank.randomizeAllIndices(context)
                            shuffleVersion++
                        }
                        .testTag("btn_shuffle_auto_pp"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Shuffle,
                        contentDescription = "Shuffle Preview Photos",
                        tint = Color(0xFF60A5FA),
                        modifier = Modifier.size(16.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF28151E))
                        .border(1.dp, Color(0xFF4C1D24), RoundedCornerShape(10.dp))
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Close",
                        tint = Color(0xFFEF4444),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            PpCategory.entries.forEach { category ->
                val idx = currentIndices[category] ?: 0
                val previewBitmap = remember(category, idx, shuffleVersion) {
                    ProfilePhotoBank.renderThumbnailBitmap(context, category, idx, targetSize = 160).asImageBitmap()
                }
                val accentColor = when (category) {
                    PpCategory.MALE -> Color(0xFF38BDF8)
                    PpCategory.FEMALE -> Color(0xFFF472B6)
                    PpCategory.NATURE -> Color(0xFF34D399)
                }
                val badgeText = when (category) {
                    PpCategory.MALE -> "👨 Male Portraits"
                    PpCategory.FEMALE -> "👩 Female Portraits"
                    PpCategory.NATURE -> "🌿 Nature Landscapes"
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 5.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF111827))
                        .border(1.2.dp, accentColor.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                        .clickable { onSelectCategory(category) }
                        .padding(10.dp)
                        .testTag("auto_pp_option_${category.name.lowercase()}"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Image(
                        bitmap = previewBitmap,
                        contentDescription = "${category.label} preview photo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(58.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .border(1.dp, accentColor, RoundedCornerShape(12.dp))
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = badgeText,
                            color = Color(0xFFF8FAFC),
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "${category.totalCount} Built-in Pics • Next #${idx + 1}",
                            color = accentColor,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Opens separate Desktop tab & auto uploads",
                            color = Color(0xFF94A3B8),
                            fontSize = 10.5.sp
                        )
                    }
                    Surface(
                        color = accentColor.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.5f))
                    ) {
                        Text(
                            text = "AUTO",
                            color = accentColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NoticeCenterDialog(
    notices: List<NoticeItem>,
    noticeError: String,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF0B1120))
                .border(1.2.dp, Color(0xFF1E293B), RoundedCornerShape(18.dp))
                .padding(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.Notifications,
                    contentDescription = "Notices",
                    tint = Color(0xFFFBBF24),
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "📢 Project Notices",
                        color = Color(0xFFF8FAFC),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (noticeError.isNotEmpty()) "⚠️ $noticeError" else "${notices.size} Notices Received",
                        color = if (noticeError.isNotEmpty()) Color(0xFFF87171) else Color(0xFF34D399),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF132238))
                        .border(1.dp, Color(0xFF1E3A5F), RoundedCornerShape(10.dp))
                        .clickable(onClick = onRefresh)
                        .testTag("btn_refresh_notices"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = "Refresh Notices",
                        tint = Color(0xFF38BDF8),
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF28151E))
                        .border(1.dp, Color(0xFF4C1D24), RoundedCornerShape(10.dp))
                        .clickable(onClick = onDismiss)
                        .testTag("btn_close_notices"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Close",
                        tint = Color(0xFFEF4444),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (notices.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text("🔔", fontSize = 34.sp)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "এখনো কোনো নোটিস আসেনি।\nপ্রজেক্ট থেকে নতুন নোটিস এলে সাথে সাথে এখানে দেখা যাবে।",
                        color = Color(0xFF64748B),
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 400.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(notices, key = { it.id }) { notice ->
                        NoticeCardRow(notice = notice)
                    }
                }
            }
        }
    }
}

@Composable
private fun StartupNoticePopupDialog(
    notice: NoticeItem,
    onDismiss: () -> Unit,
    onViewAll: () -> Unit
) {
    val context = LocalContext.current
    val timeText = remember(notice.timeSec) { formatNoticeTime(notice.timeSec) }
    val typeBadge = remember(notice.type) { noticeTypeLabel(notice.type) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.9f)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF0F172A))
                .border(1.5.dp, Color(0xFFF59E0B), RoundedCornerShape(18.dp))
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF451A03))
                        .border(1.dp, Color(0xFFF59E0B), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Campaign,
                        contentDescription = "Important Notice",
                        tint = Color(0xFFFBBF24),
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "📢 New Notice #${notice.id}",
                        color = Color(0xFFF8FAFC),
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "$typeBadge • $timeText",
                        color = Color(0xFFFBBF24),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF28151E))
                        .border(1.dp, Color(0xFFEF4444), RoundedCornerShape(10.dp))
                        .clickable(onClick = onDismiss)
                        .testTag("btn_close_startup_notice"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Close Notice Popup",
                        tint = Color(0xFFF87171),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF1E293B))
                    .border(1.dp, Color(0xFF334155), RoundedCornerShape(12.dp))
                    .padding(14.dp)
            ) {
                Text(
                    text = notice.text,
                    color = Color(0xFFF1F5F9),
                    fontSize = 14.sp,
                    lineHeight = 20.sp
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { copyToClipboard(context, "Notice", notice.text) },
                    border = BorderStroke(1.dp, Color(0xFF38BDF8)),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f).height(40.dp)
                ) {
                    Text("Copy", color = Color(0xFF38BDF8), fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onViewAll,
                    border = BorderStroke(1.dp, Color(0xFFF59E0B)),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f).height(40.dp)
                ) {
                    Text("All Notices", color = Color(0xFFFBBF24), fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444)),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f).height(40.dp)
                ) {
                    Text("Close", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun NoticeCardRow(notice: NoticeItem) {
    val context = LocalContext.current
    val formattedTime = remember(notice.timeSec) { formatNoticeTime(notice.timeSec) }
    val typeBadge = remember(notice.type) { noticeTypeLabel(notice.type) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF111827))
            .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(12.dp))
            .padding(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RangeBadge(
                text = "#${notice.id}",
                textColor = Color(0xFF38BDF8),
                bgColor = Color(0xFF0C243B),
                borderColor = Color(0xFF1D4ED8)
            )
            Spacer(modifier = Modifier.width(6.dp))
            RangeBadge(
                text = typeBadge,
                textColor = Color(0xFFFBBF24),
                bgColor = Color(0xFF3B2408),
                borderColor = Color(0xFF92400E)
            )
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = formattedTime,
                color = Color(0xFF64748B),
                fontSize = 10.sp
            )
            Spacer(modifier = Modifier.width(6.dp))
            SmallCopyPill(
                text = "Copy",
                color = Color(0xFF34D399),
                bg = Color(0xFF063023),
                border = Color(0xFF047857),
                onClick = { copyToClipboard(context, "Notice", notice.text) }
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = notice.text,
            color = Color(0xFFE2E8F0),
            fontSize = 12.5.sp,
            lineHeight = 18.sp
        )
    }
}

private fun noticeTypeLabel(type: String): String {
    return when (type.lowercase()) {
        "photo" -> "🖼️ PHOTO"
        "video" -> "🎬 VIDEO"
        "document" -> "📄 DOC"
        "animation" -> "🎞️ GIF"
        "audio" -> "🎵 AUDIO"
        "voice" -> "🎤 VOICE"
        "sticker" -> "🎭 STICKER"
        else -> "📝 TEXT"
    }
}

private fun formatNoticeTime(timeSec: Long): String {
    if (timeSec <= 0L) return ""
    val ms = if (timeSec < 10_000_000_000L) timeSec * 1000L else timeSec
    return try {
        SimpleDateFormat("hh:mm a, dd MMM", Locale.getDefault()).format(Date(ms))
    } catch (_: Exception) {
        ""
    }
}


