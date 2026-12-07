package com.seekerguard.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.seekerguard.AppTab
import com.seekerguard.SeekerGuardUiState
import com.seekerguard.data.PoolToken
import com.seekerguard.data.SafetyVerdict
import com.seekerguard.data.ScanAuditResult
import com.seekerguard.data.SolanaPayloadParser
import com.seekerguard.ui.theme.AccentIndigo
import com.seekerguard.ui.theme.BgObsidian
import com.seekerguard.ui.theme.BorderSlate
import com.seekerguard.ui.theme.SolanaEmerald
import com.seekerguard.ui.theme.SolanaPurple
import com.seekerguard.ui.theme.StatusCaution
import com.seekerguard.ui.theme.StatusDanger
import com.seekerguard.ui.theme.StatusSafe
import com.seekerguard.ui.theme.SurfaceDark
import com.seekerguard.ui.theme.SurfaceElevated
import com.seekerguard.ui.theme.TextMuted
import com.seekerguard.ui.theme.TextPrimary
import com.solanamobile.seekerconnect.compose.SeekerConnectButton
import java.util.Locale

private fun fmtUsd(value: Double): String {
    val absVal = kotlin.math.abs(value)
    return when {
        absVal >= 1e9 -> String.format(Locale.US, "$%.2fB", value / 1e9)
        absVal >= 1e6 -> String.format(Locale.US, "$%.2fM", value / 1e6)
        absVal >= 1e3 -> String.format(Locale.US, "$%.1fK", value / 1e3)
        absVal >= 1.0 -> String.format(Locale.US, "$%.2f", value)
        absVal >= 0.0001 -> String.format(Locale.US, "$%.5f", value)
        else -> String.format(Locale.US, "$%.2e", value)
    }
}

private fun verdictColor(v: SafetyVerdict): Color = when (v) {
    SafetyVerdict.SAFE -> StatusSafe
    SafetyVerdict.CAUTION -> StatusCaution
    SafetyVerdict.DANGER -> StatusDanger
}

@Composable
fun SeekerGuardApp(
    state: SeekerGuardUiState,
    onSelectTab: (AppTab) -> Unit,
    onRefreshFeed: () -> Unit,
    onUpdateScanInput: (String) -> Unit,
    onRequestCameraScan: () -> Unit,
    onStopCameraScan: () -> Unit,
    onQrDetected: (String) -> Unit,
    onAuditToken: (String) -> Unit,
    onSetPulseFilter: (String) -> Unit,
    onArmAlert: (PoolToken) -> Unit,
    onRemoveAlert: (String) -> Unit,
    onFireTestNotification: () -> Unit,
    onConnectWallet: () -> Unit,
    onSignAttestation: (PoolToken?) -> Unit,
    onDisconnectWallet: () -> Unit,
    onPinWidget: () -> Unit,
) {
    Scaffold(
        containerColor = BgObsidian,
        topBar = {
            SeekerTopHeader(
                state = state,
                onRefresh = onRefreshFeed,
            )
        },
        bottomBar = {
            NavigationBar(containerColor = SurfaceDark) {
                NavigationBarItem(
                    selected = state.activeTab == AppTab.SCAN,
                    onClick = { onSelectTab(AppTab.SCAN) },
                    icon = { Icon(Icons.Filled.QrCodeScanner, contentDescription = "Scan") },
                    label = { Text("QR Shield") },
                )
                NavigationBarItem(
                    selected = state.activeTab == AppTab.PULSE,
                    onClick = { onSelectTab(AppTab.PULSE) },
                    icon = { Icon(Icons.Filled.Bolt, contentDescription = "Pulse") },
                    label = { Text("Pulse & RWAs") },
                )
                NavigationBarItem(
                    selected = state.activeTab == AppTab.SEEKER,
                    onClick = { onSelectTab(AppTab.SEEKER) },
                    icon = { Icon(Icons.Filled.AccountBalanceWallet, contentDescription = "Seeker") },
                    label = { Text("Seeker Wallet") },
                )
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(BgObsidian),
        ) {
            when (state.activeTab) {
                AppTab.SCAN -> ScanShieldTab(
                    state = state,
                    onUpdateScanInput = onUpdateScanInput,
                    onRequestCameraScan = onRequestCameraScan,
                    onStopCameraScan = onStopCameraScan,
                    onQrDetected = onQrDetected,
                    onAuditToken = onAuditToken,
                    onArmAlert = onArmAlert,
                    onConnectWallet = onConnectWallet,
                    onSignAttestation = onSignAttestation,
                )
                AppTab.PULSE -> PulseAndRwaTab(
                    state = state,
                    onSetPulseFilter = onSetPulseFilter,
                    onInspectPool = { pool ->
                        onSelectTab(AppTab.SCAN)
                        onAuditToken(pool.mint)
                    },
                    onArmAlert = onArmAlert,
                    onRemoveAlert = onRemoveAlert,
                    onFireTestNotification = onFireTestNotification,
                )
                AppTab.SEEKER -> SeekerWalletTab(
                    state = state,
                    onConnectWallet = onConnectWallet,
                    onSignAttestation = { onSignAttestation(state.auditResult?.token) },
                    onDisconnectWallet = onDisconnectWallet,
                    onPinWidget = onPinWidget,
                    onFireTestNotification = onFireTestNotification,
                )
            }
        }
    }
}

@Composable
private fun SeekerTopHeader(
    state: SeekerGuardUiState,
    onRefresh: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(SurfaceDark)
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.Shield,
                    contentDescription = null,
                    tint = SolanaEmerald,
                    modifier = Modifier.size(24.dp),
                )
                Spacer(Modifier.width(8.dp))
                Column {
                    Text(
                        text = "SeekerGuard",
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                    )
                    Text(
                        text = "Pocket Solana Pre-Trade Shield · Data by CoinGecko",
                        color = TextMuted,
                        fontSize = 11.sp,
                    )
                }
            }
            IconButton(onClick = onRefresh) {
                Icon(Icons.Filled.Refresh, contentDescription = "Refresh", tint = SolanaEmerald)
            }
        }

        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StatusPill(
                label = "SOL ${fmtUsd(state.feed.solPriceUsd)}",
                accent = SolanaEmerald,
            )
            state.feed.skrReference?.let { skr ->
                StatusPill(
                    label = "SKR ${fmtUsd(skr.priceUsd)}",
                    accent = SolanaPurple,
                )
            }
            StatusPill(
                label = "${state.feed.summary.dangerBlockedCount} Traps Blocked",
                accent = StatusDanger,
            )
            if (state.address != null) {
                StatusPill(
                    label = "${state.address.take(4)}…${state.address.takeLast(4)}",
                    accent = AccentIndigo,
                )
            }
        }
    }
}

