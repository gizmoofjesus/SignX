package com.gizmo.signalwear

import android.app.Application
import com.gizmo.signalwear.data.MessageRepository
import com.gizmo.signalwear.mesh.MeshController
import com.gizmo.signalwear.mesh.MeshIdentity
import java.io.File

class SignalWearApplication : Application() {
    lateinit var repository: MessageRepository
        private set
    lateinit var mesh: MeshController
        private set

    override fun onCreate() {
        super.onCreate()
        repository = MessageRepository(File(filesDir, "messenger.json"))
        val identity = MeshIdentity.loadOrCreate(File(filesDir, "mesh-identity.bin"))
        mesh = MeshController(this, repository, identity)
        repository.meshSink = { body, sentAtMs -> mesh.sendPublic(body, sentAtMs) }
    }
}
