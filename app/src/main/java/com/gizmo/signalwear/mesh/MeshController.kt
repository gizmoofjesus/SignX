package com.gizmo.signalwear.mesh

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.BluetoothLeAdvertiser
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelUuid
import com.gizmo.signalwear.R
import com.gizmo.signalwear.data.MessageRepository
import java.security.KeyFactory
import java.security.spec.X509EncodedKeySpec
import java.util.UUID
import kotlin.collections.ArrayDeque
import java.util.concurrent.ConcurrentHashMap

class MeshController(
    private val appContext: Context,
    private val repository: MessageRepository,
    private val identity: MeshIdentity,
) {
    @Volatile private var service: Service? = null
    private val thread = HandlerThread("bitchat-mesh").apply { start() }
    private val handler = Handler(thread.looper)
    private val assembler = FragmentAssembler()
    private val seen = object : LinkedHashMap<String, Long>(128, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?) = size > 1000
    }
    private val peers = ConcurrentHashMap<String, Peer>()
    private val clients = LinkedHashMap<String, ClientLink>()
    private val servers = LinkedHashMap<String, ServerLink>()
    private var gattServer: BluetoothGattServer? = null
    private var advertiser: BluetoothLeAdvertiser? = null
    private var scanning = false
    private var advertising = false
    private var started = false

    val peerCount: Int get() = peers.size

    fun start() {
        if (!bluetoothGranted(appContext)) return
        val intent = Intent(appContext, MeshService::class.java)
        appContext.startForegroundService(intent)
    }

    fun onServiceReady(host: Service) {
        service = host
        host.startForeground(
            NOTIFICATION_ID,
            notification(host),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
        )
        onMesh {
            if (started) return@onMesh
            started = true
            openServer()
            startAdvertising()
            scheduleScan(0L)
            scheduleAnnounce(1_000L)
        }
    }

    fun onServiceDestroyed() {
        onMesh {
            started = false
            stopScanning()
            stopAdvertising()
            clients.values.forEach { it.gatt?.close() }
            clients.clear()
            servers.clear()
            gattServer?.close()
            gattServer = null
        }
        service = null
    }

    fun sendPublic(body: String, sentAtMs: Long) {
        onMesh {
            val packet = signPacket(
                MeshPacket(
                    type = TYPE_MESSAGE,
                    senderId = identity.peerId,
                    timestamp = sentAtMs,
                    payload = body.toByteArray(Charsets.UTF_8),
                    ttl = MESSAGE_TTL,
                ),
                identity.signingPrivate,
            )
            broadcast(encode(packet, pad = false), exceptAddress = null)
        }
    }

    private fun onMesh(block: () -> Unit) {
        if (android.os.Looper.myLooper() == thread.looper) block() else handler.post(block)
    }

    @SuppressLint("MissingPermission")
    private fun openServer() {
        val manager = appContext.getSystemService(BluetoothManager::class.java) ?: return
        gattServer = manager.openGattServer(appContext, serverCallback)
        val service = BluetoothGattService(SERVICE_UUID, BluetoothGattService.SERVICE_TYPE_PRIMARY)
        val characteristic = BluetoothGattCharacteristic(
            CHARACTERISTIC_UUID,
            BluetoothGattCharacteristic.PROPERTY_READ or
                BluetoothGattCharacteristic.PROPERTY_WRITE or
                BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE or
                BluetoothGattCharacteristic.PROPERTY_NOTIFY,
            BluetoothGattCharacteristic.PERMISSION_READ or BluetoothGattCharacteristic.PERMISSION_WRITE,
        )
        characteristic.addDescriptor(
            BluetoothGattDescriptor(
                CLIENT_CONFIG_UUID,
                BluetoothGattDescriptor.PERMISSION_READ or BluetoothGattDescriptor.PERMISSION_WRITE,
            ),
        )
        service.addCharacteristic(characteristic)
        gattServer?.addService(service)
    }

    @SuppressLint("MissingPermission")
    private fun startAdvertising() {
        val advertiser = appContext.getSystemService(BluetoothManager::class.java)
            ?.adapter?.bluetoothLeAdvertiser ?: return
        this.advertiser = advertiser
        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_BALANCED)
            .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM)
            .setConnectable(true)
            .build()
        val advertise = AdvertiseData.Builder()
            .addServiceUuid(ParcelUuid(SERVICE_UUID))
            .build()
        val scanResponse = AdvertiseData.Builder()
            .addServiceData(ParcelUuid(SERVICE_UUID), identity.peerId)
            .build()
        advertiser.startAdvertising(settings, advertise, scanResponse, advertiseCallback)
        advertising = true
    }

    @SuppressLint("MissingPermission")
    private fun stopAdvertising() {
        if (!advertising) return
        advertiser?.stopAdvertising(advertiseCallback)
        advertising = false
    }

    private fun scheduleScan(delayMs: Long) {
        handler.postDelayed({
            if (!started) return@postDelayed
            startScanning()
            handler.postDelayed({
                stopScanning()
                if (started) scheduleScan(4_000L)
            }, 8_000L)
        }, delayMs)
    }

    @SuppressLint("MissingPermission")
    private fun startScanning() {
        if (scanning || clients.size >= MAX_LINKS) return
        val scanner = appContext.getSystemService(BluetoothManager::class.java)?.adapter?.bluetoothLeScanner ?: return
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()
        val filters = listOf(ScanFilter.Builder().setServiceUuid(ParcelUuid(SERVICE_UUID)).build())
        scanner.startScan(filters, settings, scanCallback)
        scanning = true
    }

    @SuppressLint("MissingPermission")
    private fun stopScanning() {
        if (!scanning) return
        appContext.getSystemService(BluetoothManager::class.java)?.adapter?.bluetoothLeScanner?.stopScan(scanCallback)
        scanning = false
    }

    private fun scheduleAnnounce(delayMs: Long) {
        handler.postDelayed({
            if (!started) return@postDelayed
            prunePeers(System.currentTimeMillis())
            sendAnnounce()
            scheduleAnnounce(15_000L)
        }, delayMs)
    }

    private fun sendAnnounce() {
        val neighbors = peers.keys.mapNotNull { hexToBytes(it) }.take(10)
        val payload = announcePayload(identity.nickname, identity.noiseRaw, identity.signingRaw, neighbors)
        val packet = signPacket(
            MeshPacket(
                type = TYPE_ANNOUNCE,
                senderId = identity.peerId,
                timestamp = System.currentTimeMillis(),
                payload = payload,
                ttl = MESSAGE_TTL,
            ),
            identity.signingPrivate,
        )
        broadcast(encode(packet, pad = false), exceptAddress = null)
    }

    @SuppressLint("MissingPermission")
    private fun broadcast(wire: ByteArray, exceptAddress: String?) {
        val now = System.currentTimeMillis()
        clients.values.forEach { link ->
            if (link.address != exceptAddress && link.notifyReady) {
                enqueueClient(link, wire, now)
            }
        }
        servers.values.forEach { link ->
            if (link.address != exceptAddress && link.notifyReady) {
                enqueueServer(link, wire, now)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun enqueueClient(link: ClientLink, wire: ByteArray, now: Long) {
        val pieces = piecesFor(wire, link.mtu)
        if (pieces.isEmpty()) return
        link.queue.addAll(pieces)
        drainClient(link)
    }

    @SuppressLint("MissingPermission")
    private fun enqueueServer(link: ServerLink, wire: ByteArray, now: Long) {
        val pieces = piecesFor(wire, link.mtu)
        if (pieces.isEmpty()) return
        link.queue.addAll(pieces)
        drainServer(link)
    }

    private fun piecesFor(wire: ByteArray, mtu: Int): List<ByteArray> {
        if (wire.size <= mtu - 3) return listOf(wire)
        val version = wire[0].toInt() and 0xFF
        val header = if (version >= 2) 16 else 14
        if (wire.size < header + 8) return emptyList()
        var timestamp = 0L
        for (index in 3 until 11) {
            timestamp = (timestamp shl 8) or (wire[index].toLong() and 0xFF)
        }
        return fragmentWire(
            wire = wire,
            mtu = mtu,
            senderId = wire.copyOfRange(header, header + 8),
            timestamp = timestamp,
            ttl = wire[2].toInt() and 0xFF,
            type = wire[1].toInt() and 0xFF,
        )
    }

    @SuppressLint("MissingPermission")
    private fun drainClient(link: ClientLink) {
        val gatt = link.gatt ?: return
        val characteristic = link.characteristic ?: return
        if (link.writing) return
        val next = link.queue.removeFirstOrNull() ?: return
        link.writing = true
        val status = gatt.writeCharacteristic(characteristic, next, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)
        if (status != BluetoothStatusCodes.SUCCESS) {
            link.writing = false
            link.queue.clear()
        }
    }

    @SuppressLint("MissingPermission")
    private fun drainServer(link: ServerLink) {
        val server = gattServer ?: return
        val characteristic = server.getService(SERVICE_UUID)?.getCharacteristic(CHARACTERISTIC_UUID) ?: return
        if (link.notifying) return
        val next = link.queue.removeFirstOrNull() ?: return
        link.notifying = true
        val status = server.notifyCharacteristicChanged(link.device, characteristic, false, next)
        if (status != BluetoothStatusCodes.SUCCESS) {
            link.notifying = false
            link.queue.clear()
        }
    }

    private fun handleIncoming(address: String, bytes: ByteArray) {
        val now = System.currentTimeMillis()
        val key = seenKey(bytes)
        val previous = seen[key]
        if (previous != null && now - previous < 300_000L) return
        seen[key] = now
        val packet = decode(bytes) ?: return
        if (packet.senderId.contentEquals(identity.peerId)) return
        if (kotlin.math.abs(now - packet.timestamp) > 300_000L) return
        if (packet.ttl > 1) {
            val relay = bytes.copyOf()
            relay[2] = (packet.ttl - 1).toByte()
            broadcast(relay, exceptAddress = address)
        }
        when (packet.type) {
            TYPE_FRAGMENT -> {
                val piece = parseFragment(packet.payload) ?: return
                val assembled = assembler.add(packet.senderId, piece, now) ?: return
                handleIncoming(address, assembled)
            }
            TYPE_ANNOUNCE -> acceptAnnounce(address, packet)
            TYPE_MESSAGE -> acceptMessage(packet)
        }
    }

    private fun acceptAnnounce(address: String, packet: MeshPacket) {
        val announcement = parseAnnouncement(packet.payload) ?: return
        if (!peerIdOf(announcement.noisePublic).contentEquals(packet.senderId)) return
        val key = signingKey(announcement.signingPublic) ?: return
        if (!verifyPacket(packet, key)) return
        val id = packet.senderId.toHex()
        val previous = peers[id]
        if (previous != null && !previous.signingRaw.contentEquals(announcement.signingPublic)) return
        peers[id] = Peer(announcement.nickname, announcement.signingPublic, System.currentTimeMillis())
        prunePeers(System.currentTimeMillis())
        clients[address]?.peerId = packet.senderId
        servers[address]?.peerId = packet.senderId
        repository.setNearbyPeers(peers.size)
    }

    private fun acceptMessage(packet: MeshPacket) {
        val id = packet.senderId.toHex()
        val peer = peers[id] ?: return
        val key = signingKey(peer.signingRaw) ?: return
        if (!verifyPacket(packet, key)) return
        val text = packet.payload.toString(Charsets.UTF_8).trim()
        if (text.isEmpty()) return
        peers[id] = peer.copy(seenAtMs = System.currentTimeMillis())
        repository.receiveNearby(id, peer.nickname, text, packet.timestamp)
    }

    private fun signingKey(raw: ByteArray): java.security.PublicKey? {
        val encoded = ByteArray(ED25519_SPKI.size + raw.size)
        ED25519_SPKI.copyInto(encoded)
        raw.copyInto(encoded, ED25519_SPKI.size)
        return try {
            KeyFactory.getInstance("Ed25519").generatePublic(X509EncodedKeySpec(encoded))
        } catch (_: Exception) {
            null
        }
    }

    private val advertiseCallback = object : AdvertiseCallback() {}

    private val scanCallback = object : ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            onMesh {
                if (!started || clients.size >= MAX_LINKS) return@onMesh
                val address = result.device.address ?: return@onMesh
                if (clients.containsKey(address) || servers.containsKey(address)) return@onMesh
                val advertised = result.scanRecord?.getServiceData(ParcelUuid(SERVICE_UUID))
                if (advertised != null && advertised.contentEquals(identity.peerId)) return@onMesh
                if (advertised != null && peers.containsKey(advertised.toHex()) && linkForPeer(advertised) != null) return@onMesh
                val gatt = result.device.connectGatt(
                    appContext,
                    false,
                    clientCallback,
                    BluetoothDevice.TRANSPORT_LE,
                    BluetoothDevice.PHY_LE_1M_MASK,
                    handler,
                )
                clients[address] = ClientLink(result.device, gatt)
            }
        }
    }

    private val clientCallback = object : BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            onMesh {
                val address = gatt.device.address
                if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                    gatt.requestMtu(517)
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    clients.remove(address)
                    gatt.close()
                }
            }
        }

        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            onMesh {
                clients[gatt.device.address]?.mtu = mtu
                if (status == BluetoothGatt.GATT_SUCCESS) gatt.discoverServices()
            }
        }

        @SuppressLint("MissingPermission")
        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            onMesh {
                val service = gatt.getService(SERVICE_UUID)
                val characteristic = service?.getCharacteristic(CHARACTERISTIC_UUID)
                val link = clients[gatt.device.address]
                if (service == null || characteristic == null || link == null) {
                    gatt.disconnect()
                    return@onMesh
                }
                link.characteristic = characteristic
                gatt.setCharacteristicNotification(characteristic, true)
                val descriptor = characteristic.getDescriptor(CLIENT_CONFIG_UUID)
                if (descriptor != null) {
                    gatt.writeDescriptor(descriptor, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                }
            }
        }

        override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            onMesh {
                val link = clients[gatt.device.address] ?: return@onMesh
                if (status == BluetoothGatt.GATT_SUCCESS) {
                    link.notifyReady = true
                    sendAnnounce()
                }
            }
        }

        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray) {
            onMesh { handleIncoming(gatt.device.address, value) }
        }

        override fun onCharacteristicWrite(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
            onMesh {
                val link = clients[gatt.device.address] ?: return@onMesh
                link.writing = false
                drainClient(link)
            }
        }
    }

    private val serverCallback = object : BluetoothGattServerCallback() {
        override fun onConnectionStateChange(device: BluetoothDevice, status: Int, newState: Int) {
            onMesh {
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    servers.getOrPut(device.address) { ServerLink(device) }
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    servers.remove(device.address)
                }
            }
        }

        override fun onMtuChanged(device: BluetoothDevice, mtu: Int) {
            onMesh { servers[device.address]?.mtu = mtu }
        }

        @SuppressLint("MissingPermission")
        override fun onCharacteristicReadRequest(device: BluetoothDevice, requestId: Int, offset: Int, characteristic: BluetoothGattCharacteristic) {
            gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, ByteArray(0))
        }

        @SuppressLint("MissingPermission")
        override fun onCharacteristicWriteRequest(
            device: BluetoothDevice,
            requestId: Int,
            characteristic: BluetoothGattCharacteristic,
            preparedWrite: Boolean,
            responseNeeded: Boolean,
            offset: Int,
            value: ByteArray,
        ) {
            if (responseNeeded) {
                gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, null)
            }
            if (!preparedWrite && offset == 0) onMesh { handleIncoming(device.address, value) }
        }

        @SuppressLint("MissingPermission")
        override fun onDescriptorWriteRequest(
            device: BluetoothDevice,
            requestId: Int,
            descriptor: BluetoothGattDescriptor,
            preparedWrite: Boolean,
            responseNeeded: Boolean,
            offset: Int,
            value: ByteArray,
        ) {
            if (responseNeeded) {
                gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, value)
            }
            onMesh {
                val link = servers.getOrPut(device.address) { ServerLink(device) }
                link.notifyReady = value.contentEquals(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                if (link.notifyReady) sendAnnounce()
            }
        }

        override fun onNotificationSent(device: BluetoothDevice, status: Int) {
            onMesh {
                val link = servers[device.address] ?: return@onMesh
                link.notifying = false
                drainServer(link)
            }
        }
    }

    private fun prunePeers(nowMs: Long) {
        val stale = peers.filterValues { nowMs - it.seenAtMs > 60_000L }.keys
        stale.forEach { peers.remove(it) }
        repository.setNearbyPeers(peers.size)
    }

    private fun linkForPeer(peerId: ByteArray): String? {
        return clients.entries.firstOrNull { it.value.peerId?.contentEquals(peerId) == true }?.key
            ?: servers.entries.firstOrNull { it.value.peerId?.contentEquals(peerId) == true }?.key
    }

    private fun notification(context: Context): Notification {
        val manager = context.getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(CHANNEL_ID, "Nearby Bluetooth", NotificationManager.IMPORTANCE_LOW)
        manager.createNotificationChannel(channel)
        return Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_mesh)
            .setContentTitle("Nearby Bluetooth")
            .setContentText("Listening for bitchat")
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .build()
    }

    private class ClientLink(val device: BluetoothDevice, var gatt: BluetoothGatt?) {
        val address: String = device.address
        var characteristic: BluetoothGattCharacteristic? = null
        var mtu: Int = 23
        var peerId: ByteArray? = null
        var notifyReady: Boolean = false
        var writing: Boolean = false
        val queue: ArrayDeque<ByteArray> = ArrayDeque()
    }

    private class ServerLink(val device: BluetoothDevice) {
        val address: String = device.address
        var mtu: Int = 23
        var peerId: ByteArray? = null
        var notifyReady: Boolean = false
        var notifying: Boolean = false
        val queue: ArrayDeque<ByteArray> = ArrayDeque()
    }

    private data class Peer(val nickname: String, val signingRaw: ByteArray, val seenAtMs: Long)

    companion object {
        val SERVICE_UUID: UUID = UUID.fromString("F47B5E2D-4A9E-4C5A-9B3F-8E1D2C3A4B5C")
        val CHARACTERISTIC_UUID: UUID = UUID.fromString("A1B2C3D4-E5F6-4A5B-8C9D-0E1F2A3B4C5D")
        val CLIENT_CONFIG_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        private const val MAX_LINKS = 3
        private const val NOTIFICATION_ID = 7
        private const val CHANNEL_ID = "bitchat-mesh"
        private val ED25519_SPKI = byteArrayOf(
            0x30, 0x2a, 0x30, 0x05, 0x06, 0x03, 0x2b, 0x65, 0x70, 0x03, 0x21, 0x00,
        )

        fun bluetoothGranted(context: Context): Boolean {
            return listOf(
                android.Manifest.permission.BLUETOOTH_SCAN,
                android.Manifest.permission.BLUETOOTH_CONNECT,
                android.Manifest.permission.BLUETOOTH_ADVERTISE,
            ).all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
        }
    }
}

private fun seenKey(bytes: ByteArray): String {
    val copy = bytes.copyOf()
    if (copy.size > 2) copy[2] = 0
    return java.security.MessageDigest.getInstance("SHA-256").digest(copy).toHex()
}

private fun hexToBytes(hex: String): ByteArray? {
    if (hex.length != 16) return null
    return ByteArray(8) { index ->
        hex.substring(index * 2, index * 2 + 2).toInt(16).toByte()
    }
}