@Composable
private fun StatusPill(label: String, accent: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(SurfaceElevated)
            .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(
            text = label,
            color = accent,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun ScanShieldTab(
    state: SeekerGuardUiState,
    onUpdateScanInput: (String) -> Unit,
    onRequestCameraScan: () -> Unit,
    onStopCameraScan: () -> Unit,
    onQrDetected: (String) -> Unit,
    onAuditToken: (String) -> Unit,
    onArmAlert: (PoolToken) -> Unit,
    onConnectWallet: () -> Unit,
    onSignAttestation: (PoolToken?) -> Unit,
) {
    val spamTrap = state.feed.pools.firstOrNull { it.security.verdict == SafetyVerdict.DANGER }
    val nvdaRwa = state.feed.rwaStocks.firstOrNull { it.symbol.equals("NVDAx", ignoreCase = true) }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                shape = RoundedCornerShape(14.dp),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Scan Before You Buy",
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                    )
                    Text(
                        text = "Point your Seeker camera at any Solana token QR or Solana Pay URI, or paste a mint address for instant CoinGecko liquidity + live Solana Mainnet RPC mint/freeze authority verification.",
                        color = TextMuted,
                        fontSize = 12.sp,
                    )

                    if (state.isScanningCamera) {
                        QrCameraPreview(onQrDetected = onQrDetected)
                        OutlinedButton(
                            onClick = onStopCameraScan,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Close Camera Scanner")
                        }
                    } else {
                        Button(
                            onClick = onRequestCameraScan,
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = SolanaEmerald, contentColor = Color(0xFF03140C)),
                        ) {
                            Icon(Icons.Filled.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Open Native Camera QR Scanner", fontWeight = FontWeight.Bold)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = state.scanInput,
                            onValueChange = onUpdateScanInput,
                            placeholder = { Text("Paste mint, ticker, or solana: URI", fontSize = 12.sp) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        Button(
                            onClick = { onAuditToken(state.scanInput) },
                            enabled = !state.isAuditingToken && state.scanInput.isNotBlank(),
                        ) {
                            Text("Audit")
                        }
                    }

                    Text("Quick Judge Test Scans:", color = TextMuted, fontSize = 11.sp)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(
                            selected = false,
                            onClick = { onAuditToken("So11111111111111111111111111111111111111112") },
                            label = { Text("SOL [SAFE]", fontSize = 11.sp) },
                        )
                        FilterChip(
                            selected = false,
                            onClick = { onAuditToken(SolanaPayloadParser.SKR_CANONICAL_MINT) },
                            label = { Text("SKR (Seeker)", fontSize = 11.sp) },
                        )
                        if (nvdaRwa != null) {
                            FilterChip(
                                selected = false,
                                onClick = { onAuditToken(nvdaRwa.mint) },
                                label = { Text("NVDAx RWA", fontSize = 11.sp) },
                            )
                        }
                        if (spamTrap != null) {
                            FilterChip(
                                selected = false,
                                onClick = { onAuditToken(spamTrap.mint) },
                                label = { Text("${spamTrap.symbol} Trap [DANGER]", fontSize = 11.sp) },
                            )
                        }
                    }

                    state.auditError?.let { err ->
                        Text(text = err, color = StatusDanger, fontSize = 12.sp)
                    }
                    state.bannerFeedback?.let { msg ->
                        Text(text = msg, color = SolanaEmerald, fontSize = 12.sp)
                    }
                }
            }
        }

        state.auditResult?.let { audit ->
            item {
                AuditResultCard(
                    audit = audit,
                    walletConnected = state.address != null,
                    isLoadingWallet = state.isLoadingWallet,
                    lastSignature = state.lastSignatureBase58,
                    onConnectWallet = onConnectWallet,
                    onSignAttestation = { onSignAttestation(audit.token) },
                    onArmAlert = { onArmAlert(audit.token) },
                )
            }
        }
    }
}

