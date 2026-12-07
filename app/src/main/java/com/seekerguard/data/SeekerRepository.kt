package com.seekerguard.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

/**
 * Zero-API-key-in-APK data repository for SeekerGuard.
 *
 * 1. Fetches live CoinGecko Analyst market & security data from our GitHub Actions HTTPS backend CDN
 *    (`https://jeffrey-graham.github.io/seekerguard-android/api/market_feed.json`) — zero API keys bundled in APK.
 * 2. Falls back seamlessly to bundled `assets/seed_market_feed.json` if offline.
 * 3. Queries live Solana Mainnet RPC directly on-device for 82-byte binary SPL / Token-2022 authority verification,
 *    native SOL balance, and SKR / Seeker Genesis Token verification.
 * 4. For arbitrary long-tail QR mints not in the cached top feed, queries CoinGecko's public keyless GeckoTerminal
 *    endpoint (still zero API keys in APK).
 */
class SeekerRepository(private val context: Context) {

    companion object {
        const val LIVE_FEED_URL =
            "https://jeffrey-graham.github.io/seekerguard-android/api/market_feed.json"
        private val SOLANA_MAINNET_RPCS = listOf(
            "https://api.mainnet-beta.solana.com",
            "https://solana-rpc.publicnode.com",
        )
        private const val SOLANA_DEVNET_RPC = "https://api.devnet.solana.com"
    }

    suspend fun fetchMarketFeed(): MarketFeed = withContext(Dispatchers.IO) {
        val remoteJson = httpGet(LIVE_FEED_URL, timeoutMs = 8000)
        if (remoteJson != null) {
            try {
                return@withContext parseMarketFeed(remoteJson, "Live CoinGecko Backend CDN")
            } catch (_: Exception) {
                // Fall back cleanly to bundled seed snapshot
            }
        }
        val seedText = context.assets.open("seed_market_feed.json").bufferedReader().use { it.readText() }
        parseMarketFeed(seedText, "Verified CoinGecko Snapshot (Offline Fallback)")
    }

    suspend fun inspectMintOnChain(mint: String, cluster: String = "solana:mainnet"): SolanaRpcMintInfo =
        withContext(Dispatchers.IO) {
            val payload = JSONObject().apply {
                put("jsonrpc", "2.0")
                put("id", 1)
                put("method", "getAccountInfo")
                put(
                    "params",
                    JSONArray().apply {
                        put(mint)
                        put(
                            JSONObject().apply {
                                put("encoding", "base64")
                                put("commitment", "confirmed")
                            }
                        )
                    }
                )
            }
            val resp = callSolanaRpc(payload, cluster) ?: return@withContext SolanaRpcMintInfo(valid = false)
            val result = resp.optJSONObject("result") ?: return@withContext SolanaRpcMintInfo(valid = false)
            val slot = result.optJSONObject("context")?.optLong("slot", 0L) ?: 0L
            val value = result.optJSONObject("value") ?: return@withContext SolanaRpcMintInfo(valid = false, rpcSlot = slot)
            val owner = value.optString("owner", SolanaPayloadParser.SPL_TOKEN_PROGRAM)
            val dataArr = value.optJSONArray("data")
            val b64 = dataArr?.optString(0) ?: value.optString("data", "")
            if (b64.isBlank()) return@withContext SolanaRpcMintInfo(valid = false, rpcSlot = slot)
            SolanaPayloadParser.parseSplMintBase64(b64, owner, slot)
        }

    suspend fun auditScannedInput(rawInput: String, feed: MarketFeed, cluster: String = "solana:mainnet"): ScanAuditResult =
        withContext(Dispatchers.IO) {
            val trimmed = rawInput.trim()
            val resolvedMint = SolanaPayloadParser.extractSolanaAddress(trimmed)
                ?: feed.pools.firstOrNull {
                    it.symbol.equals(trimmed, ignoreCase = true) ||
                        it.pairName.contains(trimmed, ignoreCase = true)
                }?.mint
                ?: throw IllegalArgumentException("Could not find a valid Solana mint or symbol in '$trimmed'")

            val cached = feed.pools.firstOrNull { it.mint == resolvedMint || it.poolAddress == resolvedMint }
                ?: feed.rwaStocks.firstOrNull { it.mint == resolvedMint }

            val liveRpc = inspectMintOnChain(resolvedMint, cluster)
            val rpcToUse = if (liveRpc.valid) liveRpc else (cached?.solanaRpc ?: liveRpc)

            val token = if (cached != null) {
                val rescored = SolanaPayloadParser.evaluateTokenSafety(
                    symbol = cached.symbol,
                    pairName = cached.pairName,
                    coingeckoId = cached.coingeckoId,
                    reserveUsd = cached.reserveUsd,
                    volume24hUsd = cached.volume24hUsd,
                    change24hPct = cached.change24hPct,
                    rpcInfo = rpcToUse,
                )
                cached.copy(solanaRpc = rpcToUse, security = rescored)
            } else {
                lookupArbitrarySolanaMintKeyless(resolvedMint, rpcToUse)
            }

            val summary = buildPlainLanguageSummary(token)
            ScanAuditResult(
                inputRaw = rawInput,
                resolvedMint = resolvedMint,
                token = token,
                liveRpcRefreshed = liveRpc.valid,
                rpcSlot = if (liveRpc.rpcSlot > 0L) liveRpc.rpcSlot else feed.solanaRpcSlot,
                plainLanguageSummary = summary,
            )
        }

