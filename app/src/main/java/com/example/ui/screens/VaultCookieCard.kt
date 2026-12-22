package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.VaultAccountEntry
import com.example.data.VaultCategory
import com.example.ui.components.CaramelPillButton
import com.example.ui.components.SundaeCard
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.BgObsidian
import com.example.ui.theme.CaramelLight
import com.example.ui.theme.CrimsonContainer
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.CyanSecondary
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.OutlineSubtle
import com.example.ui.theme.SurfaceSlateHigh
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WaffleBorder

/**
 * 4-Category synced Cookie Vault supporting `id:password:cookie` (or raw `cookie`) format.
 */
@Composable
fun VaultCookieCard(
    entries: List<VaultAccountEntry>,
    isSyncConfigured: Boolean,
    hasFreeWorkerSlot: Boolean,
    isBusy: Boolean,
    onAddBulkEntries: (String, VaultCategory) -> Unit,
    onCopyCategoryAll: (VaultCategory) -> Unit,
    onCopyIdPass: (VaultAccountEntry) -> Unit,
    onMoveCategory: (VaultAccountEntry, VaultCategory) -> Unit,
    onDeleteEntry: (VaultAccountEntry) -> Unit,
    onDeployToFreeSlot: (VaultAccountEntry) -> Unit,
    onRemoteLogout: (VaultAccountEntry) -> Unit,
    onSyncNow: () -> Unit,
    onClearCategory: ((VaultCategory) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var selectedCategory by rememberSaveable { mutableStateOf(VaultCategory.READY) }
    var bulkInput by remember { mutableStateOf("") }
    var showBulkInput by rememberSaveable { mutableStateOf(false) }
    var confirmClearCategory by remember { mutableStateOf<VaultCategory?>(null) }

    val counts = remember(entries) {
        VaultCategory.entries.associateWith { cat -> entries.count { it.category == cat } }
    }
    val visibleEntries = remember(entries, selectedCategory) {
        entries.filter { it.category == selectedCategory }
    }

    SundaeCard(modifier = modifier.fillMaxWidth()) {
        // Header + Sync status button
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Inventory2,
                contentDescription = null,
                tint = CaramelLight,
                modifier = Modifier.size(22.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "คลังคุกกี้ 4 หมวด (id:pass:cookie)",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (isSyncConfigured) "ซิงก์กับห้องส่วนตัว Firebase แล้ว"
                    else "เก็บในเครื่อง (ตั้งค่ารหัสห้องซิงก์ในหน้าตั้งค่า)",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isSyncConfigured) EmeraldPrimary else TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (isSyncConfigured) {
                IconButton(
                    onClick = onSyncNow,
                    enabled = !isBusy,
                    modifier = Modifier.testTag("vault_sync_now_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Sync,
                        contentDescription = "ซิงก์คลังคุกกี้",
                        tint = CaramelLight
                    )
                }
            }
        }

        // 4 Category Pill Chips (scrollable horizontally for narrow screens)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            VaultCategory.entries.forEach { category ->
                val active = selectedCategory == category
                val (accent, bg) = categoryColors(category)
                val count = counts[category] ?: 0
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (active) bg else BgObsidian.copy(alpha = 0.55f),
                    border = BorderStroke(
                        width = if (active) 1.5.dp else 1.dp,
                        color = if (active) accent else WaffleBorder.copy(alpha = 0.25f)
                    ),
                    modifier = Modifier
                        .height(48.dp)
                        .clickable { selectedCategory = category }
                        .testTag("vault_chip_${category.key}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = category.label,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (active) accent else TextSecondary,
                            maxLines = 1
                        )
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (active) accent.copy(alpha = 0.2f) else SurfaceSlateHigh
                        ) {
                            Text(
                                text = count.toString(),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (active) accent else TextMuted,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        }

        // Live Farming Total Banner when viewing FARMING
        if (selectedCategory == VaultCategory.FARMING) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = EmeraldContainer,
                border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "กำลังฟาร์มอยู่: ${visibleEntries.size} ไอดี",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = EmeraldPrimary,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }
        }

        // Category Action Buttons (Add Bulk + Copy All)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilledTonalButton(
                onClick = { showBulkInput = !showBulkInput },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("vault_toggle_add_button"),
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = CyanContainer,
                    contentColor = CyanSecondary
                ),
                contentPadding = PaddingValues(horizontal = 10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.AddCircleOutline,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (showBulkInput) "ซ่อนช่องวาง" else "เพิ่มหลายไอดี",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            OutlinedButton(
                onClick = { onCopyCategoryAll(selectedCategory) },
                enabled = visibleEntries.isNotEmpty(),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("vault_copy_all_button"),
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, WaffleBorder.copy(alpha = 0.45f)),
                contentPadding = PaddingValues(horizontal = 10.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.ContentCopy,
                    contentDescription = null,
                    tint = if (visibleEntries.isNotEmpty()) CaramelLight else TextMuted,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "คัดลอกทั้งหมด (${visibleEntries.size})",
                    color = if (visibleEntries.isNotEmpty()) TextPrimary else TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Clear Stock action for Ready Stock (or any selected category when provided)
        if (onClearCategory != null && selectedCategory == VaultCategory.READY && visibleEntries.isNotEmpty()) {
            OutlinedButton(
                onClick = { confirmClearCategory = VaultCategory.READY },
                enabled = !isBusy,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("vault_clear_ready_button"),
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, CrimsonError.copy(alpha = 0.55f))
            ) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = null,
                    tint = CrimsonError,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "ล้างสต็อกพร้อมใช้งาน (${visibleEntries.size})",
                    color = CrimsonError,
                    maxLines = 1
                )
            }
        }

        // Expandable Bulk Multi-line Input (`id:password:cookie` or `cookie`)
        if (showBulkInput) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = bulkInput,
                    onValueChange = { bulkInput = it },
                    label = { Text("วางรายการลงหมวด '${selectedCategory.label}'") },
                    placeholder = {
                        Text(
                            "user1:pass1:_|WARNING:-DO-NOT-SHARE-THIS...\n_|WARNING:-DO-NOT-SHARE-THIS...",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily)
                        )
                    },
                    textStyle = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = MonoFontFamily,
                        fontSize = 11.sp
                    ),
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("vault_bulk_input")
                )
                CaramelPillButton(
                    text = "นำเข้า & ซิงก์เข้าหมวด '${selectedCategory.label}'",
                    icon = Icons.Outlined.CloudUpload,
                    enabled = bulkInput.isNotBlank() && !isBusy,
                    loading = isBusy,
                    onClick = {
                        val payload = bulkInput
                        bulkInput = ""
                        showBulkInput = false
                        onAddBulkEntries(payload, selectedCategory)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("vault_bulk_submit_button")
                )
            }
        }

        // Entries List
        if (visibleEntries.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(BgObsidian.copy(alpha = 0.45f))
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "ยังไม่มีรายการในหมวด '${selectedCategory.label}'",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                visibleEntries.take(60).forEach { entry ->
                    VaultEntryRow(
                        entry = entry,
                        hasFreeWorkerSlot = hasFreeWorkerSlot,
                        onCopyIdPass = { onCopyIdPass(entry) },
                        onMoveToReady = { onMoveCategory(entry, VaultCategory.READY) },
                        onMoveToInvalid = { onMoveCategory(entry, VaultCategory.INVALID) },
                        onDeploy = { onDeployToFreeSlot(entry) },
                        onRemoteLogout = { onRemoteLogout(entry) },
                        onDelete = { onDeleteEntry(entry) }
                    )
                }
                if (visibleEntries.size > 60) {
                    Text(
                        text = "แสดง 60 จากทั้งหมด ${visibleEntries.size} รายการ (กดคัดลอกทั้งหมดเพื่อนำออกครบทุกไอดี)",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                }
            }
        }
    }

    confirmClearCategory?.let { cat ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmClearCategory = null },
            containerColor = com.example.ui.theme.SurfaceSlate,
            title = {
                Text(
                    text = "ล้างหมวด '${cat.label}'?",
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary
                )
            },
            text = {
                Text(
                    text = "ต้องการลบรายการทั้งหมดในหมวด '${cat.label}' ออกจากคลังและห้องซิงก์ Firebase หรือไม่",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            },
            confirmButton = {
                FilledTonalButton(
                    onClick = {
                        onClearCategory?.invoke(cat)
                        confirmClearCategory = null
                    },
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = CrimsonContainer,
                        contentColor = CrimsonError
                    )
                ) {
                    Text("ยืนยันล้างทั้งหมด")
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { confirmClearCategory = null }) {
                    Text("ยกเลิก", color = TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun VaultEntryRow(
    entry: VaultAccountEntry,
    hasFreeWorkerSlot: Boolean,
    onCopyIdPass: () -> Unit,
    onMoveToReady: () -> Unit,
    onMoveToInvalid: () -> Unit,
    onDeploy: () -> Unit,
    onRemoteLogout: () -> Unit,
    onDelete: () -> Unit
) {
    var reveal by remember(entry.id) { mutableStateOf(false) }
    val (accent, _) = categoryColors(entry.category)

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = BgObsidian.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.3f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = entry.displayName(),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val meta = buildString {
                        if (entry.password.isNotBlank()) append("มี id:pass • ")
                        if (entry.assignedDevice.isNotBlank()) append("${entry.assignedDevice} ")
                        if (entry.assignedPackage.isNotBlank()) append("(${entry.assignedPackage.substringAfterLast('.')}) ")
                        if (entry.placeId.isNotBlank()) append("• แมพ ${entry.placeId}")
                    }.trim().trimEnd('•').trim()
                    if (meta.isNotEmpty()) {
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(onClick = { reveal = !reveal }) {
                    Icon(
                        imageVector = if (reveal) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                        contentDescription = if (reveal) "ซ่อนข้อมูล" else "แสดงข้อมูล",
                        tint = TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = "ลบรายการ",
                        tint = CrimsonError,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Text(
                text = if (reveal) entry.toRawLine() else "${entry.cookie.take(26)}••••••••••••",
                style = MaterialTheme.typography.bodySmall.copy(
                    fontFamily = MonoFontFamily,
                    fontSize = 10.sp
                ),
                color = TextMuted,
                maxLines = if (reveal) 3 else 1,
                overflow = TextOverflow.Ellipsis
            )

            // Category-specific quick actions
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when (entry.category) {
                    VaultCategory.READY -> {
                        CaramelPillButton(
                            text = if (hasFreeWorkerSlot) "ส่งเข้าจอว่างบนคลาวด์" else "ส่งเข้าคลาวด์ (รอจอว่าง)",
                            icon = Icons.Rounded.RocketLaunch,
                            onClick = onDeploy,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("vault_deploy_${entry.id}")
                        )
                        OutlinedButton(
                            onClick = onMoveToInvalid,
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(1.dp, OutlineSubtle),
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text("ย้ายไปเสีย/แบน", color = CrimsonError, style = MaterialTheme.typography.labelMedium)
                        }
                    }

                    VaultCategory.FARMING -> {
                        FilledTonalButton(
                            onClick = onRemoteLogout,
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = CrimsonContainer,
                                contentColor = CrimsonError
                            ),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("vault_logout_${entry.id}")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Logout,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("สั่งออก / ล็อกเอาต์", maxLines = 1)
                        }
                    }

                    VaultCategory.NEED_VERIFY -> {
                        FilledTonalButton(
                            onClick = onCopyIdPass,
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = AmberContainer,
                                contentColor = AmberWarning
                            ),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("vault_copy_idpass_${entry.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ContentCopy,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("คัดลอก id:pass", maxLines = 1)
                        }
                        FilledTonalButton(
                            onClick = onMoveToReady,
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = EmeraldContainer,
                                contentColor = EmeraldPrimary
                            ),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("vault_move_ready_${entry.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Replay,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("ย้ายกลับพร้อมใช้", maxLines = 1)
                        }
                    }

                    VaultCategory.INVALID -> {
                        FilledTonalButton(
                            onClick = onMoveToReady,
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = EmeraldContainer,
                                contentColor = EmeraldPrimary
                            ),
                            modifier = Modifier.height(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Replay,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("ย้ายกลับพร้อมใช้", maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

private fun categoryColors(category: VaultCategory): Pair<Color, Color> = when (category) {
    VaultCategory.READY -> CyanSecondary to CyanContainer
    VaultCategory.FARMING -> EmeraldPrimary to EmeraldContainer
    VaultCategory.NEED_VERIFY -> AmberWarning to AmberContainer
    VaultCategory.INVALID -> CrimsonError to CrimsonContainer
}
