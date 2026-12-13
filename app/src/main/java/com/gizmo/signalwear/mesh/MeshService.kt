package com.gizmo.signalwear.mesh

import android.app.Service
import android.content.Intent
import android.os.IBinder
import com.gizmo.signalwear.SignalWearApplication

class MeshService : Service() {
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        (application as SignalWearApplication).mesh.onServiceReady(this)
        return START_STICKY
    }

    override fun onDestroy() {
        (application as SignalWearApplication).mesh.onServiceDestroyed()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
