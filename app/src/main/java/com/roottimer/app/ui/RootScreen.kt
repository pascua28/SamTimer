package com.roottimer.app.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.roottimer.app.R

@Composable
private fun TransportPill(
    label: String,
    value: String,
    dotColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        color = Surface2,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, Border),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(8.dp)
                    .background(dotColor, CircleShape)
            )
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = label,
                    fontSize = 10.sp,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = value,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = dotColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SettingRow(
    @DrawableRes iconRes: Int,
    iconTint: Color,
    iconBg: Color,
    title: String,
    description: String,
    checked: Boolean,
    checkedTrackColor: Color = Accent,
    onCheckedChange: (Boolean) -> Unit,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(iconBg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                    modifier = Modifier.weight(1f, fill = false),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (actionLabel != null && onActionClick != null) {
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        color = SkySoft,
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, Sky.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable(onClick = onActionClick),
                    ) {
                        Text(
                            text = actionLabel,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = Sky,
                        )
                    }
                }
            }
            Text(
                text = description,
                fontSize = 11.sp,
                lineHeight = 14.sp,
                color = TextSecondary,
                modifier = Modifier.padding(top = 1.dp),
            )
        }
        Spacer(Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = OnAccent,
                checkedTrackColor = checkedTrackColor,
                uncheckedThumbColor = TextSecondary,
                uncheckedTrackColor = Surface2,
                uncheckedBorderColor = Border,
            ),
        )
    }
}

@Composable
private fun SmallIconAction(
    @DrawableRes iconRes: Int,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val alpha = if (enabled) 1f else 0.4f
    Row(
        modifier = Modifier
            .alpha(alpha)
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = label,
            tint = TextSecondary,
            modifier = Modifier.size(13.dp),
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = TextSecondary,
        )
    }
}

