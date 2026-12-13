# SignX

Wear OS 7 messenger for a round wa tch, including Samsung Galaxy Watch with One  UI 9.

**Nearby chat works only with BitChat  technology over Bluetooth.** It does not use  Signal, the internet, or a paired phone.

##  Download

[Download SignX.apk](https://gith ub.com/gizmoofjesus/SignX/releases/latest/d ownload/SignX.apk) and sideload it onto a W ear OS 7 watch.

This file is the v1.0 releas e build: [SignX.apk](https://github.com/giz moofjesus/SignX/releases/download/v1.0/SigC hat.apk). It is signed with the debug key so  it can be installed directly. It is not a Pla y Store signing key.

## What actually sends
 
| Conversation | Where it goes |
| --- | ---  |
| **Nearby** | Public BitChat mesh message s on Bluetooth Low Energy. Nearby BitChat app s can read them. |
| **Every other chat** | S tays on this watch. Nothing is transmitted. | 

SignX does not sign in to Signal and cann ot reach Signal users. Private BitChat direct  messages (the Noise handshake) are not imple mented, so those messages are not shown and a re not sent.

## Nearby Bluetooth

1. Turn Bl uetooth on.
2. Open **Settings** and tap **Bl uetooth**. Allow scan, connect, and advertise .
3. Open **Nearby** and send.

The watch adv ertises the BitChat service, announces about  every 15 seconds, and keeps at most three Blu etooth links. A peer drops off the count afte r about a minute of silence.

Messages in Nea rby are signed public mesh messages. Anyone i n Bluetooth range running BitChat (or this ap p) on the public channel can read them.

## B uild

Wear OS 7 (Android API 37), JDK 21.

`` `
.\gradlew.bat test assembleDebug
```

The d ebug APK is `app\build\outputs\apk\debug\app- debug.apk`.
 