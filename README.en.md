<img src="docs/images/banner.png" alt="VidWall" width="100%">

# VidWall

**Share a video from Instagram, Threads, or X to save it, then set it as a live home screen wallpaper or a still lock screen wallpaper.**

[🇰🇷 한국어](README.md) · [📱 Google Play](https://play.google.com/store/apps/details?id=com.sovit.vidwall) (internal testing) · [⬇️ GitHub APK](../../releases) · [📄 Privacy Policy](docs/privacy.html)

![license](https://img.shields.io/badge/license-Proprietary-22d3ee) ![platform](https://img.shields.io/badge/platform-Android%2010%2B-0ea5e9) ![kotlin](https://img.shields.io/badge/Kotlin-Compose-f59e0b) ![locales](https://img.shields.io/badge/UI%20languages-77-22d3ee)

## Features

| Feature | Description |
|---|---|
| Share to save | Pick **VidWall** from the Instagram Reels / Threads / X share sheet to download and store the video. |
| Paste a link | Paste an Instagram, Threads, or X link in the app's "Save from a link" card. |
| Live home wallpaper | Button ① opens the Android live wallpaper preview. |
| Still lock/home wallpaper | Buttons ②③ save the video's first frame, center-cropped to the current screen size. |
| Bundled video | A default dragon video ships in the app so you can preview and apply immediately (free). |
| Change credits | The bundled video is free; added videos cost one credit per apply (first 3 free). |
| 77 languages | Follows the device language (English default, Korean, 75 more locales incl. RTL). |
| Any screen size | Max-width 640dp centered layout with scroll, adaptive preview height, rotation/foldable safe. |

## Payment per channel

| Flavor | Distribution | Payment | Product |
|---|---|---|---|
| `play` | Google Play | Google Play Billing 8.3 (consumable in-app product) | `vidwall_credits_1000` · ₩1,000 = 1,000 changes |
| `github` | GitHub Release APK | PayApp (card / phone / bank transfer) via a Cloudflare Worker order poll | ₩1,000 = 1,000 changes |

## Build

```bash
./gradlew :app:assemblePlayDebug --console=plain
./gradlew :app:assembleGithubDebug --console=plain
./gradlew :app:bundlePlayRelease --console=plain
./gradlew :app:assembleGithubRelease --console=plain
./gradlew :app:testPlayDebugUnitTest :app:testGithubDebugUnitTest
```

Release signing is read from an out-of-repo `keystore.properties` when present. Without it, debug builds and unsigned release builds still work.

## License

**Proprietary — All rights reserved.** The source is public for viewing and reference only. No copying, modification, distribution, sublicensing, resale, or derivative works without prior written permission. See [LICENSE](LICENSE).

## ☕ Donate (Solana)

| Coin | Address |
|---|---|
| SOL · USDC · USDT | `7ezFFRe8fvEPPFySXcgUZoh9sHWN7De7gDCEVceVgDGm` |

- This address is Solana only. Send SPL tokens only; assets sent on other networks cannot be recovered.
- Any message asking for a different address is a scam.
- The best support is buying on Google Play or paying for extra videos in the app; coins come next.
