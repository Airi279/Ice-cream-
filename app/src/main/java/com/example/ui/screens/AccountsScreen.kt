package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material.icons.rounded.ManageAccounts
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.CloneAccount
import com.example.data.CookieCopyFormat
import com.example.system.CookieParser
import com.example.system.ParsedCookieEntry
import com.example.ui.components.CaramelPillButton
import com.example.ui.components.MeltingChocolateDripHeader
import com.example.ui.components.SundaeCard
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CaramelLight
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.OnAccentDark
import com.example.ui.theme.SurfaceSlate
import com.example.ui.theme.SurfaceSlateHigh
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WaffleBorder

@Composable
fun AccountsScreen(
    accounts: List<CloneAccount>,
    copyFormat: CookieCopyFormat,
    isBusy: Boolean,
    onScanClones: () -> Unit,
    onToggleSelectAll: (Boolean) -> Unit,
    onToggleSelection: (String) -> Unit,
    onToggleEnabled: (String, Boolean) -> Unit,
    onUpdateTarget: (String, String, String) -> Unit,
    onCopyFormatChange: (CookieCopyFormat) -> Unit,
    onExtractSelectedCookies: () -> Unit,
    onExtractSingleCookie: (String) -> Unit,
    onInjectCookieAndSave: (String, String, Boolean) -> Unit,
    onBatchInjectCookies: (List<String>, List<ParsedCookieEntry>, Boolean) -> Unit,
    onCopyCleanCookies: (List<ParsedCookieEntry>, Boolean) -> Unit,
    onClearSavedCookie: (String) -> Unit,
    onCopySingleCookie: (String) -> Unit,
    onRemoveAccount: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val selectedCount = remember(accounts) { accounts.count { it.selectedForBatch } }
    val allSelected = accounts.isNotEmpty() && selectedCount == accounts.size

    var injectTarget by remember { mutableStateOf<CloneAccount?>(null) }
    var deleteTarget by remember { mutableStateOf<CloneAccount?>(null) }

    Column(modifier = modifier.fillMaxSize()) {
        // Melting Chocolate Drip Header
        MeltingChocolateDripHeader(
            title = "จัดการบัญชี",
            subtitle = "ล็อกอินคุกกี้หลายจอ • คัดแยก user:pass:cookie อัตโนมัติ"
        )

        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 6.dp,
                    bottom = 112.dp
                ),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Dedicated Batch Cookie Login & Smart Parser Card
                item {
                    QuickCookieLoginCard(
                        accounts = accounts,
                        isBusy = isBusy,
                        copyFormat = copyFormat,
                        onToggleSelection = onToggleSelection,
                        onToggleSelectAll = { onToggleSelectAll(!allSelected) },
                        onBatchLogin = onBatchInjectCookies,
                        onCopyCleanCookies = onCopyCleanCookies
                    )
                }

                // Batch Tools Card
                item {
                    BatchToolsCard(
                        totalCount = accounts.size,
                        selectedCount = selectedCount,
                        allSelected = allSelected,
                        copyFormat = copyFormat,
                        isBusy = isBusy,
                        onScanClones = onScanClones,
                        onToggleSelectAll = { onToggleSelectAll(!allSelected) },
                        onCopyFormatChange = onCopyFormatChange,
                        onExtractSelected = onExtractSelectedCookies
                    )
                }

                if (accounts.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "รายการตัวโคลน (${accounts.size})",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary
                            )
                            Text(
                                text = "บันทึกคุกกี้แล้ว ${accounts.count { it.savedCookie.isNotBlank() }} จอ",
                                style = MaterialTheme.typography.labelSmall,
                                color = EmeraldPrimary
                            )
                        }
                    }
                }

                if (accounts.isEmpty()) {
                    item { EmptyAccountsCard(onScanClones = onScanClones) }
                } else {
                    items(items = accounts, key = { it.packageName }) { account ->
                        AccountCloneCard(
                            account = account,
                            onToggleSelection = { onToggleSelection(account.packageName) },
                            onToggleEnabled = { onToggleEnabled(account.packageName, it) },
                            onSaveTarget = { placeId, vipLink ->
                                onUpdateTarget(account.packageName, placeId, vipLink)
                            },
                            onPullCookie = { onExtractSingleCookie(account.packageName) },
                            onCopyCookie = { onCopySingleCookie(account.savedCookie) },
                            onReInjectSaved = {
                                onInjectCookieAndSave(account.packageName, account.savedCookie, false)
                            },
                            onClearCookie = { onClearSavedCookie(account.packageName) },
                            onOpenInjectDialog = { injectTarget = account },
                            onOpenDeleteDialog = { deleteTarget = account }
                        )
                    }
                }
            }
        }
    }

    injectTarget?.let { target ->
        CookieLoginAndSaveDialog(
            account = target,
            onDismiss = { injectTarget = null },
            onInject = { cookie, launchAfter ->
                onInjectCookieAndSave(target.packageName, cookie, launchAfter)
                injectTarget = null
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = SurfaceSlate,
            title = { Text("ลบรายการตัวโคลน?", style = MaterialTheme.typography.titleLarge, color = TextPrimary) },
            text = {
                Text(
                    text = "ต้องการลบ ${target.packageName} ออกจากรายการติดตามหรือไม่ (ไม่ลบตัวแอปในเครื่อง)",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRemoveAccount(target.packageName)
                        deleteTarget = null
                    },
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CrimsonError,
                        contentColor = OnAccentDark
                    )
                ) {
                    Text("ลบรายการ")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text("ยกเลิก", color = TextSecondary)
                }
            }
        )
    }
}

