# Curtain Tetris

Tetris for the Symphony Curtain Light (20x20 Bluetooth LED curtain). The BLE protocol was
reverse engineered from an HCI snoop log of the original app. Pure Java, no libraries.

## Build
- Android Studio: File > Open this folder > Run. Or:
- Terminal (JDK 17 + Android SDK 34): `./gradlew assembleDebug`
  APK: `app/build/outputs/apk/debug/app-debug.apk`
- GitHub: push this folder to a repo, the "Build APK" action builds it, download the artifact.

## Use
1. Close the original curtain app (only one BLE client can connect).
2. Scan -> pick the curtain (look for the device with the strongest signal) -> wait for "Ready".
3. "Corners test": expected red = top-left, green = top-right, blue = bottom-left, white = bottom-right.
   If they are elsewhere, tick Swap axes / Mirror X / Mirror Y until it matches.
4. New game. Buttons: left, rotate, right, soft drop, hard drop. Hold left/right/down to repeat.

## Layout on the curtain
Every game cell is 2x2 curtain pixels, the field is 10x10 cells and fills the whole 20x20 curtain.
The next piece and the score are shown on the phone only.

## Protocol notes (see Protocol.java)
GATT service FFFF, write char FF01 (write without response), notify FF02.
Paint command: `0a e2 06 H/2 S V mask[50]`, pixel index = column*20+row, MSB first.
Erase is assumed to be V=0 (not yet verified on hardware).
