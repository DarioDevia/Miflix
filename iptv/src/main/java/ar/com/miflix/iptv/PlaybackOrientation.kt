package ar.com.miflix.iptv

import android.app.Activity
import android.content.pm.ActivityInfo

object PlaybackOrientation {
    fun enter(activity:Activity) {activity.requestedOrientation=ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE}
    fun exit(activity:Activity) {activity.requestedOrientation=ActivityInfo.SCREEN_ORIENTATION_PORTRAIT}
}
