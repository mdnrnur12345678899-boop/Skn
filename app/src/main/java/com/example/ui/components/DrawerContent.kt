package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.FacebookLanguages
import com.example.data.Z
import com.example.ui.theme.BrandAmber
import com.example.ui.theme.DrawerApiBlue
import com.example.ui.theme.DrawerCheckGreen
import com.example.ui.theme.DrawerFormatActiveGreen
import com.example.ui.theme.DrawerHistoryPurple
import com.example.ui.theme.DrawerMailBlue
import com.example.ui.theme.DrawerNamesOrange
import com.example.ui.theme.DrawerSpeedBrown
import com.example.ui.theme.DrawerTelegramBlue
import com.example.ui.theme.LocalRcPalette
import com.example.ui.theme.SectionCyan
import com.example.ui.theme.SectionGreen
import com.example.viewmodel.MainUiState

@Composable
fun RcDrawerContent(
    state: MainUiState,
    onSetApiKey: () -> Unit,
    onOpenSpeed: () -> Unit,
    onToggleCheck: () -> Unit,
    onOpenTelegram: () -> Unit,
    onToggleDesktop: () -> Unit,
    onSelectSheetMode: (Int) -> Unit,
    onOpenNamesManager: () -> Unit,
    onOpenMailMod: () -> Unit,
    onOpenOtpHistory: () -> Unit,
    onClearSheet: () -> Unit,
    onOpenLanguagePicker: () -> Unit
) {
    val palette = LocalRcPalette.current
    val selectedLang = FacebookLanguages.findByLocale(state.fbLocale)

    ModalDrawerSheet(
        drawerContainerColor = palette.drawerBackground,
        modifier = Modifier.width(292.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Drawer Header
            Column(modifier = Modifier.padding(bottom = 6.dp)) {
                Text(
                    text = Z.HUB_TITLE,
                    color = BrandAmber,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.4.sp
                )
                Text(
                    text = "Premium Control Panel",
                    color = palette.secondaryText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            // CORE SETTINGS
            SectionHeader(title = "CORE SETTINGS", color = SectionCyan)

            DrawerActionButton(
                label = "Set RC API Key",
                icon = Icons.Filled.Bolt,
                iconTint = BrandAmber,
                backgroundColor = DrawerApiBlue,
                textColor = Color.White,
                testTag = "menu_set_rc_api_key",
                onClick = onSetApiKey
            )

            DrawerActionButton(
                label = "Speed Multiplier (0.5x - 3.0x)",
                icon = Icons.Filled.Bolt,
                iconTint = BrandAmber,
                backgroundColor = DrawerSpeedBrown,
                textColor = Color.White,
                testTag = "menu_speed_settings",
                onClick = onOpenSpeed
            )

            DrawerActionButton(
                label = if (state.isCheckEnabled) "Check: ON (2x)" else "Check: OFF",
                icon = Icons.Filled.Shield,
                iconTint = if (state.isCheckEnabled) Color(0xFFBBF7D0) else palette.secondaryText,
                backgroundColor = if (state.isCheckEnabled) DrawerCheckGreen else palette.drawerInactiveItem,
                textColor = if (state.isCheckEnabled) Color.White else palette.drawerInactiveText,
                testTag = "menu_check_toggle",
                onClick = onToggleCheck
            )

            DrawerActionButton(
                label = Z.TG_HANDLE,
                icon = null,
                iconTint = Color.White,
                backgroundColor = DrawerTelegramBlue,
                textColor = Color.White,
                testTag = "menu_telegram_channel",
                onClick = onOpenTelegram
            )

            DrawerActionButton(
                label = if (state.isDesktopMode) "Desktop: ON" else "Desktop: OFF",
                icon = Icons.Filled.Computer,
                iconTint = Color(0xFF93C5FD),
                backgroundColor = if (state.isDesktopMode) DrawerApiBlue else palette.drawerInactiveItem,
                textColor = if (state.isDesktopMode) Color.White else palette.drawerInactiveText,
                testTag = "menu_desktop",
                onClick = onToggleDesktop
            )

            Spacer(modifier = Modifier.height(6.dp))

            // SELECT SHEET FORMAT
            SectionHeader(title = "SELECT SHEET FORMAT", color = SectionCyan)

            val formats = listOf(
                1 to "1. uid + pass + cookie",
                2 to "2. uid + pass + 2fa",
                3 to "3. uid + pass + cookie + mail",
                4 to "4. uid + pass + cookie + 2fa",
                5 to "5. uid + pass + 2fa + cookie",
                6 to "6. uid + pass + 2fa + mail"
            )
            formats.forEach { (mode, title) ->
                val isSelected = state.sheetModeType == mode
                DrawerActionButton(
                    label = title,
                    icon = null,
                    iconTint = Color.White,
                    backgroundColor = if (isSelected) DrawerFormatActiveGreen else palette.drawerInactiveItem,
                    textColor = if (isSelected) Color.White else palette.drawerInactiveText,
                    testTag = "menu_mode_$mode",
                    onClick = { onSelectSheetMode(mode) }
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            // AUTOMATION UTILITIES
            SectionHeader(title = "AUTOMATION UTILITIES", color = BrandAmber)

            DrawerActionButton(
                label = "Names Manager",
                icon = Icons.Filled.Edit,
                iconTint = Color(0xFFFDE68A),
                backgroundColor = DrawerNamesOrange,
                textColor = Color.White,
                testTag = "menu_custom_name",
                onClick = onOpenNamesManager
            )

            DrawerActionButton(
                label = "Mail Mod (DongVan)",
                icon = Icons.Filled.Email,
                iconTint = Color.White,
                backgroundColor = DrawerMailBlue,
                textColor = Color.White,
                testTag = "menu_mail_mod",
                onClick = onOpenMailMod
            )

            DrawerActionButton(
                label = "View OTP History",
                icon = Icons.Filled.History,
                iconTint = Color(0xFFFDE68A),
                backgroundColor = DrawerHistoryPurple,
                textColor = Color.White,
                testTag = "menu_history_otp",
                onClick = onOpenOtpHistory
            )

            DrawerActionButton(
                label = "Clear Excel Sheet",
                icon = Icons.Filled.DeleteSweep,
                iconTint = Color(0xFFFCA5A5),
                backgroundColor = Color(0xFF991B1B),
                textColor = Color.White,
                testTag = "menu_sheet_clear",
                onClick = onClearSheet
            )

            Spacer(modifier = Modifier.height(6.dp))

            // LANGUAGE & LOCALE
            SectionHeader(title = "LANGUAGE & LOCALE", color = SectionGreen)

            DrawerActionButton(
                label = "Language: ${selectedLang.nativeName}",
                icon = Icons.Filled.Language,
                iconTint = Color.White,
                backgroundColor = SectionGreen,
                textColor = Color.White,
                testTag = "menu_language_picker",
                onClick = onOpenLanguagePicker
            )

            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

@Composable
private fun SectionHeader(title: String, color: Color) {
    Text(
        text = title,
        color = color,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.8.sp,
        modifier = Modifier.padding(top = 2.dp, bottom = 2.dp)
    )
}

@Composable
private fun DrawerActionButton(
    label: String,
    icon: ImageVector?,
    iconTint: Color,
    backgroundColor: Color,
    textColor: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(backgroundColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = iconTint,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(
                text = label,
                color = textColor,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}
