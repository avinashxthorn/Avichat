package com.avichat.app
import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder

class CallService : Service() {
    companion object {
        var onReady: (() -> Unit)? = null
        var onError: ((String) -> Unit)? = null
    }
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel("call", "Private video call", NotificationManager.IMPORTANCE_LOW))
            val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val share = intent?.getBooleanExtra("projection", false) == true
            val notification = Notification.Builder(this,"call")
                .setSmallIcon(R.drawable.ic_avichat).setContentTitle(if (share) "AviChat • Sharing screen" else "AviChat • Private call")
                .setContentText("Tap to return to AviChat").setOngoing(true).setContentIntent(open).build()
            val types = ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or
                (if (share) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION else 0)
            startForeground(101, notification, types)
            val ready = onReady
            onReady = null; onError = null
            ready?.invoke()
        } catch (e: Exception) {
            val error = onError
            onReady = null; onError = null
            error?.invoke(e.message ?: "Foreground service unavailable")
            stopSelf()
        }
        return START_NOT_STICKY
    }
}
