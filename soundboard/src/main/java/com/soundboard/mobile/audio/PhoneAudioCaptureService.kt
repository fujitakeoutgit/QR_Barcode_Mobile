package com.soundboard.mobile.audio

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Process
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.soundboard.mobile.MainActivity
import com.soundboard.mobile.R
import com.soundboard.mobile.SoundboardApp

/**
 * Records what other apps are playing (Android 10+), for sampling.
 *
 * Android only allows this through a MediaProjection (the "start recording or casting?"
 * prompt), held by a foreground service with a visible notification. Only the audio is used:
 * no screen content is ever captured.
 *
 * What can be captured is up to each app: media, game and unknown-usage audio from apps that
 * allow it. Calls, notifications and apps that opt out (many streaming apps) come through as silence.
 */
class PhoneAudioCaptureService : Service() {
    private var projection: MediaProjection? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val container = (application as SoundboardApp).container
        if (intent?.action == ACTION_STOP) {
            container.recorder.requestStop()
            if (projection == null) stopSelf()
            return START_NOT_STICKY
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            stopSelf()
            return START_NOT_STICKY
        }

        // Must be in the foreground, with the media projection type, before getMediaProjection().
        ServiceCompat.startForeground(
            this, NOTIFICATION_ID, notification(),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION,
        )

        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED) ?: Activity.RESULT_CANCELED
        @Suppress("DEPRECATION")
        val data: Intent? = if (Build.VERSION.SDK_INT >= 33) intent?.getParcelableExtra(EXTRA_DATA, Intent::class.java)
        else intent?.getParcelableExtra(EXTRA_DATA)
        if (resultCode != Activity.RESULT_OK || data == null) {
            finish()
            return START_NOT_STICKY
        }

        try {
            val manager = getSystemService(MediaProjectionManager::class.java)
            val mp = manager.getMediaProjection(resultCode, data) ?: throw IllegalStateException("Permission was not granted")
            projection = mp
            // If the user ends sharing from the system UI, end the recording too.
            mp.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    container.recorder.requestStop()
                }
            }, Handler(Looper.getMainLooper()))

            container.recorder.startWith(buildRecord(mp, container.recorder.rate)) {
                Handler(Looper.getMainLooper()).post { finish() }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Couldn't capture phone audio", e)
            container.message("Couldn't capture phone audio: ${e.message}")
            finish()
        }
        return START_NOT_STICKY
    }

    @SuppressLint("MissingPermission") // RECORD_AUDIO is checked before the screen asks for capture.
    @RequiresApi(Build.VERSION_CODES.Q)
    private fun buildRecord(mp: MediaProjection, rate: Int): AudioRecord {
        val config = AudioPlaybackCaptureConfiguration.Builder(mp)
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
            .addMatchingUsage(AudioAttributes.USAGE_GAME)
            .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
            // Never record the soundboard's own pads.
            .excludeUid(Process.myUid())
            .build()
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(rate)
            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
            .build()
        val minBytes = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val record = AudioRecord.Builder()
            .setAudioFormat(format)
            .setBufferSizeInBytes(maxOf(minBytes, rate / 5 * 2))
            .setAudioPlaybackCaptureConfig(config)
            .build()
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            throw IllegalStateException("Audio capture is not available on this phone")
        }
        return record
    }

    private fun finish() {
        projection?.stop()
        projection = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        projection?.stop()
        projection = null
        super.onDestroy()
    }

    private fun notification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Phone audio capture", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Shown while the soundboard records what your phone is playing"
                }
            )
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, PhoneAudioCaptureService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_capture)
            .setContentTitle("Recording phone audio")
            .setContentText("Play the sound you want to sample, then stop.")
            .setContentIntent(open)
            .addAction(0, "Stop", stop)
            .setOngoing(true)
            .setSilent(true)
            .build()
    }

    companion object {
        private const val TAG = "PhoneAudioCapture"
        private const val CHANNEL = "capture"
        private const val NOTIFICATION_ID = 7
        private const val EXTRA_RESULT_CODE = "resultCode"
        private const val EXTRA_DATA = "data"
        private const val ACTION_STOP = "com.soundboard.mobile.STOP_CAPTURE"

        val supported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

        /** The system prompt asking to "start recording or casting". */
        fun consentIntent(context: Context): Intent {
            val manager = context.getSystemService(MediaProjectionManager::class.java)
            // Android 14+: offer only "entire screen", since sharing a single app gives no audio from others.
            return if (Build.VERSION.SDK_INT >= 34) {
                manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
            } else manager.createScreenCaptureIntent()
        }

        /** Starts capturing, with the result of [consentIntent]. */
        fun start(context: Context, resultCode: Int, data: Intent) {
            val intent = Intent(context, PhoneAudioCaptureService::class.java)
                .putExtra(EXTRA_RESULT_CODE, resultCode)
                .putExtra(EXTRA_DATA, data)
            ContextCompat.startForegroundService(context, intent)
        }
    }
}
