package com.seekerguard

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import com.funkatronics.encoders.Base58
import com.seekerguard.alerts.AlertNotifier
import com.seekerguard.alerts.AlertStorage
import com.seekerguard.alerts.PriceAlertWorker
import com.seekerguard.data.MarketFeed
import com.seekerguard.data.PoolToken
import com.seekerguard.data.PriceAlertRule
import com.seekerguard.data.SafetyVerdict
import com.seekerguard.data.ScanAuditResult
import com.seekerguard.data.SeekerRepository
import com.seekerguard.data.WalletPortfolioSnapshot
import com.seekerguard.widget.SeekerGuardWidgetProvider
import com.solanamobile.seekerconnect.DappIdentity
import com.solanamobile.seekerconnect.SeekerConnect
import com.solanamobile.seekerconnect.SeekerConnectConfig
import com.solanamobile.seekerconnect.SeekerConnectException
import com.solanamobile.seekerconnect.android.MwaSeekerLink
import com.solanamobile.seekerconnect.android.SharedPreferencesAuthorizationCache
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID

enum class AppTab {
    SCAN,
    PULSE,
    SEEKER,
}

data class SeekerGuardUiState(
    val activeTab: AppTab = AppTab.SCAN,
    val address: String? = null,
    val cluster: String = "solana:mainnet",
    val isLoadingWallet: Boolean = false,
    val walletStatusMessage: String? = null,
    val lastSignatureBase58: String? = null,
    val portfolio: WalletPortfolioSnapshot? = null,
    val feed: MarketFeed = MarketFeed(),
    val isLoadingFeed: Boolean = true,
    val scanInput: String = "",
    val isScanningCamera: Boolean = false,
    val isAuditingToken: Boolean = false,
    val auditResult: ScanAuditResult? = null,
    val auditError: String? = null,
    val pulseFilter: String = "ALL",
    val alerts: List<PriceAlertRule> = emptyList(),
    val bannerFeedback: String? = null,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    val dialogs = SeekerConnectDialogState()

    private val repo = SeekerRepository(application)
    private val alertStorage = AlertStorage(application)

    private val seekerConnect = SeekerConnect(
        SeekerConnectConfig(
            identity = DappIdentity(
                name = "SeekerGuard",
                uri = "https://jeffrey-graham.github.io/seekerguard-android",
                icon = "favicon.ico",
            ),
            chain = "solana:mainnet",
        ),
        MwaSeekerLink(application),
        SharedPreferencesAuthorizationCache(application),
        dialogs,
    )

    private val _uiState = MutableStateFlow(SeekerGuardUiState(alerts = alertStorage.loadAlerts()))
    val uiState: StateFlow<SeekerGuardUiState> = _uiState.asStateFlow()

    init {
        AlertNotifier.ensureChannel(application)
        PriceAlertWorker.schedule(application)

        seekerConnect.authorization
            .onEach { authorization ->
                val addr = authorization?.accounts?.firstOrNull()?.address
                _uiState.update { it.copy(address = addr) }
                if (addr != null) {
                    refreshPortfolio(addr)
                } else {
                    _uiState.update { it.copy(portfolio = null) }
                }
            }
            .launchIn(viewModelScope)

        viewModelScope.launch { seekerConnect.restore() }
        refreshMarketFeed()
    }

    fun selectTab(tab: AppTab) {
        _uiState.update { it.copy(activeTab = tab, isScanningCamera = false) }
    }

    fun updateScanInput(value: String) {
        _uiState.update { it.copy(scanInput = value, auditError = null) }
    }

    fun setCameraActive(active: Boolean) {
        _uiState.update { it.copy(isScanningCamera = active) }
    }

    fun setPulseFilter(filter: String) {
        _uiState.update { it.copy(pulseFilter = filter) }
    }

    fun refreshMarketFeed() = viewModelScope.launch {
        _uiState.update { it.copy(isLoadingFeed = true) }
        val feed = repo.fetchMarketFeed()
        alertStorage.cacheWidgetTelemetry(feed)
        SeekerGuardWidgetProvider.refreshAllWidgets(getApplication())

        val currentAudit = _uiState.value.auditResult
        _uiState.update {
            it.copy(
                feed = feed,
                isLoadingFeed = false,
            )
        }
        // Auto-load SOL on first launch so the Scan screen immediately showcases grounded live telemetry
        if (currentAudit == null && feed.pools.isNotEmpty()) {
            val solPool = feed.pools.firstOrNull { it.symbol.equals("SOL", ignoreCase = true) } ?: feed.pools.first()
            auditToken(solPool.mint, triggerHaptic = false)
        }
        _uiState.value.address?.let { refreshPortfolio(it) }
    }

    fun auditToken(rawInput: String, triggerHaptic: Boolean = true) = viewModelScope.launch {
        val query = rawInput.trim()
        if (query.isEmpty()) return@launch
        _uiState.update {
            it.copy(
                scanInput = query,
                isScanningCamera = false,
                isAuditingToken = true,
                auditError = null,
            )
        }
        try {
            val result = repo.auditScannedInput(query, _uiState.value.feed, _uiState.value.cluster)
            if (triggerHaptic) {
                AlertNotifier.triggerHaptic(
                    getApplication(),
                    isDanger = result.token.security.verdict == SafetyVerdict.DANGER,
                )
            }
            _uiState.update {
                it.copy(
                    isAuditingToken = false,
                    auditResult = result,
                    auditError = null,
                )
            }
        } catch (e: Exception) {
            _uiState.update {
                it.copy(
                    isAuditingToken = false,
                    auditError = e.message ?: "Unable to audit Solana address",
                )
            }
        }
    }

    fun armPriceAlert(token: PoolToken, pctMove: Double = 5.0, triggerAbove: Boolean = true) {
        val factor = if (triggerAbove) (1.0 + pctMove / 100.0) else (1.0 - pctMove / 100.0)
        val target = token.priceUsd * factor
        val rule = PriceAlertRule(
            id = UUID.randomUUID().toString(),
            mint = token.mint,
            symbol = token.symbol,
            targetPriceUsd = target,
            triggerAbove = triggerAbove,
            minReserveFloorUsd = token.reserveUsd * 0.5,
        )
        val next = alertStorage.addAlert(rule)
        val dir = if (triggerAbove) ">=" else "<="
        _uiState.update {
            it.copy(
                alerts = next,
                bannerFeedback = "Armed alert: ${token.symbol} $dir $${String.format(Locale.US, "%.4f", target)} (WorkManager active)",
            )
        }
    }

    fun removeAlert(id: String) {
        _uiState.update { it.copy(alerts = alertStorage.removeAlert(id)) }
    }

    fun fireTestNotification() {
        val token = _uiState.value.auditResult?.token ?: _uiState.value.feed.pools.firstOrNull()
        val sym = token?.symbol ?: "SOL"
        val px = token?.priceUsd ?: _uiState.value.feed.solPriceUsd
        val ok = AlertNotifier.postAlertNotification(
            context = getApplication(),
            notificationId = 4999,
            title = "SeekerGuard Alert: $sym $${String.format(Locale.US, "%.2f", px)}",
            body = "Verdict: ${token?.security?.verdict ?: SafetyVerdict.SAFE} · Tap to open instant QR audit & Seeker Connect signing (Data by CoinGecko).",
            mint = token?.mint,
        )
        AlertNotifier.triggerHaptic(getApplication(), isDanger = false)
        _uiState.update {
            it.copy(
                bannerFeedback = if (ok) {
                    "Native Android notification dispatched for $sym — check status bar!"
                } else {
                    "Enable notification permission to receive live SeekerGuard alerts."
                },
            )
        }
    }

    fun connect(host: ComponentActivity) = host.lifecycleScope.launch {
        performWalletAction {
            seekerConnect.connect(host)
            "Wallet connected via Seeker Connect"
        }
    }

    fun signAuditAttestation(host: ComponentActivity, token: PoolToken? = null) = host.lifecycleScope.launch {
        performWalletAction {
            val address = checkNotNull(_uiState.value.address) { "Connect a wallet via Seeker Connect first." }
            val t = token ?: _uiState.value.auditResult?.token
            val payload = if (t != null) {
                "SeekerGuard|v1|verdict=${t.security.verdict}|risk=${t.security.riskScore}|sym=${t.symbol}|mint=${t.mint}|px=${t.priceUsd}|cap=${t.security.maxSafeSwapUsd}|slot=${_uiState.value.feed.solanaRpcSlot}|cg=coingecko"
            } else {
                "SeekerGuard|v1|wallet_check|addr=$address|slot=${_uiState.value.feed.solanaRpcSlot}"
            }
            val sigBytes = seekerConnect.signMessages(host, listOf(address), listOf(payload.encodeToByteArray())).single()
            val sigB58 = Base58.encodeToString(sigBytes)
            _uiState.update { it.copy(lastSignatureBase58 = sigB58) }
            "Signed Ed25519 guardrail receipt: ${sigB58.take(12)}…${sigB58.takeLast(8)}"
        }
    }

    fun disconnect() = viewModelScope.launch {
        performWalletAction {
            seekerConnect.disconnect()
            _uiState.update { it.copy(lastSignatureBase58 = null, portfolio = null) }
            "Wallet disconnected"
        }
    }

    private fun refreshPortfolio(address: String) = viewModelScope.launch {
        val snap = repo.fetchWalletPortfolio(
            address = address,
            solPriceUsd = _uiState.value.feed.solPriceUsd.takeIf { it > 0 } ?: 60.0,
            cluster = _uiState.value.cluster,
        )
        _uiState.update { it.copy(portfolio = snap) }
    }

    private suspend fun performWalletAction(action: suspend () -> String?) {
        _uiState.update { it.copy(isLoadingWallet = true, walletStatusMessage = null) }
        try {
            val msg = action()
            _uiState.update { it.copy(walletStatusMessage = msg, bannerFeedback = msg) }
        } catch (e: SeekerConnectException) {
            _uiState.update { it.copy(walletStatusMessage = "Seeker Connect: ${e.code}") }
        } catch (e: Exception) {
            _uiState.update { it.copy(walletStatusMessage = e.message ?: "Wallet action failed") }
        } finally {
            _uiState.update { it.copy(isLoadingWallet = false) }
        }
    }
}