@Composable
fun RootScreen(
    versionName: String,
    rootLabel: String,
    rootDetail: String,
    rootDot: Color,
    isRooted: Boolean,
    shizukuLabel: String,
    shizukuDot: Color,
    adbLabel: String,
    adbDot: Color,
    adbActive: Boolean,
    showAdbSetupButton: Boolean,
    statusText: String,
    statusColor: Color,
    runLabel: String,
    runEnabled: Boolean,
    isRunning: Boolean,
    autoRoot: Boolean,
    autoSoftReboot: Boolean,
    adbMode: Boolean,
    safeMode: Boolean,
    logs: List<String>,
    onRun: () -> Unit,
    onSoftRebootNow: () -> Unit,
    onSetupAdbNow: () -> Unit,
    onAutoToggle: (Boolean) -> Unit,
    onAutoSoftRebootToggle: (Boolean) -> Unit,
    onAdbModeToggle: (Boolean) -> Unit,
    onSafeToggle: (Boolean) -> Unit,
    onCopyLogs: () -> Unit,
    onClearLogs: () -> Unit,
) {
    val animatedRootColor by animateColorAsState(
        targetValue = rootDot,
        animationSpec = tween(350),
        label = "rootColor",
    )
    val pulseTransition = rememberInfiniteTransition(label = "pulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(850),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulseAlpha",
    )

    Surface(
        color = Bg,
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
        ) {
            // ── Header ────────────────────────────────────────────────
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFF1A4232), Color(0xFF0E241C))
                            )
                        )
                        .border(1.dp, Accent.copy(alpha = 0.35f), RoundedCornerShape(13.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_bolt),
                        contentDescription = null,
                        tint = Accent,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stringResource(R.string.app_title),
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                        )
                        if (isRunning) {
                            Spacer(Modifier.width(8.dp))
                            Box(
                                Modifier
                                    .size(8.dp)
                                    .alpha(pulseAlpha)
                                    .background(Warn, CircleShape)
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.app_subtitle),
                        fontSize = 11.sp,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Surface(
                    color = Surface2,
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, Border),
                ) {
                    Text(
                        text = "v$versionName",
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextSecondary,
                    )
                }
            }

            // ── Scrollable middle + console ──────────────────────────
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
            ) {
                // ── Hero Status Card ─────────────────────────────────
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = Surface1,
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(
                        1.dp,
                        if (isRooted) Accent.copy(alpha = 0.28f) else Border,
                    ),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(CircleShape)
                                    .background(animatedRootColor.copy(alpha = 0.14f))
                                    .border(1.dp, animatedRootColor.copy(alpha = 0.3f), CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    painter = painterResource(
                                        if (isRooted) R.drawable.ic_check_circle else R.drawable.ic_info
                                    ),
                                    contentDescription = null,
                                    tint = animatedRootColor,
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = rootLabel,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = animatedRootColor,
                                )
                                Text(
                                    text = rootDetail,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                    color = TextSecondary,
                                )
                            }
                            if (isRooted && !isRunning) {
                                Spacer(Modifier.width(8.dp))
                                Surface(
                                    color = Surface2,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, Warn.copy(alpha = 0.35f)),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable(onClick = onSoftRebootNow),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_power),
                                            contentDescription = null,
                                            tint = Warn,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Spacer(Modifier.width(5.dp))
                                        Text(
                                            text = stringResource(R.string.soft_reboot_btn),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Warn,
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TransportPill(
                                label = "Shizuku",
                                value = shizukuLabel,
                                dotColor = shizukuDot,
                                modifier = Modifier.weight(1f),
                            )
                            TransportPill(
                                label = stringResource(R.string.adb_label),
                                value = adbLabel,
                                dotColor = adbDot,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                // ── Primary Action Button ────────────────────────────
                val buttonContainerColor = when {
                    isRunning -> Surface2
                    adbActive && !isRooted -> Sky
                    else -> Accent
                }
                val buttonContentColor = when {
                    isRunning -> TextPrimary
                    adbActive && !isRooted -> Color(0xFF041C28)
                    else -> OnAccent
                }
                Button(
                    onClick = onRun,
                    enabled = runEnabled,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp),
                    shape = RoundedCornerShape(16.dp),
                    contentPadding = PaddingValues(horizontal = 18.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = buttonContainerColor,
                        contentColor = buttonContentColor,
                        disabledContainerColor = Surface2,
                        disabledContentColor = TextSecondary,
                    ),
                ) {
                    if (isRunning) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = Accent,
                            strokeWidth = 2.4.dp,
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = runLabel,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    } else {
                        Icon(
                            painter = painterResource(
                                if (isRooted) R.drawable.ic_restart else R.drawable.ic_bolt
                            ),
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = runLabel,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }

                // ── Status Banner ────────────────────────────────────
                if (statusText.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = statusColor.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.25f)),
                    ) {
                        Text(
                            text = statusText,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = statusColor,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))

                // ── Controls Header ──────────────────────────────────
                Text(
                    text = stringResource(R.string.options_label),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextMuted,
                    letterSpacing = 1.8.sp,
                    modifier = Modifier.padding(start = 6.dp, bottom = 6.dp),
                )

                // ── Grouped Settings Card ────────────────────────────
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = Surface1,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, Border),
                ) {
                    Column {
                        SettingRow(
                            iconRes = R.drawable.ic_restart,
                            iconTint = Accent,
                            iconBg = AccentSoft,
                            title = stringResource(R.string.auto_title),
                            description = stringResource(R.string.auto_desc),
                            checked = autoRoot,
                            checkedTrackColor = Accent,
                            onCheckedChange = onAutoToggle,
                        )
                        HorizontalDivider(Modifier.padding(horizontal = 14.dp), color = Border)
                        SettingRow(
                            iconRes = R.drawable.ic_power,
                            iconTint = Warn,
                            iconBg = WarnSoft,
                            title = stringResource(R.string.soft_reboot_title),
                            description = stringResource(R.string.soft_reboot_desc),
                            checked = autoSoftReboot,
                            checkedTrackColor = Warn,
                            onCheckedChange = onAutoSoftRebootToggle,
                        )
                        HorizontalDivider(Modifier.padding(horizontal = 14.dp), color = Border)
                        SettingRow(
                            iconRes = R.drawable.ic_usb,
                            iconTint = Sky,
                            iconBg = SkySoft,
                            title = stringResource(R.string.adb_mode_title),
                            description = stringResource(R.string.adb_mode_desc),
                            checked = adbMode,
                            checkedTrackColor = Sky,
                            onCheckedChange = onAdbModeToggle,
                            actionLabel = if (showAdbSetupButton) stringResource(R.string.adb_setup_btn) else null,
                            onActionClick = if (showAdbSetupButton) onSetupAdbNow else null,
                        )
                        HorizontalDivider(Modifier.padding(horizontal = 14.dp), color = Border)
                        SettingRow(
                            iconRes = R.drawable.ic_shield,
                            iconTint = Danger,
                            iconBg = DangerSoft,
                            title = stringResource(R.string.safe_title),
                            description = stringResource(R.string.safe_desc),
                            checked = safeMode,
                            checkedTrackColor = Warn,
                            onCheckedChange = onSafeToggle,
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))
            }

            // ── Console Header ───────────────────────────────────────
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_terminal),
                    contentDescription = null,
                    tint = TextMuted,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.log_label),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextMuted,
                    letterSpacing = 1.8.sp,
                )
                if (logs.isNotEmpty()) {
                    Spacer(Modifier.width(6.dp))
                    Surface(color = Surface2, shape = RoundedCornerShape(50)) {
                        Text(
                            text = logs.size.toString(),
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                            fontSize = 10.sp,
                            color = TextSecondary,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                SmallIconAction(
                    iconRes = R.drawable.ic_copy,
                    label = stringResource(R.string.log_copy),
                    enabled = logs.isNotEmpty(),
                    onClick = onCopyLogs,
                )
                SmallIconAction(
                    iconRes = R.drawable.ic_clear,
                    label = stringResource(R.string.log_clear),
                    enabled = logs.isNotEmpty() && !isRunning,
                    onClick = onClearLogs,
                )
            }

            // ── Console Output Card ──────────────────────────────────
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 150.dp, max = 260.dp)
                    .padding(bottom = 12.dp),
                color = Term,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, Border),
            ) {
                if (logs.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.log_empty),
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            color = TextMuted,
                        )
                    }
                } else {
                    val listState = rememberLazyListState()
                    LaunchedEffect(logs.size) {
                        listState.animateScrollToItem(logs.size - 1)
                    }
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        items(logs) { line ->
                            val color = when {
                                line.contains("ROOT OK") || line.contains("KSU_LOADED") ||
                                    line.contains("partitions to read-only") ||
                                    line.contains("bind mount active") ||
                                    line.contains("[+]") ||
                                    line.contains("성공") || line.contains("verified") -> Accent
                                line.contains("실패") || line.contains("error") ||
                                    line.contains("[-]") -> Danger
                                line.contains("[!]") || line.contains("warn") -> Warn
                                line.contains("[*]") || line.contains("[i]") ||
                                    line.contains("local adb") -> Sky
                                else -> Color(0xFFB7C2CE)
                            }
                            Text(
                                text = line,
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                fontFamily = FontFamily.Monospace,
                                color = color,
                            )
                        }
                    }
                }
            }
        }
    }
}
