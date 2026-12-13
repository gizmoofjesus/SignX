package com.gizmo.signalwear

import com.gizmo.signalwear.mesh.MeshIdentity
import com.gizmo.signalwear.mesh.TYPE_ANNOUNCE
import com.gizmo.signalwear.mesh.TYPE_MESSAGE
import com.gizmo.signalwear.mesh.announcePayload
import com.gizmo.signalwear.mesh.decode
import com.gizmo.signalwear.mesh.encode
import com.gizmo.signalwear.mesh.fragmentWire
import com.gizmo.signalwear.mesh.parseAnnouncement
import com.gizmo.signalwear.mesh.parseFragment
import com.gizmo.signalwear.mesh.peerIdOf
import com.gizmo.signalwear.mesh.signPacket
import com.gizmo.signalwear.mesh.verifyPacket
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PacketCodecTest {
    @Test
    fun signedPublicMessageSurvivesTtlChange() {
        val identity = MeshIdentity.create("Watch")
        val packet = signPacket(
            com.gizmo.signalwear.mesh.MeshPacket(
                type = TYPE_MESSAGE,
                senderId = identity.peerId,
                timestamp = 1_700_000_000_000L,
                payload = "On my way".toByteArray(),
                ttl = 7,
            ),
            identity.signingPrivate,
        )
        val wire = encode(packet, pad = false)
        wire[2] = 3
        val decoded = decode(wire)
        assertNotNull(decoded)
        assertEquals(3, decoded!!.ttl)
        assertEquals("On my way", decoded.payload.toString(Charsets.UTF_8))
        assertTrue(verifyPacket(decoded, identity.signingPublic))
        assertTrue(decoded.senderId.contentEquals(peerIdOf(identity.noiseRaw)))
    }

    @Test
    fun announceBindsPeerIdAndSignature() {
        val identity = MeshIdentity.create("Watch")
        val payload = announcePayload(identity.nickname, identity.noiseRaw, identity.signingRaw)
        val packet = signPacket(
            com.gizmo.signalwear.mesh.MeshPacket(
                type = TYPE_ANNOUNCE,
                senderId = identity.peerId,
                timestamp = 50L,
                payload = payload,
                ttl = 7,
            ),
            identity.signingPrivate,
        )
        val decoded = decode(encode(packet, pad = false))
        assertNotNull(decoded)
        val announcement = parseAnnouncement(decoded!!.payload)
        assertNotNull(announcement)
        assertEquals("Watch", announcement!!.nickname)
        assertTrue(peerIdOf(announcement.noisePublic).contentEquals(decoded.senderId))
        assertTrue(verifyPacket(decoded, identity.signingPublic))
    }

    @Test
    fun fragmentsReassembleToTheOriginalFrame() {
        val identity = MeshIdentity.create("Watch")
        val packet = signPacket(
            com.gizmo.signalwear.mesh.MeshPacket(
                type = TYPE_MESSAGE,
                senderId = identity.peerId,
                timestamp = 9L,
                payload = "A".repeat(180).toByteArray(),
                ttl = 7,
            ),
            identity.signingPrivate,
        )
        val wire = encode(packet, pad = false)
        val pieces = fragmentWire(wire, mtu = 80, senderId = identity.peerId, timestamp = 9L, ttl = 7, type = TYPE_MESSAGE)
        assertTrue(pieces.size > 1)
        val assembler = com.gizmo.signalwear.mesh.FragmentAssembler()
        var assembled: ByteArray? = null
        pieces.forEach { piece ->
            val decoded = decode(piece)
            assertNotNull(decoded)
            val fragment = parseFragment(decoded!!.payload)
            assertNotNull(fragment)
            assembled = assembler.add(decoded.senderId, fragment!!, 1_000L) ?: assembled
        }
        assertNotNull(assembled)
        val original = decode(assembled!!)
        assertEquals("A".repeat(180), original!!.payload.toString(Charsets.UTF_8))
        assertTrue(verifyPacket(original, identity.signingPublic))
    }

    @Test
    fun identityReloadsTheSamePeerId() {
        val directory = File(System.getProperty("java.io.tmpdir"), "mesh-id-${System.nanoTime()}")
        directory.mkdirs()
        val file = File(directory, "identity.bin")
        val first = MeshIdentity.loadOrCreate(file, "Watch")
        val second = MeshIdentity.loadOrCreate(file)
        assertTrue(first.peerId.contentEquals(second.peerId))
        directory.deleteRecursively()
    }
}
