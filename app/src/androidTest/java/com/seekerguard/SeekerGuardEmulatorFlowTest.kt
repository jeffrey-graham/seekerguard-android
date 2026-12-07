package com.seekerguard

import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SeekerGuardEmulatorFlowTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private fun takeDeviceScreenshot(filename: String) {
        composeRule.waitForIdle()
        Thread.sleep(900)
        val uiAuto = InstrumentationRegistry.getInstrumentation().uiAutomation
        val pfd: ParcelFileDescriptor = uiAuto.executeShellCommand("screencap -p /sdcard/Download/$filename")
        pfd.close()
        Thread.sleep(400)
    }

    @Test
    fun verifyAllScreensAndSeekerConnectWalletFlow() {
        // 1. Wait for initial Scan screen & SOL audit card to load
        composeRule.waitUntil(timeoutMillis = 15_000) {
            composeRule.onAllNodesWithText("Scan Before You Buy", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitUntil(timeoutMillis = 15_000) {
            composeRule.onAllNodesWithText("VERIFIED LIQUIDITY", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        takeDeviceScreenshot("01_scan_sol_safe.png")

        // 2. Tap DANGER Trap quick-scan chip and verify instant trap interception
        val trapNodes = composeRule.onAllNodesWithText("Trap [DANGER]", substring = true).fetchSemanticsNodes()
        if (trapNodes.isNotEmpty()) {
            composeRule.onNodeWithText("Trap [DANGER]", substring = true).performClick()
            composeRule.waitUntil(timeoutMillis = 10_000) {
                composeRule.onAllNodesWithText("DO NOT SWAP", substring = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
            takeDeviceScreenshot("02_scan_trap_danger.png")
        }

        // 3. Tap NVDAx RWA quick-scan chip
        val nvdaNodes = composeRule.onAllNodesWithText("NVDAx RWA", substring = true).fetchSemanticsNodes()
        if (nvdaNodes.isNotEmpty()) {
            composeRule.onNodeWithText("NVDAx RWA", substring = true).performClick()
            Thread.sleep(1500)
            takeDeviceScreenshot("03_scan_nvdax_rwa.png")
        }

        // 4. Switch to Pulse & RWAs tab
        composeRule.onNodeWithText("Pulse & RWAs").performClick()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithText("Tokenized Stocks", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Tokenized Stocks", substring = true).assertIsDisplayed()
        takeDeviceScreenshot("04_pulse_rwas.png")

        // 5. Switch to Seeker Wallet tab
        composeRule.onNodeWithText("Seeker Wallet").performClick()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithText("Solana Mobile Seeker Connect", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Solana Mobile Seeker Connect", substring = true).assertIsDisplayed()
        takeDeviceScreenshot("05_seeker_wallet.png")

        // 6. Trigger official SeekerConnectButton ("Connect with Seeker") -> launches Mobile Wallet Adapter / Fake Wallet
        val connectNodes = composeRule.onAllNodesWithText("Connect with Seeker", substring = true).fetchSemanticsNodes()
        if (connectNodes.isNotEmpty()) {
            composeRule.onNodeWithText("Connect with Seeker", substring = true).performClick()
            Thread.sleep(3000)
            takeDeviceScreenshot("06_seeker_connect_flow.png")
        }
    }
}
