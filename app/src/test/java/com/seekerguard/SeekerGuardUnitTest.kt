package com.seekerguard

import com.funkatronics.encoders.Base58
import com.seekerguard.data.SafetyVerdict
import com.seekerguard.data.SolanaPayloadParser
import com.seekerguard.data.SolanaRpcMintInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64

class SeekerGuardUnitTest {

    @Test
    fun extractsSolanaMintFromRawKeySolanaPayUriAndExplorerUrl() {
        val skr = SolanaPayloadParser.SKR_CANONICAL_MINT
        val usdc = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v"
        val recipient = "5tzFkiKscXHK5ZXCGbXZxdw7gTjjD1mBwuoFbhUvuAi9"

        assertEquals(skr, SolanaPayloadParser.extractSolanaAddress(skr))
        assertEquals(
            usdc,
            SolanaPayloadParser.extractSolanaAddress("solana:$recipient?amount=10&spl-token=$usdc"),
        )
        assertEquals(
            skr,
            SolanaPayloadParser.extractSolanaAddress("https://solscan.io/token/$skr"),
        )
        assertEquals(null, SolanaPayloadParser.extractSolanaAddress("not-a-solana-address"))
    }

    @Test
    fun parses82ByteBinarySplAndToken2022MintAccountsAccurately() {
        val authPubkey = "5tzFkiKscXHK5ZXCGbXZxdw7gTjjD1mBwuoFbhUvuAi9"
        val buf = ByteArray(100)
        val bb = ByteBuffer.wrap(buf).order(ByteOrder.LITTLE_ENDIAN)
        bb.putInt(0, 1) // active mintAuthority
        Base58.decode(authPubkey).copyInto(buf, destinationOffset = 4)
        bb.putLong(36, 5_000_000_000L) // 5,000 tokens with 6 decimals
        buf[44] = 6
        buf[45] = 1 // initialized
        bb.putInt(46, 0) // revoked freezeAuthority

        val b64 = Base64.getEncoder().encodeToString(buf)
        val parsed = SolanaPayloadParser.parseSplMintBase64(b64, SolanaPayloadParser.TOKEN_2022_PROGRAM, 478622906L)

        assertTrue(parsed.valid)
        assertEquals("Token-2022", parsed.tokenProgram)
        assertTrue(parsed.mintAuthorityActive)
        assertEquals(authPubkey, parsed.mintAuthority)
        assertFalse(parsed.freezeAuthorityActive)
        assertEquals(5000.0, parsed.uiSupply, 0.001)
    }

    @Test
    fun blocksPhantomClmmSpamTvlAndUnicodeHomoglyphPhishingTraps() {
        val revokedRpc = SolanaRpcMintInfo(valid = true, mintAuthorityActive = false, freezeAuthorityActive = false)

        // 1. $9.84B phantom CLMM trap on $1 volume
        val spamSec = SolanaPayloadParser.evaluateTokenSafety(
            symbol = "SPCX",
            pairName = "SPCX / USDC",
            coingeckoId = null,
            reserveUsd = 9_844_218_059.0,
            volume24hUsd = 1.0,
            change24hPct = 0.0,
            rpcInfo = revokedRpc,
        )
        assertEquals(SafetyVerdict.DANGER, spamSec.verdict)
        assertEquals(0L, spamSec.maxSafeSwapUsd)
        assertTrue(spamSec.flags.contains("PHANTOM_SPAM_TVL"))

        // 2. Real Armenian/Cyrillic/Cherokee multi-script USDT homoglyph trap
        val homoglyphSec = SolanaPayloadParser.evaluateTokenSafety(
            symbol = "\u054d\u0405\u13a0\u0422",
            pairName = "\u054d\u0405\u13a0\u0422 / \u054d\u0405\u13a0\u0422",
            coingeckoId = null,
            reserveUsd = 1_238_655_099.0,
            volume24hUsd = 97_738_182.0,
            change24hPct = 82202978063.3,
            rpcInfo = revokedRpc,
        )
        assertEquals(SafetyVerdict.DANGER, homoglyphSec.verdict)
        assertTrue(homoglyphSec.flags.contains("UNICODE_HOMOGLYPH_SPOOF"))
        assertTrue(homoglyphSec.flags.contains("EXTREME_PRICE_ANOMALY"))

        // 3. Legitimate SOL / USDC pool passes SAFE
        val safeSec = SolanaPayloadParser.evaluateTokenSafety(
            symbol = "SOL",
            pairName = "SOL / USDC",
            coingeckoId = "wrapped-solana",
            reserveUsd = 14_450_000.0,
            volume24hUsd = 73_250_000.0,
            change24hPct = 1.1,
            rpcInfo = revokedRpc,
        )
        assertEquals(SafetyVerdict.SAFE, safeSec.verdict)
        assertTrue(safeSec.maxSafeSwapUsd > 100_000L)
    }
}
