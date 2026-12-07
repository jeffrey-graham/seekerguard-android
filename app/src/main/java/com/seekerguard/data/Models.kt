package com.seekerguard.data

enum class SafetyVerdict {
    SAFE,
    CAUTION,
    DANGER,
}

data class SolanaRpcMintInfo(
    val valid: Boolean = false,
    val tokenProgram: String = "SPL-Token",
    val decimals: Int = 0,
    val uiSupply: Double = 0.0,
    val mintAuthorityActive: Boolean = false,
    val mintAuthority: String? = null,
    val freezeAuthorityActive: Boolean = false,
    val freezeAuthority: String? = null,
    val rpcSlot: Long = 0L,
)

data class TokenSecurity(
    val verdict: SafetyVerdict,
    val riskScore: Int,
    val flags: List<String>,
    val maxSafeSwapUsd: Long,
)

data class PoolToken(
    val poolAddress: String,
    val pairName: String,
    val symbol: String,
    val tokenName: String,
    val mint: String,
    val dex: String,
    val coingeckoId: String?,
    val priceUsd: Double,
    val reserveUsd: Double,
    val fdvUsd: Double,
    val volume24hUsd: Double,
    val change1hPct: Double,
    val change24hPct: Double,
    val buys24h: Int,
    val sells24h: Int,
    val cexRefPriceUsd: Double?,
    val solanaRpc: SolanaRpcMintInfo,
    val security: TokenSecurity,
)

data class SkrReference(
    val symbol: String,
    val name: String,
    val mint: String,
    val priceUsd: Double,
    val change24hPct: Double,
    val marketCapUsd: Double,
    val volume24hUsd: Double,
)

data class FeedSummary(
    val poolsIndexed: Int = 0,
    val safeCount: Int = 0,
    val cautionCount: Int = 0,
    val dangerBlockedCount: Int = 0,
    val mintsRpcVerified: Int = 0,
    val rwaSolanaTokens: Int = 0,
)

data class MarketFeed(
    val attribution: String = "Data by CoinGecko",
    val generatedAtUtc: String = "",
    val solanaRpcSlot: Long = 0L,
    val solPriceUsd: Double = 0.0,
    val solChange24hPct: Double = 0.0,
    val skrReference: SkrReference? = null,
    val summary: FeedSummary = FeedSummary(),
    val rwaStocks: List<PoolToken> = emptyList(),
    val pools: List<PoolToken> = emptyList(),
    val sourceMode: String = "Live CoinGecko CDN",
)

data class ScanAuditResult(
    val inputRaw: String,
    val resolvedMint: String,
    val token: PoolToken,
    val liveRpcRefreshed: Boolean,
    val rpcSlot: Long,
    val plainLanguageSummary: String,
)

data class PriceAlertRule(
    val id: String,
    val mint: String,
    val symbol: String,
    val targetPriceUsd: Double,
    val triggerAbove: Boolean,
    val minReserveFloorUsd: Double = 0.0,
    val createdAtMs: Long = System.currentTimeMillis(),
)

data class WalletPortfolioSnapshot(
    val address: String,
    val solBalance: Double,
    val solValueUsd: Double,
    val skrBalance: Double,
    val hasSeekerGenesisOrSkr: Boolean,
    val rpcSlot: Long,
    val cluster: String,
)
