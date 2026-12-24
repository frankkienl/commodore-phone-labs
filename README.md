# Commodore Phone Labs

A testing and experimentation app for the **Commodore Phone**, which runs **Sailfish OS**.

Even though this app is built using the **Android SDK**, it is specifically meant to explore and
test what the Commodore Phone is capable of.

## Download

Pre-built APK files are available in the
**[Releases](https://github.com/frankkienl/commodore-phone-labs/releases)** section of this
repository.

1. Open the [Releases](https://github.com/frankkienl/commodore-phone-labs/releases) page.
2. Download the latest `CommodorePhoneLabs-*-release.apk` asset.
3. Transfer and install the APK on your Commodore Phone (via Sailfish OS Android AppSupport).

> [!NOTE]
> New release APKs are built and published automatically from the `main` branch via GitHub Actions.

## What's Included

The app installs with two launcher icons (**Frank Labs** and **Browser**):

- **Labs Hub (`MainActivity`)**: Entry point for launching experiments and hardware/software tests
  on the device. This is where you can update the app
- **Built-in Web Browser (`BrowserActivity`)**: A lightweight WebView-based browser built with
  Jetpack Compose featuring:
  - Multiple tabs
  - Saved favorites
  - Address bar with automatic URL detection and DuckDuckGo search fallback
  - Full-screen / immersive mode toggle
- **QR code scanner**: Camera based QR-code scanner
  - Scans all kinds of QR-codes and shows the contents
  - Can open URL's in the internal or external browser
  - Keeps a history of scanned QR-codes
- **Battery Monitor**: Keep a record of the battery level
  - Can be enabled or disabled
  - Can export the data

## Building from Source

### Requirements

- Android Studio (or Android SDK command-line tools)
- Android SDK `compileSdk` 37 (`minSdk` 35, `targetSdk` 37)
- JDK 11+ (CI uses JDK 25)

### Build Commands

Clone the repository and build with the Gradle wrapper:

```bash
git clone https://github.com/frankkienl/commodore-phone-labs.git
cd commodore-phone-labs

# Build a debug APK
./gradlew :app:assembleDebug

# Run unit tests
./gradlew testDebugUnitTest
```

On Windows PowerShell:

```powershell
.\gradlew.bat :app:assembleDebug
```

The generated APK will be located under `app/build/outputs/apk/`.
