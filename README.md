# JellyAI — Jelly Sea (1)

Android prototype with a simple chat interface, light/dark theme, and a tiny local rule-based reply engine.

## Build
Open with Android Studio or run `gradle assembleDebug`. GitHub Actions builds a debug APK on push or manual dispatch. The APK is uploaded as the workflow artifact.

## Current limitations
Jelly Sea (1) is **not** a Claude-class language model and is not trained from scratch. It currently uses simple greeting/keyword rules and can display a short Wikipedia summary cached on the device. The background sync downloads knowledge; it does not train neural-network weights. A genuinely capable on-device model would require integrating a pretrained model that fits the device and its license.