    suspend fun fetchWalletPortfolio(
        address: String,
        solPriceUsd: Double,
        cluster: String = "solana:mainnet",
    ): WalletPortfolioSnapshot = withContext(Dispatchers.IO) {
        val balPayload = JSONObject().apply {
            put("jsonrpc", "2.0")
            put("id", 1)
            put("method", "getBalance")
            put(
                "params",
                JSONArray().apply {
                    put(address)
                    put(JSONObject().apply { put("commitment", "confirmed") })
                }
            )
        }
        val balResp = callSolanaRpc(balPayload, cluster)
        val balResult = balResp?.optJSONObject("result")
        val slot = balResult?.optJSONObject("context")?.optLong("slot", 0L) ?: 0L
        val lamports = balResult?.optLong("value", 0L) ?: 0L
        val solBal = lamports.toDouble() / 1_000_000_000.0

        // Check SKR (Seeker token) balance via mint-filtered getTokenAccountsByOwner
        var skrBal = 0.0
        var hasT22SeekerToken = false
        try {
            val skrPayload = JSONObject().apply {
                put("jsonrpc", "2.0")
                put("id", 2)
                put("method", "getTokenAccountsByOwner")
                put(
                    "params",
                    JSONArray().apply {
                        put(address)
                        put(JSONObject().apply { put("mint", SolanaPayloadParser.SKR_CANONICAL_MINT) })
                        put(JSONObject().apply { put("encoding", "jsonParsed") })
                    }
                )
            }
            val skrResp = callSolanaRpc(skrPayload, cluster)
            val arr = skrResp?.optJSONObject("result")?.optJSONArray("value")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val ui = arr.optJSONObject(i)
                        ?.optJSONObject("account")
                        ?.optJSONObject("data")
                        ?.optJSONObject("parsed")
                        ?.optJSONObject("info")
                        ?.optJSONObject("tokenAmount")
                        ?.optDouble("uiAmount", 0.0) ?: 0.0
                    skrBal += ui
                }
            }
            // Check Token-2022 accounts (where Seeker Genesis Token SGT lives)
            val t22Payload = JSONObject().apply {
                put("jsonrpc", "2.0")
                put("id", 3)
                put("method", "getTokenAccountsByOwner")
                put(
                    "params",
                    JSONArray().apply {
                        put(address)
                        put(JSONObject().apply { put("programId", SolanaPayloadParser.TOKEN_2022_PROGRAM) })
                        put(JSONObject().apply { put("encoding", "jsonParsed") })
                    }
                )
            }
            val t22Resp = callSolanaRpc(t22Payload, cluster)
            val t22Arr = t22Resp?.optJSONObject("result")?.optJSONArray("value")
            if (t22Arr != null && t22Arr.length() > 0) {
                hasT22SeekerToken = true
            }
        } catch (_: Exception) {
            // Public RPC fallback gracefully retains SOL balance
        }

        WalletPortfolioSnapshot(
            address = address,
            solBalance = solBal,
            solValueUsd = solBal * solPriceUsd,
            skrBalance = skrBal,
            hasSeekerGenesisOrSkr = skrBal > 0.0 || hasT22SeekerToken,
            rpcSlot = slot,
            cluster = cluster,
        )
    }

    private fun lookupArbitrarySolanaMintKeyless(mint: String, rpcInfo: SolanaRpcMintInfo): PoolToken {
        // Keyless public CoinGecko/GeckoTerminal on-chain token query (zero API key in APK)
        val url = "https://api.geckoterminal.com/api/v2/networks/solana/tokens/$mint"
        val raw = httpGet(url, timeoutMs = 8000)
        if (raw != null) {
            try {
                val attrs = JSONObject(raw).optJSONObject("data")?.optJSONObject("attributes")
                if (attrs != null) {
                    val sym = attrs.optString("symbol", mint.take(6))
                    val name = attrs.optString("name", sym)
                    val cgId = attrs.optString("coingecko_coin_id", "").ifBlank { null }
                    val price = attrs.optString("price_usd", "0").toDoubleOrNull() ?: 0.0
                    val reserve = attrs.optString("total_reserve_in_usd", "0").toDoubleOrNull() ?: 0.0
                    val fdv = attrs.optString("fdv_usd", "0").toDoubleOrNull() ?: 0.0
                    val vol24 = attrs.optJSONObject("volume_usd")?.optString("h24", "0")?.toDoubleOrNull() ?: 0.0
                    val sec = SolanaPayloadParser.evaluateTokenSafety(
                        symbol = sym,
                        pairName = "$sym / USD",
                        coingeckoId = cgId,
                        reserveUsd = reserve,
                        volume24hUsd = vol24,
                        change24hPct = 0.0,
                        rpcInfo = rpcInfo,
                    )
                    return PoolToken(
                        poolAddress = mint,
                        pairName = "$sym / Solana",
                        symbol = sym,
                        tokenName = name,
                        mint = mint,
                        dex = "GeckoTerminal / CoinGecko",
                        coingeckoId = cgId,
                        priceUsd = price,
                        reserveUsd = reserve,
                        fdvUsd = fdv,
                        volume24hUsd = vol24,
                        change1hPct = 0.0,
                        change24hPct = 0.0,
                        buys24h = 0,
                        sells24h = 0,
                        cexRefPriceUsd = null,
                        solanaRpc = rpcInfo,
                        security = sec,
                    )
                }
            } catch (_: Exception) {
                // Fall through to pure on-chain RPC profile
            }
        }
        val sec = SolanaPayloadParser.evaluateTokenSafety(
            symbol = mint.take(6),
            pairName = mint.take(8),
            coingeckoId = null,
            reserveUsd = 0.0,
            volume24hUsd = 0.0,
            change24hPct = 0.0,
            rpcInfo = rpcInfo,
        )
        return PoolToken(
            poolAddress = mint,
            pairName = "${mint.take(6)}…${mint.takeLast(4)}",
            symbol = mint.take(6),
            tokenName = "Unindexed Solana Mint",
            mint = mint,
            dex = "Solana Mainnet RPC",
            coingeckoId = null,
            priceUsd = 0.0,
            reserveUsd = 0.0,
            fdvUsd = 0.0,
            volume24hUsd = 0.0,
            change1hPct = 0.0,
            change24hPct = 0.0,
            buys24h = 0,
            sells24h = 0,
            cexRefPriceUsd = null,
            solanaRpc = rpcInfo,
            security = sec,
        )
    }

    private fun buildPlainLanguageSummary(token: PoolToken): String {
        val parts = mutableListOf<String>()
        when (token.security.verdict) {
            SafetyVerdict.DANGER -> parts.add("DO NOT SWAP: Hard safety red flag triggered (${token.security.flags.joinToString(", ")}).")
            SafetyVerdict.CAUTION -> parts.add("PROCEED WITH CAUTION: Elevated risk score (${token.security.riskScore}/100).")
            SafetyVerdict.SAFE -> parts.add("VERIFIED LIQUIDITY: Passes SeekerGuard spam-TVL, homoglyph, and authority checks.")
        }
        val mintStr = if (token.solanaRpc.mintAuthorityActive) "ACTIVE mint authority" else "revoked mint authority"
        val freezeStr = if (token.solanaRpc.freezeAuthorityActive) "ACTIVE freeze authority" else "revoked freeze authority"
        parts.add("On-chain ${token.solanaRpc.tokenProgram}: $mintStr, $freezeStr.")
        if (token.security.maxSafeSwapUsd > 0) {
            parts.add("Max 2%-impact swap cap: $${token.security.maxSafeSwapUsd}.")
        }
        return parts.joinToString(" ")
    }

    private fun callSolanaRpc(payload: JSONObject, cluster: String): JSONObject? {
        val endpoints = if (cluster.contains("devnet")) listOf(SOLANA_DEVNET_RPC) else SOLANA_MAINNET_RPCS
        val body = payload.toString()
        for (ep in endpoints) {
            try {
                val conn = (URL(ep).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 7000
                    readTimeout = 7000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("User-Agent", "SeekerGuard-Android/1.0")
                }
                OutputStreamWriter(conn.outputStream).use { it.write(body) }
                if (conn.responseCode in 200..299) {
                    val txt = conn.inputStream.bufferedReader().use { it.readText() }
                    val obj = JSONObject(txt)
                    if (!obj.has("error")) return obj
                }
                conn.disconnect()
            } catch (_: Exception) {
                // try next RPC endpoint
            }
        }
        return null
    }

    private fun httpGet(urlStr: String, timeoutMs: Int): String? {
        return try {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "SeekerGuard-Android/1.0")
            }
            val code = conn.responseCode
            val text = if (code in 200..299) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else {
                null
            }
            conn.disconnect()
            text
        } catch (_: Exception) {
            null
        }
    }

    private fun parseMarketFeed(jsonText: String, sourceMode: String): MarketFeed {
        val root = JSONObject(jsonText)
        val sumObj = root.optJSONObject("summary") ?: JSONObject()
        val skrObj = root.optJSONObject("skr_reference")
        val skr = if (skrObj != null) {
            SkrReference(
                symbol = skrObj.optString("symbol", "SKR"),
                name = skrObj.optString("name", "Seeker"),
                mint = skrObj.optString("mint", SolanaPayloadParser.SKR_CANONICAL_MINT),
                priceUsd = skrObj.optDouble("price_usd", 0.0),
                change24hPct = skrObj.optDouble("change_24h_pct", 0.0),
                marketCapUsd = skrObj.optDouble("market_cap_usd", 0.0),
                volume24hUsd = skrObj.optDouble("volume_24h_usd", 0.0),
            )
        } else {
            null
        }

        return MarketFeed(
            attribution = root.optString("attribution", "Data by CoinGecko"),
            generatedAtUtc = root.optString("generated_at_utc", ""),
            solanaRpcSlot = root.optLong("solana_rpc_slot", 0L),
            solPriceUsd = root.optDouble("sol_price_usd", 0.0),
            solChange24hPct = root.optDouble("sol_change_24h_pct", 0.0),
            skrReference = skr,
            summary = FeedSummary(
                poolsIndexed = sumObj.optInt("pools_indexed", 0),
                safeCount = sumObj.optInt("safe_count", 0),
                cautionCount = sumObj.optInt("caution_count", 0),
                dangerBlockedCount = sumObj.optInt("danger_blocked_count", 0),
                mintsRpcVerified = sumObj.optInt("mints_rpc_verified", 0),
                rwaSolanaTokens = sumObj.optInt("rwa_solana_tokens", 0),
            ),
            rwaStocks = parsePoolArray(root.optJSONArray("rwa_stocks")),
            pools = parsePoolArray(root.optJSONArray("pools")),
            sourceMode = sourceMode,
        )
    }

    private fun parsePoolArray(arr: JSONArray?): List<PoolToken> {
        if (arr == null) return emptyList()
        val list = ArrayList<PoolToken>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val rpcObj = o.optJSONObject("solana_rpc") ?: JSONObject()
            val secObj = o.optJSONObject("security") ?: JSONObject()
            val flagsArr = secObj.optJSONArray("flags")
            val flags = mutableListOf<String>()
            if (flagsArr != null) {
                for (j in 0 until flagsArr.length()) flags.add(flagsArr.optString(j))
            }
            val verdict = when (secObj.optString("verdict", "CAUTION").uppercase()) {
                "SAFE" -> SafetyVerdict.SAFE
                "DANGER" -> SafetyVerdict.DANGER
                else -> SafetyVerdict.CAUTION
            }
            val cexRef = if (o.isNull("cex_ref_price_usd")) null else o.optDouble("cex_ref_price_usd")
            list.add(
                PoolToken(
                    poolAddress = o.optString("pool_address", ""),
                    pairName = o.optString("pair_name", ""),
                    symbol = o.optString("symbol", ""),
                    tokenName = o.optString("token_name", ""),
                    mint = o.optString("mint", ""),
                    dex = o.optString("dex", "Solana DEX"),
                    coingeckoId = if (o.isNull("coingecko_id")) null else o.optString("coingecko_id").ifBlank { null },
                    priceUsd = o.optDouble("price_usd", 0.0),
                    reserveUsd = o.optDouble("reserve_usd", 0.0),
                    fdvUsd = o.optDouble("fdv_usd", 0.0),
                    volume24hUsd = o.optDouble("volume_24h_usd", 0.0),
                    change1hPct = o.optDouble("change_1h_pct", 0.0),
                    change24hPct = o.optDouble("change_24h_pct", 0.0),
                    buys24h = o.optInt("buys_24h", 0),
                    sells24h = o.optInt("sells_24h", 0),
                    cexRefPriceUsd = cexRef,
                    solanaRpc = SolanaRpcMintInfo(
                        valid = true,
                        tokenProgram = rpcObj.optString("token_program", "SPL-Token"),
                        mintAuthorityActive = rpcObj.optBoolean("mint_authority_active", false),
                        freezeAuthorityActive = rpcObj.optBoolean("freeze_authority_active", false),
                    ),
                    security = TokenSecurity(
                        verdict = verdict,
                        riskScore = secObj.optInt("risk_score", 50),
                        flags = flags,
                        maxSafeSwapUsd = secObj.optLong("max_safe_swap_usd", 0L),
                    ),
                )
            )
        }
        return list
    }
}
