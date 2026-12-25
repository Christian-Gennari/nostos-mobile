package page.nostos.app.readaloud

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import page.nostos.app.AppContainer
import page.nostos.app.MainActivity
import page.nostos.app.NostosApplication
import page.nostos.app.R

/**
 * Keeps read aloud sounding while the screen is off: a small foreground service
 * of its own, so the audiobook's MediaLibrarySession in [NostosAudioService]
 * stays untouched. It draws the transport notification and pauses on
 * [AudioManager.ACTION_AUDIO_BECOMING_NOISY] (headphones unplugged).
 */
class ReadAloudService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val container: AppContainer
        get() = (application as NostosApplication).container

    /** True once this service is in the foreground; before that it must not stop itself. */
    private var foreground = false
    private var lastStartId = 0

    /** Keeps the processor awake between two sentences while the screen is off. */
    private val wakeLock by lazy {
        (getSystemService(Context.POWER_SERVICE) as? PowerManager)
            ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "nostos:read-aloud")
            ?.apply { setReferenceCounted(false) }
    }

    private val noisyReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(
                context: Context?,
                intent: Intent?,
            ) {
                if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                    container.readAloudSession.pauseForInterruption()
                }
            }
        }

    override fun onCreate() {
        super.onCreate()
        createChannel()
        ContextCompat.registerReceiver(
            this,
            noisyReceiver,
            IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        scope.launch {
            container.readAloudSession.state.collect { state ->
                holdAwake(state.playing)
                when {
                    !foreground -> Unit
                    state.active -> updateNotification(state)
                    else -> stopForegroundNow()
                }
            }
        }
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        val session = container.readAloudSession
        when (intent?.action) {
            ACTION_TOGGLE -> if (session.state.value.playing) session.pause() else session.resume()
            ACTION_PREVIOUS -> session.previous()
            ACTION_NEXT -> session.next()
            ACTION_STOP -> session.stop()
        }
        lastStartId = startId
        // Android kills the app when a started foreground service ends before it
        // came to the foreground, so do that first, even when reading is over.
        startInForeground(session.state.value)
        foreground = true
        if (!session.controller.state.value.active) stopForegroundNow()
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        runCatching { unregisterReceiver(noisyReceiver) }
        holdAwake(false)
        scope.cancel()
        super.onDestroy()
    }

    /** Each sentence renews the lock; the time limit only covers a voice that hangs. */
    private fun holdAwake(playing: Boolean) {
        if (playing) {
            wakeLock?.acquire(WAKE_LOCK_MILLIS)
        } else if (wakeLock?.isHeld == true) {
            wakeLock?.release()
        }
    }

    private fun startInForeground(state: ReadAloudUiState) {
        val notification = buildNotification(state)
        val type =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            } else {
                0
            }
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            notification,
            type,
        )
    }

    // The runtime permission is checked below; the service itself still runs and shows in the task manager.
    @SuppressLint("NotificationPermission")
    private fun updateNotification(state: ReadAloudUiState) {
        val allowed =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        if (allowed) {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            manager?.notify(NOTIFICATION_ID, buildNotification(state))
        }
    }

    private fun stopForegroundNow() {
        foreground = false
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        // Not plain stopSelf(): a start that is still on its way must be answered.
        stopSelfResult(lastStartId)
    }

    private fun buildNotification(state: ReadAloudUiState): Notification {
        val session = container.readAloudSession
        val title = session.currentTitle.value?.takeIf { it.isNotBlank() } ?: getString(R.string.read_aloud_notification_title)
        val statusText =
            getString(
                if (state.playing) R.string.read_aloud_notification_playing else R.string.read_aloud_notification_paused,
            )
        val contentIntent =
            PendingIntent.getActivity(
                this,
                0,
                Intent(this, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        return NotificationCompat
            .Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_headphones)
            .setContentTitle(title)
            .setContentText(statusText)
            .setContentIntent(contentIntent)
            .setOnlyAlertOnce(true)
            .setOngoing(state.playing)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(
                if (state.playing) R.drawable.ic_pause else R.drawable.ic_play,
                getString(if (state.playing) R.string.read_aloud_pause else R.string.read_aloud_resume),
                serviceIntent(ACTION_TOGGLE, 1),
            ).addAction(
                R.drawable.ic_skip_back,
                getString(R.string.read_aloud_previous),
                serviceIntent(ACTION_PREVIOUS, 2),
            ).addAction(
                R.drawable.ic_skip_forward,
                getString(R.string.read_aloud_next),
                serviceIntent(ACTION_NEXT, 3),
            ).addAction(
                R.drawable.ic_stop,
                getString(R.string.read_aloud_stop),
                serviceIntent(ACTION_STOP, 4),
            ).build()
    }

    private fun serviceIntent(
        action: String,
        requestCode: Int,
    ): PendingIntent =
        PendingIntent.getService(
            this,
            requestCode,
            Intent(this, ReadAloudService::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun createChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val channel =
            NotificationChannel(
                CHANNEL_ID,
                getString(R.string.read_aloud_notification_channel),
                NotificationManager.IMPORTANCE_LOW,
            )
        channel.setShowBadge(false)
        manager.createNotificationChannel(channel)
    }

    companion object {
        const val CHANNEL_ID = "nostos_read_aloud"
        const val NOTIFICATION_ID = 4202
        private const val WAKE_LOCK_MILLIS = 10L * 60L * 1000L
        const val ACTION_TOGGLE = "page.nostos.app.action.READ_ALOUD_TOGGLE"
        const val ACTION_PREVIOUS = "page.nostos.app.action.READ_ALOUD_PREVIOUS"
        const val ACTION_NEXT = "page.nostos.app.action.READ_ALOUD_NEXT"
        const val ACTION_STOP = "page.nostos.app.action.READ_ALOUD_STOP"

        /** Brings the foreground service up while read aloud is active. It stops itself when reading ends. */
        fun start(context: Context) {
            val intent = Intent(context.applicationContext, ReadAloudService::class.java)
            runCatching { ContextCompat.startForegroundService(context.applicationContext, intent) }
        }
    }
}
