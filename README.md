# SigChat

Wear OS 7 messenger for a round watch, including Samsung Galaxy Watch with One UI 9.

**Nearby chat works only with BitChat technology over Bluetooth.** It does not use Signal, the internet, or a paired phone.

## Download

[Download SigChat.apk](https://github.com/gizmoofjesus/SigChat/releases/latest/download/SigChat.apk) and sideload it onto a Wear OS 7 watch.

This file is the v1.0 release build: [SigChat.apk](https://github.com/gizmoofjesus/SigChat/releases/download/v1.0/SigChat.apk). It is signed with the debug key so it can be installed directly. It is not a Play Store signing key.

## What actually sends

| Conversation | Where it goes |
| --- | --- |
| **Nearby** | Public BitChat mesh messages on Bluetooth Low Energy. Nearby BitChat apps can read them. |
| **Every other chat** | Stays on this watch. Nothing is transmitted. |

SigChat does not sign in to Signal and cannot reach Signal users. Private BitChat direct messages (the Noise handshake) are not implemented, so those messages are not shown and are not sent.

## Nearby Bluetooth

1. Turn Bluetooth on.
2. Open **Settings** and tap **Bluetooth**. Allow scan, connect, and advertise.
3. Open **Nearby** and send.

The watch advertises the BitChat service, announces about every 15 seconds, and keeps at most three Bluetooth links. A peer drops off the count after about a minute of silence.

Messages in Nearby are signed public mesh messages. Anyone in Bluetooth range running BitChat (or this app) on the public channel can read them.

## Build

Wear OS 7 (Android API 37), JDK 21.

```
.\gradlew.bat test assembleDebug
```

The debug APK is `app\build\outputs\apk\debug\app-debug.apk`.
