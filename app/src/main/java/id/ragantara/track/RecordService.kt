package id.ragantara.track

import android.annotation.SuppressLint
import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.google.android.gms.location.*
import id.ragantara.MainActivity
import id.ragantara.R

class RecordService : Service() {
    private val client by lazy { LocationServices.getFusedLocationProviderClient(this) }
    private var listening = false
    private val callback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            result.locations.forEach { Recorder.add(it.time, it.latitude, it.longitude, it.accuracy,
                if (it.hasAltitude()) it.altitude else Double.NaN) }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    @SuppressLint("MissingPermission") // izin dicek layar rekam sebelum service dimulai
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel("rec", getString(R.string.recording), NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(this, "rec")
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle(getString(R.string.recording))
            .setContentIntent(open).setOngoing(true).build()
        ServiceCompat.startForeground(this, 1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        if (!listening) {
            val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 2000).build()
            client.requestLocationUpdates(request, callback, Looper.getMainLooper())
            listening = true
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        client.removeLocationUpdates(callback)
    }
}