/**
 * Batch Cookie Login & Smart Parser Card.
 * - Paste multiple lines (supports user:pass:cookie, user:cookie, or raw cookies)
 * - Strips usernames/passwords and counts exact valid cookies live
 * - Ticks checkboxes per clone account (synced with batch selection)
 * - Shows pairing preview (#1 -> clone1, #2 -> clone2)
 * - Supports Clean in-place, Copy clean cookies, and Batch Inject + Save + Auto-Launch
 */
@Composable
private fun QuickCookieLoginCard(
    accounts: List<CloneAccount>,
    isBusy: Boolean,
    copyFormat: CookieCopyFormat,
    onToggleSelection: (String) -> Unit,
    onToggleSelectAll: () -> Unit,
    onBatchLogin: (List<String>, List<ParsedCookieEntry>, Boolean) -> Unit,
    onCopyCleanCookies: (List<ParsedCookieEntry>, Boolean) -> Unit
) {
    var bulkInput by remember { mutableStateOf("") }
    var launchAfter by remember { mutableStateOf(true) }

    val parseReport = remember(bulkInput) { CookieParser.parseBulkText(bulkInput) }
    val selectedAccounts = remember(accounts) { accounts.filter { it.selectedForBatch } }
    val allSelected = accounts.isNotEmpty() && selectedAccounts.size == accounts.size
    val pairCount = minOf(selectedAccounts.size, parseReport.validCount)

    SundaeCard(
        borderColor = CaramelLight.copy(alpha = 0.55f),
        elevation = 8.dp
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(CyanContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Login,
                    contentDescription = null,
                    tint = CaramelLight,
                    modifier = Modifier.size(19.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "ล็อกอินด้วยคุกกี้แบบหลายจอ",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = TextPrimary
                )
                Text(
                    text = "รองรับ user:pass:cookie • คัดเอาเฉพาะคุกกี้ & นับจำนวนให้อัตโนมัติ",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
        }

        // Multi-line Bulk Paste Input
        OutlinedTextField(
            value = bulkInput,
            onValueChange = { bulkInput = it },
            label = { Text("วางคุกกี้ได้หลายบรรทัด (1 บรรทัด / 1 ไอดี)") },
            placeholder = {
                Text(
                    "user1:pass1:_|WARNING:-DO-NOT-SHARE-THIS...\n_|WARNING:-DO-NOT-SHARE-THIS...",
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily, fontSize = 10.sp)
                )
            },
            shape = RoundedCornerShape(16.dp),
            minLines = 3,
            maxLines = 6,
            textStyle = MaterialTheme.typography.bodySmall.copy(
                fontFamily = MonoFontFamily,
                fontSize = 10.sp,
                lineHeight = 14.sp
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("quick_cookie_login_input")
        )

        // Live Cookie Counter Chips
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(50),
                color = if (parseReport.validCount > 0) EmeraldContainer else SurfaceSlateHigh,
                border = BorderStroke(
                    1.dp,
                    if (parseReport.validCount > 0) EmeraldPrimary.copy(alpha = 0.5f)
                    else WaffleBorder.copy(alpha = 0.25f)
                )
            ) {
                Text(
                    text = "พบ ${parseReport.validCount} คุกกี้",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (parseReport.validCount > 0) EmeraldPrimary else TextMuted,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
            Surface(
                shape = RoundedCornerShape(50),
                color = if (selectedAccounts.isNotEmpty()) CyanContainer else SurfaceSlateHigh,
                border = BorderStroke(
                    1.dp,
                    if (selectedAccounts.isNotEmpty()) CaramelLight.copy(alpha = 0.5f)
                    else WaffleBorder.copy(alpha = 0.25f)
                )
            ) {
                Text(
                    text = "ติ๊กเลือก ${selectedAccounts.size} จอ",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (selectedAccounts.isNotEmpty()) CaramelLight else TextMuted,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
            if (parseReport.invalidLinesCount > 0) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color(0xFF401A21)
                ) {
                    Text(
                        text = "ข้าม ${parseReport.invalidLinesCount}",
                        style = MaterialTheme.typography.labelMedium,
                        color = CrimsonError,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        }

        // Clean / Copy Extracted Cookies Row
        if (parseReport.validCount > 0) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        bulkInput = CookieParser.formatCleanCookies(
                            parseReport.entries,
                            includeUsername = false
                        )
                    },
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, WaffleBorder.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("clean_cookies_button"),
                    contentPadding = PaddingValues(horizontal = 10.dp)
                ) {
                    Text(
                        text = "คัดเฉพาะคุกกี้",
                        style = MaterialTheme.typography.labelLarge,
                        color = TextPrimary,
                        maxLines = 1
                    )
                }
                FilledTonalButton(
                    onClick = {
                        onCopyCleanCookies(
                            parseReport.entries,
                            copyFormat == CookieCopyFormat.USER_AND_COOKIE
                        )
                    },
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = EmeraldContainer,
                        contentColor = EmeraldPrimary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("copy_parsed_cookies_button"),
                    contentPadding = PaddingValues(horizontal = 10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "คัดลอก (${parseReport.validCount})",
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1
                    )
                }
            }
        }

        // Clone Checkboxes Selector inside the Card
        if (accounts.isEmpty()) {
            Text(
                text = "ยังไม่มีตัวโคลนในรายการ — กดสแกนด้านล่างเพื่อดึงแอป com.roblox* ทั้งหมด",
                style = MaterialTheme.typography.bodySmall,
                color = AmberWarning
            )
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "ติ๊กเลือกจอโคลนที่จะใส่คุกกี้:",
                    style = MaterialTheme.typography.labelLarge,
                    color = TextPrimary
                )
                TextButton(
                    onClick = onToggleSelectAll,
                    modifier = Modifier.testTag("login_select_all_button")
                ) {
                    Text(
                        text = if (allSelected) "ยกเลิกทั้งหมด" else "ติ๊กทั้งหมด",
                        color = CaramelLight
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = SurfaceSlateHigh.copy(alpha = 0.7f),
                border = BorderStroke(1.dp, WaffleBorder.copy(alpha = 0.25f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(vertical = 4.dp)) {
                    accounts.forEach { acc ->
                        val selectedIdx = selectedAccounts.indexOfFirst { it.packageName == acc.packageName }
                        val matchedEntry = if (selectedIdx >= 0) parseReport.entries.getOrNull(selectedIdx) else null
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onToggleSelection(acc.packageName) }
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = acc.selectedForBatch,
                                onCheckedChange = { onToggleSelection(acc.packageName) },
                                colors = CheckboxDefaults.colors(
                                    checkedColor = CaramelLight,
                                    checkmarkColor = OnAccentDark,
                                    uncheckedColor = TextMuted
                                )
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = acc.packageName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (acc.selectedForBatch) TextPrimary else TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (matchedEntry != null) {
                                    val userTag = if (matchedEntry.username.isNotBlank()) "@${matchedEntry.username}"
                                    else "คุกกี้ #${selectedIdx + 1}"
                                    Text(
                                        text = "จับคู่: $userTag",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = EmeraldPrimary
                                    )
                                } else if (acc.selectedForBatch) {
                                    Text(
                                        text = "รอคุกกี้ลำดับ #${selectedIdx + 1}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = AmberWarning
                                    )
                                }
                            }
                            if (acc.savedCookie.isNotBlank()) {
                                Text(
                                    text = "มีคุกกี้แล้ว",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextMuted,
                                    modifier = Modifier.padding(end = 8.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Auto launch toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { launchAfter = !launchAfter },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "เปิดเกมอัตโนมัติหลังล็อกอินสำเร็จ",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
            Switch(
                checked = launchAfter,
                onCheckedChange = { launchAfter = it },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = OnAccentDark,
                    checkedTrackColor = EmeraldPrimary,
                    uncheckedThumbColor = TextMuted,
                    uncheckedTrackColor = SurfaceSlateHigh
                )
            )
        }

        // Primary Batch Inject Button
        CaramelPillButton(
            text = when {
                pairCount > 0 -> "ล็อกอิน & บันทึกที่ติ๊ก ($pairCount จอ)"
                else -> "ล็อกอินด้วย Cookie"
            },
            icon = Icons.Rounded.Login,
            loading = isBusy,
            enabled = pairCount > 0,
            onClick = {
                val pkgs = selectedAccounts.map { it.packageName }
                val entries = parseReport.entries
                bulkInput = ""
                onBatchLogin(pkgs, entries, launchAfter)
            },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("quick_cookie_login_button")
        )
    }
}

@Composable
private fun BatchToolsCard(
    totalCount: Int,
    selectedCount: Int,
    allSelected: Boolean,
    copyFormat: CookieCopyFormat,
    isBusy: Boolean,
    onScanClones: () -> Unit,
    onToggleSelectAll: () -> Unit,
    onCopyFormatChange: (CookieCopyFormat) -> Unit,
    onExtractSelected: () -> Unit
) {
    SundaeCard {
        CaramelPillButton(
            text = "สแกนหาแอปโคลน + ใส่สคริปต์ซ้ำ",
            icon = Icons.Rounded.Radar,
            loading = isBusy,
            onClick = onScanClones,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("scan_clones_button")
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = onToggleSelectAll,
                enabled = totalCount > 0,
                modifier = Modifier
                    .height(48.dp)
                    .testTag("select_all_button"),
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, WaffleBorder.copy(alpha = 0.45f)),
                contentPadding = PaddingValues(horizontal = 14.dp)
            ) {
                Icon(
                    imageVector = if (allSelected) Icons.Rounded.CheckBox
                    else Icons.Rounded.CheckBoxOutlineBlank,
                    contentDescription = null,
                    tint = EmeraldPrimary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (allSelected) stringResource(R.string.btn_deselect_all)
                    else stringResource(R.string.btn_select_all),
                    style = MaterialTheme.typography.labelLarge,
                    color = TextPrimary
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = "เลือก $selectedCount/$totalCount",
                style = MaterialTheme.typography.labelSmall,
                color = if (selectedCount > 0) EmeraldPrimary else TextMuted
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = "รูปแบบ:", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            FilterChip(
                selected = copyFormat == CookieCopyFormat.COOKIE_ONLY,
                onClick = { onCopyFormatChange(CookieCopyFormat.COOKIE_ONLY) },
                label = { Text(stringResource(R.string.copy_format_cookie)) },
                shape = RoundedCornerShape(50),
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = EmeraldContainer,
                    selectedLabelColor = EmeraldPrimary
                ),
                modifier = Modifier.testTag("format_cookie_only_chip")
            )
            FilterChip(
                selected = copyFormat == CookieCopyFormat.USER_AND_COOKIE,
                onClick = { onCopyFormatChange(CookieCopyFormat.USER_AND_COOKIE) },
                label = { Text(stringResource(R.string.copy_format_user_cookie)) },
                shape = RoundedCornerShape(50),
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = EmeraldContainer,
                    selectedLabelColor = EmeraldPrimary
                ),
                modifier = Modifier.testTag("format_user_cookie_chip")
            )
        }

        FilledTonalButton(
            onClick = onExtractSelected,
            enabled = !isBusy && selectedCount > 0,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("extract_copy_cookies_button"),
            shape = RoundedCornerShape(50),
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = EmeraldContainer,
                contentColor = EmeraldPrimary
            )
        ) {
            Icon(
                imageVector = Icons.Outlined.ContentCopy,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "ดึง บันทึก & คัดลอกคุกกี้ ($selectedCount)",
                style = MaterialTheme.typography.labelLarge
            )
        }
    }
}

@Composable
private fun AccountCloneCard(
    account: CloneAccount,
    onToggleSelection: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onSaveTarget: (String, String) -> Unit,
    onPullCookie: () -> Unit,
    onCopyCookie: () -> Unit,
    onReInjectSaved: () -> Unit,
    onClearCookie: () -> Unit,
    onOpenInjectDialog: () -> Unit,
    onOpenDeleteDialog: () -> Unit
) {
    var placeInput by remember(account.packageName, account.placeId) { mutableStateOf(account.placeId) }
    var vipInput by remember(account.packageName, account.vipLink) { mutableStateOf(account.vipLink) }
    var revealCookie by remember(account.packageName) { mutableStateOf(false) }

    val hasUnsavedChanges = placeInput.trim() != account.placeId || vipInput.trim() != account.vipLink
    val hasSavedCookie = account.savedCookie.isNotBlank()

    SundaeCard(
        modifier = Modifier.testTag("account_card_${account.packageName}"),
        borderColor = when {
            account.selectedForBatch -> EmeraldPrimary.copy(alpha = 0.65f)
            account.enabled -> WaffleBorder.copy(alpha = 0.35f)
            else -> WaffleBorder.copy(alpha = 0.16f)
        },
        elevation = 4.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = account.selectedForBatch,
                onCheckedChange = { onToggleSelection() },
                colors = CheckboxDefaults.colors(
                    checkedColor = EmeraldPrimary,
                    checkmarkColor = OnAccentDark,
                    uncheckedColor = TextMuted
                ),
                modifier = Modifier.testTag("account_checkbox_${account.packageName}")
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = account.packageName,
                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = MonoFontFamily),
                    color = if (account.enabled) TextPrimary else TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val userText = if (account.robloxUsername.isNotBlank()) "@${account.robloxUsername}"
                else account.displayLabel.ifBlank { "ยังไม่ทราบชื่อไอดี" }
                Text(
                    text = userText,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (account.robloxUsername.isNotBlank()) CaramelLight else TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Switch(
                checked = account.enabled,
                onCheckedChange = onToggleEnabled,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = OnAccentDark,
                    checkedTrackColor = EmeraldPrimary,
                    uncheckedThumbColor = TextMuted,
                    uncheckedTrackColor = SurfaceSlateHigh
                ),
                modifier = Modifier.testTag("account_switch_${account.packageName}")
            )
        }

        OutlinedTextField(
            value = placeInput,
            onValueChange = { placeInput = it },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            label = { Text("Place ID (เลขแมพ)") },
            placeholder = { Text("เช่น 2753915549") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("place_input_${account.packageName}")
        )
        OutlinedTextField(
            value = vipInput,
            onValueChange = { vipInput = it },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            label = { Text("ลิงก์ VIP Server (ไม่บังคับ)") },
            placeholder = { Text("https://www.roblox.com/games/...") },
            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("vip_input_${account.packageName}")
        )

        // Saved Cookie Slot
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = SurfaceSlateHigh.copy(alpha = 0.85f),
            border = BorderStroke(
                1.dp,
                if (hasSavedCookie) EmeraldPrimary.copy(alpha = 0.45f)
                else WaffleBorder.copy(alpha = 0.25f)
            )
        ) {
            Column(
                modifier = Modifier.padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (hasSavedCookie) "คุกกี้ที่บันทึกไว้ (Local)"
                        else "ยังไม่มีคุกกี้บันทึกในช่องนี้",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (hasSavedCookie) EmeraldPrimary else TextMuted
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onPullCookie,
                            modifier = Modifier.testTag("pull_cookie_${account.packageName}")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CloudDownload,
                                contentDescription = "ดึงคุกกี้จากตัวโคลนมาเก็บ",
                                tint = CaramelLight,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        if (hasSavedCookie) {
                            IconButton(onClick = { revealCookie = !revealCookie }) {
                                Icon(
                                    imageVector = if (revealCookie) Icons.Outlined.VisibilityOff
                                    else Icons.Outlined.Visibility,
                                    contentDescription = if (revealCookie) "ซ่อนคุกกี้" else "แสดงคุกกี้",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(onClick = onCopyCookie) {
                                Icon(
                                    imageVector = Icons.Outlined.ContentCopy,
                                    contentDescription = "คัดลอกคุกกี้บัญชีนี้",
                                    tint = EmeraldPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(onClick = onClearCookie) {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteOutline,
                                    contentDescription = "ล้างคุกกี้ที่บันทึกไว้",
                                    tint = CrimsonError,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                if (hasSavedCookie) {
                    Text(
                        text = if (revealCookie) account.savedCookie
                        else "${account.savedCookie.take(28)}••••••••••••••••••••",
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = MonoFontFamily,
                            fontSize = 10.sp
                        ),
                        color = TextSecondary,
                        maxLines = if (revealCookie) 3 else 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Action Pill Buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (hasUnsavedChanges) {
                CaramelPillButton(
                    text = "บันทึก",
                    icon = Icons.Rounded.Save,
                    onClick = { onSaveTarget(placeInput, vipInput) },
                    modifier = Modifier.testTag("save_target_${account.packageName}")
                )
            }
            if (hasSavedCookie) {
                FilledTonalButton(
                    onClick = onReInjectSaved,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = EmeraldContainer,
                        contentColor = EmeraldPrimary
                    ),
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) {
                    Text("Inject ซ้ำ", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            }
            FilledTonalButton(
                onClick = onOpenInjectDialog,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("inject_cookie_${account.packageName}"),
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = SurfaceSlateHigh,
                    contentColor = CaramelLight
                ),
                contentPadding = PaddingValues(horizontal = 10.dp)
            ) {
                Icon(imageVector = Icons.Outlined.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = if (hasSavedCookie) "เปลี่ยนคุกกี้" else "ล็อกอิน Cookie",
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onOpenDeleteDialog,
                modifier = Modifier.testTag("delete_account_${account.packageName}")
            ) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = "ลบรายการ ${account.packageName}",
                    tint = CrimsonError,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

@Composable
private fun CookieLoginAndSaveDialog(
    account: CloneAccount,
    onDismiss: () -> Unit,
    onInject: (String, Boolean) -> Unit
) {
    var cookieInput by remember { mutableStateOf("") }
    var maskText by remember { mutableStateOf(true) }
    var launchAfter by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceSlate,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(imageVector = Icons.Rounded.Security, contentDescription = null, tint = CaramelLight)
                Text("ล็อกอิน & บันทึกคุกกี้", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(account.packageName, style = MaterialTheme.typography.labelSmall, color = CaramelLight)
                OutlinedTextField(
                    value = cookieInput,
                    onValueChange = { cookieInput = it },
                    shape = RoundedCornerShape(14.dp),
                    label = { Text("วางค่า .ROBLOSECURITY") },
                    placeholder = { Text("_|WARNING:-DO-NOT-SHARE-THIS...") },
                    visualTransformation = if (maskText) PasswordVisualTransformation()
                    else VisualTransformation.None,
                    maxLines = 4,
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("inject_cookie_input")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("เปิดเกมทันทีหลัง Inject", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    Switch(
                        checked = launchAfter,
                        onCheckedChange = { launchAfter = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = OnAccentDark,
                            checkedTrackColor = EmeraldPrimary
                        )
                    )
                }
                TextButton(
                    onClick = { maskText = !maskText },
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text(if (maskText) "แสดงข้อความคุกกี้" else "ซ่อนข้อความคุกกี้", color = CaramelLight)
                }
            }
        },
        confirmButton = {
            CaramelPillButton(
                text = "Inject & บันทึก",
                enabled = cookieInput.trim().length >= 20,
                onClick = {
                    val temp = cookieInput
                    cookieInput = ""
                    onInject(temp, launchAfter)
                },
                modifier = Modifier.testTag("confirm_inject_button")
            )
        },
        dismissButton = {
            TextButton(onClick = {
                cookieInput = ""
                onDismiss()
            }) {
                Text("ยกเลิก", color = TextSecondary)
            }
        }
    )
}

@Composable
private fun EmptyAccountsCard(onScanClones: () -> Unit) {
    SundaeCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(58.dp)
                    .clip(CircleShape)
                    .background(EmeraldContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.ManageAccounts,
                    contentDescription = null,
                    tint = EmeraldPrimary,
                    modifier = Modifier.size(28.dp)
                )
            }
            Text(stringResource(R.string.accounts_empty_title), style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            Text(stringResource(R.string.accounts_empty_desc), style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            Spacer(modifier = Modifier.height(4.dp))
            CaramelPillButton(text = "สแกนหาตัวโคลนทันที", icon = Icons.Rounded.Radar, onClick = onScanClones)
        }
    }
}
