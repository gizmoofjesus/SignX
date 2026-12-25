# SignX

SignX is a multi-signature wallet for transactions on the XRP Ledger, built for Wear OS 7.0.
*This is vibe coded with AI and adding things a little at a time*
This was going to be just a messenger app, and decided a multi-sig was more useful.

A vault spends XRP only after the collected signer weight reaches the quorum. This watch holds one signer key. For a vault created on the watch, **Publish** writes the signer list and then disables the vault master key.

Opening the app shows **SignX** for one second on the icon’s dark background, with the powder-blue ring and squares and white lettering.

## Download

[Download SignX.apk](https://github.com/gizmoofjesus/SignX/releases/latest/download/SignX.apk) and sideload it onto a Wear OS 7.0 watch.

This is the v1.0 release build: [SignX.apk](https://github.com/gizmoofjesus/SignX/releases/download/v1.0/SignX.apk). The matching source is [SignX-v1.0-source.zip](https://github.com/gizmoofjesus/SignX/releases/download/v1.0/SignX-v1.0-source.zip). The current source is also on [main](https://github.com/gizmoofjesus/SignX).

The v1.1 test build is [SignX.apk](https://github.com/gizmoofjesus/SignX/releases/download/v1.1-test/SignX.apk), with source [SignX-v1.1-test-source.zip](https://github.com/gizmoofjesus/SignX/releases/download/v1.1-test/SignX-v1.1-test-source.zip).

The APK is signed with the debug key so it can be installed directly. It is not a Play Store signing key.

## Screens

| Screen | What it does |
| --- | --- |
| **SignX** | First page. **Vaults**, **This watch**, **Viewer**, and **Address Book**. **This watch** shows a QR code of this watch’s address. The address follows the bottom of the round screen so the first and last characters stay visible. |
| **Vaults** | Lists accounts. **Settings** is at the top. **Sync** checks XRPSCAN, then Bithomp, then the ledger for payments that still need this watch’s signature. |
| **Vault** | Balance, quorum, and payments. **Pay** starts a payment. If this watch created the vault, **Private key** can show that master key after the watch lock and the continue prompt. A vault that uses your own key spends with that key, and **Publish** stays hidden. |
| **Pay** | Destination, then Destination Tag / Memo, then the amount, then Confirm, then Sign. |
| **Address Book** | Saves a nickname, classic address, and destination tag. Viewer and Pay can choose a saved address. |
| **Signers** | Signer addresses and weights. Add or remove them, then **Publish**. |
| **History** | Recent transactions for this watch’s address. Swipe right and tap **View** to open XRPSCAN or ExploreXRPL in the watch browser. Swipe left and tap **Hide**. **Unhide** brings the hidden transactions back. |
| **Viewer** | Type a classic address or account public key, or choose **Address Book**, and look at that wallet without its secret. A secret is refused and is not stored. The balance shows spendable XRP on the left and the reserve, marked XRP, on the right. **Viewed Wallets** keeps the last five addresses. **Remove** asks **Change address?** before clearing the viewer. Swipe to view or hide, the same as History. **Refresh** fills hidden rows with older transactions. |
| **Settings** | Testnet or mainnet. **Connection** is Auto, Wi-Fi, Cellular, or Phone. **History** opens this watch’s transactions. **Private key** and **Use my key** both wait for the watch lock. Vibration can be turned off. |

## Pay

1. **Pay** asks for the destination. Type it, write it over NFC, or choose **Address Book**.
2. **Destination Tag / Memo** can be a tag number or a memo. If the field is empty, **N/A** continues with no tag and shows **Used for Exchanges or a DEX** in yellow.
3. The amount page shows the vault address, the available XRP, and a keypad. The checkmark continues. An amount above the spendable XRP shows **Increase Spend Amount**.
4. **Confirm** shows the XRP amount and the address it is going to. Nothing is signed yet.
5. **Sign** waits for the watch PIN, password, or pattern. A swipe cannot approve the payment.
6. After the ledger accepts and processes the payment, **Done** returns to **Vaults**.

## How a payment is authorized

1. **Sync** looks for sign requests on XRPSCAN, then Bithomp, then the ledger, and adds a vault when one of those reports an account this watch signs for.
2. On testnet, **Fund testnet** asks the public faucet to fund that account.
3. Add the other signer addresses and set the quorum.
4. **Publish** submits a `SignerListSet` from the vault master key, then an `AccountSet` that disables the master key. After that, the master key cannot spend.
5. **Pay** builds a payment and the watch posts a signature request. Signing and submitting require the watch PIN, password, or pattern. A swipe cannot approve the payment.
6. Other signers import a signature as `address|public key|signature`. **Export** shows this watch’s signature in that form.
7. **Submit** sends the payment only after the collected signer weight reaches the quorum. The watch shows **Sent** only after the ledger validates the payment.

**This watch** shows a QR code so another device can scan the address instead of typing it.

## Private key

**Private key** waits for the watch lock, then asks: **This holds Your Key to your XRP wallet, allowing this to be viewed by someone could allow funds to be lost, do you want to continue?** The green check opens the key. The red X returns to the SignX page. **Hide** is at the bottom of the key page.

Keys stay on the watch. The default network is testnet. A quorum of 1 with only this watch is a valid multi-sig list, but it is not shared control until you add more signers and raise the quorum before publishing.

## Your own key

**Use my key** asks for the watch lock, then a family seed. The seed starts with `s`. That account replaces the generated watch key and is added as a vault that pays with its own key. The seed is not written into the wallet list.

## Address Book

**Add** asks for a nickname, a classic address, and a destination tag, then **Save**. Choosing a saved address in Viewer opens that wallet. Choosing one in Pay fills the destination and the saved tag, then continues to the tag page.

## NFC

Viewer, Pay destination, and Use my key can take a value written from a phone while that NFC screen is open. On the phone, open an NFC tag app, write a text record, and hold the phone on the watch. The first time NFC is used for Use my key, the watch shows **Your Keys, Your Crypto** in yellow.

If the watch asks which NFC service to use, turn on SignX under Settings, Connections, NFC and contactless payments, Other NFC services.

## History and Viewer

History reads this watch’s recent transactions from the XRPLWin ledger node. Viewer reads any classic address the same way, and reads the balance and reserve from the ledger. The reserve is the amount the ledger requires the account to keep. Spendable XRP is the balance minus that reserve.

**View** opens [XRPSCAN](https://xrpscan.com) at the transaction, or [ExploreXRPL](https://explorexrpl.com) on its transaction page with the hash in the link. **Viewed Wallets** lists up to five addresses, newest first, without duplicates.

Hiding a transaction leaves a gap. **Refresh** asks for that many older transactions and fills the list back to 25 rows. If every row is hidden, refresh loads a full page of older transactions.

## Connection

**Auto** uses whichever of Wi-Fi, cellular, or the paired phone is already connected. **Wi-Fi** and **Cellular** stay on the watch. **Phone** uses the paired phone over Bluetooth.

## Build

Wear OS 7.0 (Android API 37), JDK 21.

```
.\gradlew.bat test assembleDebug
```
