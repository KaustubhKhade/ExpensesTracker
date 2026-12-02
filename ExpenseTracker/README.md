# Expense Tracker (Android) — 100% free, offline

No server, no API keys, no ads, no subscriptions. Data stays on the phone.
Voice = Android's built-in speech recognizer. AI Advisor = on-device rules.

## Get the APK (free, pick one)
A) Android Studio (free): File > Open this folder > wait for sync > Build > Build APK(s).
   APK: app/build/outputs/apk/debug/app-debug.apk -> copy to phone and install (allow "unknown sources").
B) No PC setup: create a free GitHub repo, upload this folder, open Actions > "Build APK" > Run workflow,
   download the "ExpenseTracker-apk" artifact.

## Voice examples
"Spent 250 on lunch" | "Salary received 50000" | "Spent 80 on tea yesterday"
"Set budget 40000" | "Open advisor" | "Open tips" | "Go home"

## Notes
- Debug APK is installable directly. For Play Store you need a signed release build.
- Portrait-only; launcher icon at app/src/main/res/drawable/ic_launcher.xml.
