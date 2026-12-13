# SignX

SignX is a multi-signature wallet for transactions on the XRP Ledger, built for Wear OS 7.0.

This was going to be just a messenger app, and decided a multi-sig was more useful.

A vault spends XRP only after the collected signer weight reaches the quorum. This watch holds one signer key. For a vault created on the watch, **Publish** writes the signer list and then disables the vault master key.

## Download

[Download SignX.apk](https://github.com/gizmoofjesus/SignX/releases/latest/download/SignX.apk) and sideload it onto a Wear OS 7.0 watch.

This is the v1.0 release build: [SignX.apk](https://github.com/gizmoofjesus/SignX/releases/download/v1.0/SignX.apk). It is signed with the debug key so it can be installed directly. It is not a Play Store signing key.

## Screens

| Screen | What it does |
| --- | --- |
| **Vaults** | Lists multi-sig accounts. **New** asks for a classic address, or `new` to create one on this watch. |
| **Vault** | Balance, quorum, and payments. **Pay** asks for a destination and an XRP amount. |
| **Signers** | Signer addresses and weights. Add or remove them, then **Publish**. |
| **Settings** | Testnet or mainnet, this watch’s signer address, and vibration. |

## How a payment is authorized

1. Create or add a vault.
2. On testnet, **Fund testnet** asks the public faucet to fund that account.
3. Add the other signer addresses and set the quorum.
4. **Publish** submits a `SignerListSet` from the vault master key, then an `AccountSet` that disables the master key. After that, the master key cannot spend.
5. **Pay** builds a payment and the watch posts a signature request. Signing and submitting require the watch PIN, password, or pattern. A swipe cannot approve the payment.
6. Other signers import a signature as `address|public key|signature`. **Export** shows this watch’s signature in that form.
7. **Submit** sends the payment only after the collected signer weight reaches the quorum.

Keys stay on the watch. The default network is testnet. A quorum of 1 with only this watch is a valid multi-sig list, but it is not shared control until you add more signers and raise the quorum before publishing.

## Build

Wear OS 7.0 (Android API 37), JDK 21.

```
.\gradlew.bat test assembleDebug
```
