package com.gizmo.signx.xrpl

import com.gizmo.signx.data.StoredSignature
import com.google.common.primitives.UnsignedInteger
import org.xrpl.xrpl4j.crypto.keys.PublicKey
import org.xrpl.xrpl4j.crypto.keys.Seed
import org.xrpl.xrpl4j.crypto.signing.MultiSignedTransaction
import org.xrpl.xrpl4j.crypto.signing.Signature
import org.xrpl.xrpl4j.crypto.signing.SingleSignedTransaction
import org.xrpl.xrpl4j.crypto.signing.bc.BcSignatureService
import org.xrpl.xrpl4j.model.transactions.AccountSet
import org.xrpl.xrpl4j.model.transactions.Address
import org.xrpl.xrpl4j.model.transactions.Memo
import org.xrpl.xrpl4j.model.transactions.MemoWrapper
import org.xrpl.xrpl4j.model.transactions.Payment
import org.xrpl.xrpl4j.model.transactions.Signer
import org.xrpl.xrpl4j.model.transactions.SignerListSet
import org.xrpl.xrpl4j.model.ledger.SignerEntry
import org.xrpl.xrpl4j.model.ledger.SignerEntryWrapper
import org.xrpl.xrpl4j.model.transactions.XrpCurrencyAmount

class MultisigEngine {
    private val signatures = BcSignatureService()

    fun addressOf(seed: Seed): String = seed.deriveKeyPair().publicKey().deriveAddress().value()

    fun payment(
        account: String,
        destination: String,
        amountDrops: Long,
        feeDrops: Long,
        sequence: Long,
        destinationTag: Long? = null,
        memo: String = "",
    ): Payment {
        val builder = Payment.builder()
            .account(Address.of(account))
            .destination(Address.of(destination))
            .amount(XrpCurrencyAmount.ofDrops(amountDrops))
            .fee(XrpCurrencyAmount.ofDrops(feeDrops))
            .sequence(UnsignedInteger.valueOf(sequence))
        if (destinationTag != null) {
            builder.destinationTag(UnsignedInteger.valueOf(destinationTag))
        }
        if (memo.isNotBlank()) {
            builder.addMemos(
                MemoWrapper.builder()
                    .memo(Memo.withPlaintext(memo).build())
                    .build(),
            )
        }
        return builder.build()
    }

    fun signerList(
        account: String,
        feeDrops: Long,
        sequence: Long,
        quorum: Int,
        signers: List<Pair<String, Int>>,
        master: Seed,
    ): SingleSignedTransaction<SignerListSet> {
        val entries = signers.map { (address, weight) ->
            SignerEntryWrapper.of(
                SignerEntry.builder()
                    .account(Address.of(address))
                    .signerWeight(UnsignedInteger.valueOf(weight.toLong()))
                    .build(),
            )
        }
        val transaction = SignerListSet.builder()
            .account(Address.of(account))
            .fee(XrpCurrencyAmount.ofDrops(feeDrops))
            .sequence(UnsignedInteger.valueOf(sequence))
            .signerQuorum(UnsignedInteger.valueOf(quorum.toLong()))
            .signerEntries(entries)
            .signingPublicKey(master.deriveKeyPair().publicKey())
            .build()
        return signatures.sign(master.deriveKeyPair().privateKey(), transaction)
    }

    fun disableMaster(
        account: String,
        feeDrops: Long,
        sequence: Long,
        master: Seed,
    ): SingleSignedTransaction<AccountSet> {
        val transaction = AccountSet.builder()
            .account(Address.of(account))
            .fee(XrpCurrencyAmount.ofDrops(feeDrops))
            .sequence(UnsignedInteger.valueOf(sequence))
            .setFlag(AccountSet.AccountSetFlag.DISABLE_MASTER)
            .signingPublicKey(master.deriveKeyPair().publicKey())
            .build()
        return signatures.sign(master.deriveKeyPair().privateKey(), transaction)
    }

    fun signOwned(seed: Seed, payment: Payment): SingleSignedTransaction<Payment> {
        val keys = seed.deriveKeyPair()
        val owned = Payment.builder()
            .account(payment.account())
            .destination(payment.destination())
            .amount(payment.amount())
            .fee(payment.fee())
            .sequence(payment.sequence())
            .signingPublicKey(keys.publicKey())
        payment.destinationTag().ifPresent { owned.destinationTag(it) }
        if (payment.memos().isNotEmpty()) owned.memos(payment.memos())
        val signedPayment = owned.build()
        return signatures.sign(keys.privateKey(), signedPayment)
    }

    fun sign(seed: Seed, payment: Payment): StoredSignature {
        val keyPair = seed.deriveKeyPair()
        val signer = signatures.multiSignToSigner(keyPair.privateKey(), payment)
        return StoredSignature(
            account = signer.account().value(),
            publicKey = signer.signingPublicKey().base16Value(),
            signature = signer.transactionSignature().base16Value(),
        )
    }

    fun combine(payment: Payment, stored: List<StoredSignature>): MultiSignedTransaction<Payment> {
        val signers = stored.map { toSigner(it) }.toSet()
        return MultiSignedTransaction.builder<Payment>()
            .unsignedTransaction(payment)
            .signerSet(signers)
            .build()
    }

    fun isValidAddress(raw: String): Boolean {
        return try {
            Address.of(raw.trim())
            true
        } catch (_: RuntimeException) {
            false
        }
    }

    fun canonicalAddress(raw: String): String = Address.of(raw.trim()).value()

    fun accountFromPublic(raw: String): String? {
        val text = raw.trim().replace(" ", "")
        if (text.startsWith("s")) return null
        if (isValidAddress(text)) return canonicalAddress(text)
        return try {
            PublicKey.fromBase16EncodedPublicKey(text).deriveAddress().value()
        } catch (_: RuntimeException) {
            null
        }
    }

    private fun toSigner(stored: StoredSignature): Signer {
        return Signer.builder()
            .account(Address.of(stored.account))
            .signingPublicKey(PublicKey.fromBase16EncodedPublicKey(stored.publicKey))
            .transactionSignature(Signature.fromBase16(stored.signature))
            .build()
    }
}
