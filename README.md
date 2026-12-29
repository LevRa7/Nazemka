# Nazemka - Android NFC Transit Card Reader (2023)

Native Android utility built in 2023 for reading, parsing, and verifying balance and trip data on St. Petersburg **Podorozhnik** (MIFARE Classic) contactless transit cards via Android NFC.

## Overview

Nazemka communicates directly with MIFARE Classic transit cards over Android NFC hardware, decodes raw sector/block dumps (`PlaintainDump.kt`, `GenBalance.kt`, `GenAppData.kt`), and presents card balance, registration, and ticket state through a native Android UI combined with interactive station/ticket views.

## Tech Stack

- **Language:** Kotlin (Android JVM)
- **Platform:** Android SDK (`minSdk 24`, `targetSdk 35`), Gradle Kotlin DSL (`build.gradle.kts`)
- **Hardware / Protocol:** Android NFC API (`android.nfc`), MIFARE Classic raw sector dump parsing
- **UI & Serialization:** ViewBinding, Material Components, ConstraintLayout, Kotlinx Serialization, Gson, HTML/CSS/JavaScript embedded assets

## Project Structure

- `app/src/main/java/com/example/nazemka_withzero/` - Core Kotlin activities, NFC card dump parser (`PlaintainDump.kt`), balance/data decoders (`GenBalance.kt`, `GenAppData.kt`, `GenValue.kt`), and utilities
- `app/src/main/assets/` - Interactive transit station and ticket assets (`stations.js`, `script.js`, `index.html`, `style.css`)
- `app/src/main/res/` - Android layouts, custom drawables, and animated status indicators

## Build

```bash
./gradlew assembleDebug
```
