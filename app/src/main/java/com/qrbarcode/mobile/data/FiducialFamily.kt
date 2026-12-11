package com.qrbarcode.mobile.data

import org.opencv.objdetect.Objdetect

/** Fiducial marker dictionaries that can be detected (and generated). */
enum class FiducialFamily(val label: String, val dictionaryId: Int, val size: Int) {
    APRILTAG_36H11("AprilTag 36h11", Objdetect.DICT_APRILTAG_36h11, 587),
    APRILTAG_25H9("AprilTag 25h9", Objdetect.DICT_APRILTAG_25h9, 35),
    APRILTAG_16H5("AprilTag 16h5", Objdetect.DICT_APRILTAG_16h5, 30),
    ARUCO_4X4_50("ArUco 4x4", Objdetect.DICT_4X4_50, 50),
    ARUCO_5X5_100("ArUco 5x5", Objdetect.DICT_5X5_100, 100),
    ARUCO_6X6_250("ArUco 6x6", Objdetect.DICT_6X6_250, 250),
    ARUCO_ORIGINAL("ArUco original", Objdetect.DICT_ARUCO_ORIGINAL, 1024);

    /** The marker's grid of data bits, e.g. "6×6". */
    val grid: String
        get() = when (this) {
            APRILTAG_36H11, ARUCO_6X6_250 -> "6×6"
            APRILTAG_25H9, ARUCO_5X5_100, ARUCO_ORIGINAL -> "5×5"
            APRILTAG_16H5, ARUCO_4X4_50 -> "4×4"
        }

    /** The "format" string stored with scans of this family. */
    val formatName: String get() = name

    companion object {
        fun fromFormat(format: String): FiducialFamily? = entries.firstOrNull { it.name == format }
    }
}