@Composable
private fun AuditResultCard(
    audit: ScanAuditResult,
    walletConnected: Boolean,
    isLoadingWallet: Boolean,
    lastSignature: String?,
    onConnectWallet: () -> Unit,
    onSignAttestation: () -> Unit,
    onArmAlert: () -> Unit,
) {
    val t = audit.token
    val vColor = verdictColor(t.security.verdict)

    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceDark),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.5.dp, vColor.copy(alpha = 0.7f), RoundedCornerShape(14.dp)),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${t.symbol} · ${t.pairName}",
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${t.dex} · ${t.mint.take(6)}…${t.mint.takeLast(6)}",
                        color = TextMuted,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                    )
                }
                StatusPill(
                    label = "${t.security.verdict} · ${t.security.riskScore}/100",
                    accent = vColor,
                )
            }

            Text(
                text = audit.plainLanguageSummary,
                color = TextPrimary,
                fontSize = 13.sp,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MetricBox("Spot Price", fmtUsd(t.priceUsd), Modifier.weight(1f))
                MetricBox("Pool Reserve", fmtUsd(t.reserveUsd), Modifier.weight(1f))
                MetricBox("24h Volume", fmtUsd(t.volume24hUsd), Modifier.weight(1f))
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MetricBox(
                    "Mint Auth",
                    if (t.solanaRpc.mintAuthorityActive) "ACTIVE" else "REVOKED",
                    Modifier.weight(1f),
                    accent = if (t.solanaRpc.mintAuthorityActive) StatusCaution else StatusSafe,
                )
                MetricBox(
                    "Freeze Auth",
                    if (t.solanaRpc.freezeAuthorityActive) "ACTIVE" else "REVOKED",
                    Modifier.weight(1f),
                    accent = if (t.solanaRpc.freezeAuthorityActive) StatusDanger else StatusSafe,
                )
                MetricBox(
                    "2% Safe Cap",
                    fmtUsd(t.security.maxSafeSwapUsd.toDouble()),
                    Modifier.weight(1f),
                )
            }

            if (t.security.flags.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (flag in t.security.flags) {
                        Text(
                            text = "• RED FLAG: $flag",
                            color = StatusDanger,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                        )
                    }
                }
            }

            Text(
                text = "Verified via CoinGecko API + Solana Mainnet RPC Slot ${audit.rpcSlot} (${t.solanaRpc.tokenProgram})",
                color = TextMuted,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (!walletConnected) {
                    Button(
                        onClick = onConnectWallet,
                        enabled = !isLoadingWallet,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = SolanaPurple, contentColor = Color.White),
                    ) {
                        Text("Connect Seeker Wallet", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                } else {
                    Button(
                        onClick = onSignAttestation,
                        enabled = !isLoadingWallet,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = SolanaEmerald, contentColor = Color(0xFF03140C)),
                    ) {
                        Text("Sign Guardrail Receipt", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
                OutlinedButton(onClick = onArmAlert) {
                    Icon(Icons.Filled.NotificationsActive, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Alert +5%", fontSize = 12.sp)
                }
            }

            if (!lastSignature.isNullOrBlank()) {
                Text(
                    text = "Ed25519 Signature: ${lastSignature.take(22)}…",
                    color = SolanaEmerald,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                )
            }
        }
    }
}

@Composable
private fun MetricBox(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    accent: Color = TextPrimary,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(SurfaceElevated)
            .border(1.dp, BorderSlate, RoundedCornerShape(10.dp))
            .padding(10.dp),
    ) {
        Text(text = label, color = TextMuted, fontSize = 10.sp)
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            color = accent,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PulseAndRwaTab(
    state: SeekerGuardUiState,
    onSetPulseFilter: (String) -> Unit,
    onInspectPool: (PoolToken) -> Unit,
    onArmAlert: (PoolToken) -> Unit,
    onRemoveAlert: (String) -> Unit,
    onFireTestNotification: () -> Unit,
) {
    val filteredPools = state.feed.pools.filter { pool ->
        when (state.pulseFilter) {
            "SAFE" -> pool.security.verdict == SafetyVerdict.SAFE
            "DANGER" -> pool.security.verdict == SafetyVerdict.DANGER
            else -> true
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = SurfaceDark), shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Tokenized Stocks in Your Pocket (Solana RWAs)",
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                        )
                    }
                    Text(
                        text = "Live Solana xStocks compared against CoinGecko market reference prices & pool liquidity.",
                        color = TextMuted,
                        fontSize = 12.sp,
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        for (rwa in state.feed.rwaStocks) {
                            Column(
                                modifier = Modifier
                                    .width(152.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(SurfaceElevated)
                                    .border(1.dp, BorderSlate, RoundedCornerShape(12.dp))
                                    .clickable { onInspectPool(rwa) }
                                    .padding(12.dp),
                            ) {
                                Text(rwa.symbol, color = SolanaEmerald, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text(fmtUsd(rwa.priceUsd), color = TextPrimary, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                Text(
                                    text = "Pool ${fmtUsd(rwa.reserveUsd)}",
                                    color = TextMuted,
                                    fontSize = 11.sp,
                                )
                                Text(
                                    text = String.format(Locale.US, "%+.2f%% 24h", rwa.change24hPct),
                                    color = if (rwa.change24hPct >= 0) StatusSafe else StatusDanger,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = SurfaceDark), shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Active Price & Liquidity Alerts (${state.alerts.size})",
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                        )
                        OutlinedButton(onClick = onFireTestNotification) {
                            Text("Test Push Now", fontSize = 11.sp)
                        }
                    }
                    if (state.alerts.isEmpty()) {
                        Text(
                            text = "Tap any Alert button on a token to arm background Android WorkManager monitoring.",
                            color = TextMuted,
                            fontSize = 12.sp,
                        )
                    } else {
                        for (rule in state.alerts) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(SurfaceElevated)
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "${rule.symbol} ${if (rule.triggerAbove) ">=" else "<="} ${fmtUsd(rule.targetPriceUsd)}",
                                    color = TextPrimary,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                )
                                IconButton(onClick = { onRemoveAlert(rule.id) }) {
                                    Icon(Icons.Filled.Delete, contentDescription = "Remove", tint = TextMuted)
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = state.pulseFilter == "ALL",
                    onClick = { onSetPulseFilter("ALL") },
                    label = { Text("All (${state.feed.pools.size})") },
                )
                FilterChip(
                    selected = state.pulseFilter == "SAFE",
                    onClick = { onSetPulseFilter("SAFE") },
                    label = { Text("Safe (${state.feed.summary.safeCount})") },
                )
                FilterChip(
                    selected = state.pulseFilter == "DANGER",
                    onClick = { onSetPulseFilter("DANGER") },
                    label = { Text("Blocked Traps (${state.feed.summary.dangerBlockedCount})") },
                )
            }
        }

        items(filteredPools.take(40), key = { it.poolAddress }) { pool ->
            val vCol = verdictColor(pool.security.verdict)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(SurfaceDark)
                    .border(1.dp, BorderSlate, RoundedCornerShape(12.dp))
                    .clickable { onInspectPool(pool) }
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = pool.pairName,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${pool.dex} · Res ${fmtUsd(pool.reserveUsd)} · Vol ${fmtUsd(pool.volume24hUsd)}",
                        color = TextMuted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End) {
                    StatusPill(label = pool.security.verdict.name, accent = vCol)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = fmtUsd(pool.priceUsd),
                        color = TextPrimary,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun SeekerWalletTab(
    state: SeekerGuardUiState,
    onConnectWallet: () -> Unit,
    onSignAttestation: () -> Unit,
    onDisconnectWallet: () -> Unit,
    onPinWidget: () -> Unit,
    onFireTestNotification: () -> Unit,
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = SurfaceDark), shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Solana Mobile Seeker Connect",
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                    )
                    Text(
                        text = "Connect any Mobile Wallet Adapter / Seeker Seed Vault wallet to verify live SOL & SKR holdings, detect Seeker Genesis Token (Token-2022), and sign pre-trade guardrail attestations.",
                        color = TextMuted,
                        fontSize = 12.sp,
                    )

                    if (state.address == null) {
                        SeekerConnectButton(
                            onClick = onConnectWallet,
                            enabled = !state.isLoadingWallet,
                        )
                    } else {
                        StatusPill(
                            label = "Connected: ${state.address.take(6)}…${state.address.takeLast(6)}",
                            accent = SolanaEmerald,
                        )
                        state.portfolio?.let { pf ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                MetricBox(
                                    "Native SOL",
                                    String.format(Locale.US, "%.4f SOL", pf.solBalance),
                                    Modifier.weight(1f),
                                )
                                MetricBox(
                                    "USD Value",
                                    fmtUsd(pf.solValueUsd),
                                    Modifier.weight(1f),
                                )
                                MetricBox(
                                    "SKR Held",
                                    String.format(Locale.US, "%.1f", pf.skrBalance),
                                    Modifier.weight(1f),
                                    accent = SolanaPurple,
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(SurfaceElevated)
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Verified,
                                    contentDescription = null,
                                    tint = if (pf.hasSeekerGenesisOrSkr) SolanaEmerald else TextMuted,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (pf.hasSeekerGenesisOrSkr) {
                                        "Seeker Genesis / SKR Verified (Slot ${pf.rpcSlot})"
                                    } else {
                                        "Standard Solana Wallet (Mainnet Slot ${pf.rpcSlot})"
                                    },
                                    color = if (pf.hasSeekerGenesisOrSkr) SolanaEmerald else TextMuted,
                                    fontSize = 12.sp,
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = onSignAttestation,
                                enabled = !state.isLoadingWallet,
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = SolanaEmerald, contentColor = Color(0xFF03140C)),
                            ) {
                                Text("Sign Guardrail Message", fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = onDisconnectWallet,
                                enabled = !state.isLoadingWallet,
                            ) {
                                Text("Disconnect")
                            }
                        }
                    }

                    state.walletStatusMessage?.let { msg ->
                        Text(text = msg, color = SolanaEmerald, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                    }
                }
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = SurfaceDark), shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Widgets, contentDescription = null, tint = SolanaEmerald)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Android Home-Screen Widget & Push Alerts",
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                        )
                    }
                    Text(
                        text = "Keep live CoinGecko SOL & SKR prices plus blocked-trap telemetry right on your Seeker home screen, updated automatically by Android WorkManager.",
                        color = TextMuted,
                        fontSize = 12.sp,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = onPinWidget, modifier = Modifier.weight(1f)) {
                            Text("Pin Home Widget")
                        }
                        OutlinedButton(onClick = onFireTestNotification, modifier = Modifier.weight(1f)) {
                            Text("Test Push Alert")
                        }
                    }
                }
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = SurfaceDark), shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Zero-Key-In-APK Security Architecture", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text(
                        text = "• Feed Source: ${state.feed.sourceMode}\n" +
                            "• Attribution: ${state.feed.attribution}\n" +
                            "• Solana RPC Slot: ${state.feed.solanaRpcSlot}\n" +
                            "• CoinGecko API Key in APK: NONE (proxied via GitHub Actions backend)",
                        color = TextMuted,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                    )
                }
            }
        }
    }
}
