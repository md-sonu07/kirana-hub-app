# Kirana Hub — Official Android App

![Latest Release](https://img.shields.io/github/v/release/md-sonu07/kirana-hub-app?color=0C831F&label=Latest)
![Total Downloads](https://img.shields.io/github/downloads/md-sonu07/kirana-hub-app/total?color=0C831F&label=Downloads)

Official Android app source code and signed APK releases for **Kirana Hub** — a bilingual (**Hindi / English**) neighborhood grocery storefront, POS billing, and delivery management app built with Kotlin, Jetpack Compose, and Android WebView (`com.kiranahub.app`).

- **Web App Repo:** [md-sonu07/kirana-hub](https://github.com/md-sonu07/kirana-hub)
- **Live Web App:** [kirana-hub-one.vercel.app](https://kirana-hub-one.vercel.app)

## Download

- **Direct Latest APK Download:** [kirana-hub.apk (v1.0.0)](https://github.com/md-sonu07/kirana-hub-app/releases/latest/download/kirana-hub.apk)
- **All Releases & Changelog:** [GitHub Releases](https://github.com/md-sonu07/kirana-hub-app/releases)

## App Details

| Field | Value |
| --- | --- |
| Package ID | `com.kiranahub.app` |
| Latest Version | `v1.0.0` |
| APK Size | `881 KB` |
| Minimum Android | Android 7.0+ (API 24) |
| Web App | https://kirana-hub-one.vercel.app |

## Key Features

- Bilingual **Hindi / English** grocery ordering and store management
- Built-in live camera **Barcode & QR code scanner** support
- **GPS delivery location picker** for fast address detection
- Safe **pull-to-refresh** with inner scroll / modal / POS guard (`KiranaPullGuard`)
- Direct **WhatsApp** and **UPI** payment/order deep links with safe fallback
- File upload support for admin backup import and restore
- Branded offline screen with instant **Retry** control and auto-reconnect
- **Live web updates** — storefront and admin updates appear automatically without reinstalling the APK

## How to Install

1. Tap the [Direct Latest APK Download](https://github.com/md-sonu07/kirana-hub-app/releases/latest/download/kirana-hub.apk) link on your Android phone.
2. Open the downloaded `kirana-hub.apk` file from your notifications or **Downloads** folder.
3. If Android prompts, allow **Install unknown apps** for your browser or file manager.
4. Tap **Install**, then open **Kirana Hub**.

## Build from Source

Requires **JDK 17** and **Android Studio** (or Android SDK command-line tools).

```bash
# Debug APK
./gradlew assembleDebug

# Signed Release APK (R8 minified + resource shrunk)
./gradlew assembleRelease
```

### Signing Configuration (Local Only)

Signing keys are **never** committed to this repository. Place your keystore at `app/release.jks` and configure credentials in `local.properties` or environment variables:

```properties
RELEASE_STORE_PASSWORD=your_store_password
RELEASE_KEY_ALIAS=your_key_alias
RELEASE_KEY_PASSWORD=your_key_password
```

Both `local.properties` and `*.jks` / `*.keystore` are excluded via `.gitignore`.
