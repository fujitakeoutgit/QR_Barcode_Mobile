package com.qrbarcode.mobile.util

import org.opencv.android.OpenCVLoader

object OpenCvState {
    @Volatile
    var ready: Boolean = false
        private set

    fun init() {
        ready = try {
            OpenCVLoader.initLocal()
        } catch (t: Throwable) {
            false
        }
    }
}
