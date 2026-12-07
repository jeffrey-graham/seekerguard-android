package com.seekerguard.data

import com.funkatronics.encoders.Base58
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToLong

object SolanaPayloadParser {

    const val SPL_TOKEN_PROGRAM = "TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA"
    const val TOKEN_2022_PROGRAM = "TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb"
    const val SKR_CANONICAL_MINT = "SKRbvo6Gf7GondiT3BbTfuRDPqLWei4j2Qy2NPGZhW3"

    private val BASE58_REGEX = Regex("^[1-9A-HJ-NP-Za-km-z]{32,44}$")
    private val EMBEDDED_MINT_REGEX = Regex("[1-9A-HJ-NP-Za-km-z]{32,44}")

    fun isValidSolanaPubkey(candidate: String): Boolean {
        val trimmed = candidate.trim()
        if (!BASE58_REGEX.matches(trimmed)) return false
        return try {
            Base58.decode(trimmed).size == 32
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Extracts a Solana token mint or address from:
     *   - Raw Base58 pubkey
     *   - Solana Pay URI (`solana:<recipient>?spl-token=<mint>&amount=...`)
     *   - Explorer / DEX URLs (`solscan.io/token/<mint>`, `birdeye.so/token/<mint>`, `dexscreener.com/solana/<addr>`)
     */
    fun extractSolanaAddress(rawInput: String): String? {
        val text = rawInput.trim()
        if (text.isEmpty()) return null
        if (isValidSolanaPubkey(text)) return text

        if (text.startsWith("solana:", ignoreCase = true)) {
            val afterScheme = text.substringAfter(":")
            val queryPart = afterScheme.substringAfter("?", "")
            if (queryPart.isNotEmpty()) {
                for (pair in queryPart.split("&")) {
                    val key = pair.substringBefore("=").lowercase()
                    val value = pair.substringAfter("=", "")
                    if ((key == "spl-token" || key == "token" || key == "mint") && isValidSolanaPubkey(value)) {
                        return value
                    }
                }
            }
            val recipient = afterScheme.substringBefore("?").trim()
            if (isValidSolanaPubkey(recipient)) return recipient
        }

        // Scan URL segments or free text for valid 32-byte Base58 keys
        val matches = EMBEDDED_MINT_REGEX.findAll(text).map { it.value }.toList()
        return matches.firstOrNull { isValidSolanaPubkey(it) }
    }

    /**
     * Parses an 82+ byte SPL-Token or Token-2022 Mint account directly from Solana RPC base64 bytes.
     * Layout:
     *   [0..3]   u32 LE COption mintAuthority (1 = Some, 0 = None)
     *   [4..35]  32-byte mintAuthority pubkey
     *   [36..43] u64 LE supply
     *   [44]     u8 decimals
     *   [45]     u8 isInitialized
     *   [46..49] u32 LE COption freezeAuthority (1 = Some, 0 = None)
     *   [50..81] 32-byte freezeAuthority pubkey
     */
    fun parseSplMintBase64(base64Data: String, ownerProgram: String, slot: Long = 0L): SolanaRpcMintInfo {
        val raw = try {
            Base64.getDecoder().decode(base64Data)
        } catch (_: Exception) {
            return SolanaRpcMintInfo(valid = false, rpcSlot = slot)
        }
        if (raw.size < 82) return SolanaRpcMintInfo(valid = false, rpcSlot = slot)

        val bb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
        val mintOpt = bb.getInt(0)
        val mintAuth = if (mintOpt == 1) Base58.encodeToString(raw.copyOfRange(4, 36)) else null
        val supplyRaw = bb.getLong(36)
        val decimals = raw[44].toInt() and 0xFF
        val isInit = raw[45].toInt() != 0
        val freezeOpt = bb.getInt(46)
        val freezeAuth = if (freezeOpt == 1) Base58.encodeToString(raw.copyOfRange(50, 82)) else null

        val uiSupply = if (decimals <= 18 && supplyRaw >= 0L) {
            supplyRaw.toDouble() / 10.0.pow(decimals.toDouble())
        } else {
            0.0
        }

        return SolanaRpcMintInfo(
            valid = isInit,
            tokenProgram = if (ownerProgram == TOKEN_2022_PROGRAM) "Token-2022" else "SPL-Token",
            decimals = decimals,
            uiSupply = uiSupply,
            mintAuthorityActive = mintOpt == 1,
            mintAuthority = mintAuth,
            freezeAuthorityActive = freezeOpt == 1,
            freezeAuthority = freezeAuth,
            rpcSlot = slot,
        )
    }

    fun hasConfusableScript(text: String): Boolean {
        return text.any { ch ->
            val code = ch.code
            (code in 0x0370..0x058F) || (code in 0x13A0..0x13FF)
        }
    }

    /**
     * On-device deterministic safety evaluator matching our server-side PoolSentinel invariants:
     * catches Phantom CLMM Spam-TVL traps, multi-script Unicode homoglyph stablecoin spoofs,
     * unlisted active freeze/mint authorities, extreme wash anomalies, and thin liquidity.
     */
    fun evaluateTokenSafety(
        symbol: String,
        pairName: String,
        coingeckoId: String?,
        reserveUsd: Double,
        volume24hUsd: Double,
        change24hPct: Double,
        rpcInfo: SolanaRpcMintInfo,
    ): TokenSecurity {
        val hasCg = !coingeckoId.isNullOrBlank()
        val isHomoglyph = hasConfusableScript(symbol + pairName) && !hasCg
        val isPhantomTvl =
            (reserveUsd >= 50_000_000.0 && volume24hUsd < 50_000.0) ||
                (reserveUsd >= 5_000_000.0 && (volume24hUsd / maxOf(1.0, reserveUsd)) < 0.0005 && !hasCg) ||
                (reserveUsd >= 100_000_000.0 && !hasCg)
        val isExtreme = abs(change24hPct) >= 5000.0 && !hasCg

        val flags = mutableListOf<String>()
        var score = 12

        if (isHomoglyph) {
            flags.add("UNICODE_HOMOGLYPH_SPOOF")
            score += 75
        }
        if (isPhantomTvl) {
            flags.add("PHANTOM_SPAM_TVL")
            score += 65
        }
        if (isExtreme) {
            flags.add("EXTREME_PRICE_ANOMALY")
            score += 45
        }
        if (rpcInfo.freezeAuthorityActive && !hasCg) {
            flags.add("UNLISTED_FREEZE_AUTHORITY")
            score += 55
        }
        if (rpcInfo.mintAuthorityActive && !hasCg) {
            flags.add("ACTIVE_MINT_AUTHORITY")
            score += 30
        }
        if (reserveUsd < 25_000.0) {
            flags.add("THIN_LIQUIDITY")
            score += 25
        }
        if (!hasCg) score += 15
        if (volume24hUsd < 10_000.0) score += 12

        val clamped = score.coerceIn(3, 99)
        val verdict = when {
            isHomoglyph || isPhantomTvl || isExtreme || (rpcInfo.freezeAuthorityActive && !hasCg) -> SafetyVerdict.DANGER
            clamped >= 45 || (rpcInfo.mintAuthorityActive && !hasCg) -> SafetyVerdict.CAUTION
            else -> SafetyVerdict.SAFE
        }

        val maxSafeSwap = if (verdict == SafetyVerdict.DANGER) {
            0L
        } else {
            ((0.5 * reserveUsd * 0.02) / 0.98).roundToLong().coerceAtLeast(0L)
        }

        return TokenSecurity(
            verdict = verdict,
            riskScore = clamped,
            flags = flags,
            maxSafeSwapUsd = maxSafeSwap,
        )
    }
}
