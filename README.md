# SeekerGuard — Native Android Pocket Shield for Solana Mobile Seeker

Built from the official `npx solana-mobile@latest create --template kotlin-compose-minimal` template for the **CoinGecko × Superteam Long Tail — Seeker Mobile Apps Track**.

- **100% Native Android (Kotlin + Jetpack Compose + Seeker Connect `0.2.0`)** — zero wrapped web views or PWAs
- **Installable APK & Releases:** https://github.com/jeffrey-graham/seekerguard-android/releases
- **Live Zero-Key Backend CDN & Info Page:** https://jeffrey-graham.github.io/seekerguard-android/
- **Attribution:** Data by [CoinGecko](https://www.coingecko.com/en/api) & Live Solana Mainnet RPC

---

## Why It Only Makes Sense on a Phone (Seeker-Native Capabilities)

1. **CameraX + ML Kit Live QR Token Shield (`Scan` Tab):** Point your Seeker camera at any Solana token QR code, explorer link, or `solana:` Pay URI. SeekerGuard decodes the mint, cross-checks CoinGecko liquidity & market reference prices, parses the raw **82-byte SPL-Token / Token-2022 Mint account directly from Solana Mainnet RPC**, fires a tactile **haptic warning (`VibrationEffect`)** on phantom CLMM spam-TVL or multi-script Unicode homoglyph traps (e.g. `$9.84B` SPCX / `$1` vol or Armenian-Cyrillic-Cherokee `ՍЅᎠТ` fake USDT), and lets you **sign a pre-trade guardrail attestation via Seeker Connect** (`signMessages`).
2. **Tokenized Stocks (`xStocks`) & `SKR` in Your Pocket (`Pulse & RWAs` Tab):** Tracks flagship Solana Tokenized Stocks (`NVDAx`, `SPYx`, `QQQx`, `TSLAx`, `AAPLx`) and official Solana Mobile **`SKR`** (`SKRbvo6Gf7GondiT3BbTfuRDPqLWei4j2Qy2NPGZhW3`) right alongside live Solana DEX pools.
3. **Android Push Alerts (`WorkManager` + `NotificationManager`):** Arm price or liquidity-drop alerts on any token; background Android `WorkManager` monitors CoinGecko data and fires high-priority native notifications that deep-link straight into the token audit & Seeker Connect flow.
4. **Seeker Home-Screen Widget (`AppWidgetProvider`) & Genesis Verification (`Seeker` Tab):** Pin the live `SeekerGuard` widget directly onto your Seeker home screen (`SOL`, `SKR`, blocked traps, live Solana slot), connect via official `SeekerConnectButton`, check live `SOL` & `SKR` balances plus Token-2022 Seeker Genesis Token presence, and sign verifiable Base58 Ed25519 receipts.

---

## Zero-API-Key-In-APK Architecture

No CoinGecko API key is ever bundled inside the Android APK or committed to this repository (enforced automatically in GitHub Actions CI via binary `strings` & source scans):

- **Server-Side CoinGecko Analyst Backend (`backend/refresh_coingecko_feed.py` + `.github/workflows/refresh-feed.yml`):** Uses encrypted `COINGECKO_API_KEY` GitHub Actions Secrets to refresh `docs/api/market_feed.json` (served via HTTPS GitHub Pages CDN).
- **Optional Cloudflare Worker Proxy (`proxy/cloudflare-worker.js`):** Ready-to-deploy 40-line worker for custom on-demand Analyst lookups.
- **On-Device Keyless Verification:** Arbitrary QR-scanned mints use keyless Solana Mainnet RPC (`getAccountInfo`) + keyless public GeckoTerminal endpoints with instant offline seed fallback.

---

## Build & Verify Locally

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleRelease
```

## License

MIT
