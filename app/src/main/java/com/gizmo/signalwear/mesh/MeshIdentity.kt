package com.gizmo.signalwear.mesh

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.PublicKey
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec

class MeshIdentity(
    val signingPrivate: PrivateKey,
    val signingPublic: PublicKey,
    val noisePrivate: PrivateKey,
    val noisePublic: PublicKey,
    val nickname: String,
) {
    val peerId: ByteArray = peerIdOf(rawPublicKey(noisePublic.encoded))
    val signingRaw: ByteArray = rawPublicKey(signingPublic.encoded)
    val noiseRaw: ByteArray = rawPublicKey(noisePublic.encoded)

    fun save(file: File) {
        file.parentFile?.mkdirs()
        DataOutputStream(FileOutputStream(file)).use { output ->
            output.writeInt(1)
            output.writeUTF(nickname)
            writeKey(output, signingPrivate.encoded)
            writeKey(output, signingPublic.encoded)
            writeKey(output, noisePrivate.encoded)
            writeKey(output, noisePublic.encoded)
        }
    }

    companion object {
        fun loadOrCreate(file: File, nickname: String = "Watch"): MeshIdentity {
            if (file.exists() && file.length() > 0L) {
                try {
                    return load(file)
                } catch (_: Exception) {
                    file.delete()
                }
            }
            val created = create(nickname)
            created.save(file)
            return created
        }

        fun create(nickname: String): MeshIdentity {
            val signing = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()
            val noise = KeyPairGenerator.getInstance("X25519").generateKeyPair()
            return MeshIdentity(
                signingPrivate = signing.private,
                signingPublic = signing.public,
                noisePrivate = noise.private,
                noisePublic = noise.public,
                nickname = nickname.take(MAX_NICKNAME_BYTES),
            )
        }

        private fun load(file: File): MeshIdentity {
            DataInputStream(FileInputStream(file)).use { input ->
                check(input.readInt() == 1)
                val nickname = input.readUTF()
                val signingPrivate = keyFactory("Ed25519").generatePrivate(PKCS8EncodedKeySpec(readKey(input)))
                val signingPublic = keyFactory("Ed25519").generatePublic(X509EncodedKeySpec(readKey(input)))
                val noisePrivate = keyFactory("X25519").generatePrivate(PKCS8EncodedKeySpec(readKey(input)))
                val noisePublic = keyFactory("X25519").generatePublic(X509EncodedKeySpec(readKey(input)))
                return MeshIdentity(signingPrivate, signingPublic, noisePrivate, noisePublic, nickname)
            }
        }

        private fun keyFactory(algorithm: String) = KeyFactory.getInstance(algorithm)

        private fun writeKey(output: DataOutputStream, bytes: ByteArray) {
            output.writeInt(bytes.size)
            output.write(bytes)
        }

        private fun readKey(input: DataInputStream): ByteArray {
            val size = input.readInt()
            require(size in 1..4096)
            val bytes = ByteArray(size)
            input.readFully(bytes)
            return bytes
        }
    }
}
