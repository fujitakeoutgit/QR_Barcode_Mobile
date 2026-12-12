package com.qrbarcode.mobile.data

import org.opencv.objdetect.Objdetect

/** Which library detects (and draws) a tag family. */
enum class TagEngine { APRILTAG, ARUCO }

/**
 * Fiducial marker families that can be detected and generated.
 *
 * AprilTag families use the AprilTag 3 library; [code] is its family code (see apriltag_jni.c).
 * ArUco families use OpenCV; [code] is the OpenCV dictionary id.
 *
 * Enum names are stored with scans, so existing names must not change.
 */
enum class FiducialFamily(
    val label: String,
    val engine: TagEngine,
    val code: Int,
    /** Number of distinct IDs. */
    val size: Int,
    /** Size shown under a detected tag. */
    val grid: String,
    val defaultOn: Boolean = false,
    /** Short note shown in the formats list, e.g. a warning about false detections. */
    val note: String? = null,
    /** AprilTag: how many bit errors a read may correct. Fewer means fewer false detections. */
    val bitsCorrected: Int = 2,
    /** AprilTag: minimum decision margin (contrast of the decoded bits) to accept a read. */
    val minMargin: Float = 35f,
    /** ArUco: families with the same bit grid, where a larger set contains the smaller ones. */
    val arucoGroup: Int = 0,
) {
    // AprilTag 3
    APRILTAG_36H11("AprilTag 36h11", TagEngine.APRILTAG, 0, 587, "6×6", defaultOn = true, note = "The most common AprilTag family"),
    APRILTAG_STANDARD41H12("AprilTag Standard41h12", TagEngine.APRILTAG, 7, 2115, "41 bits", defaultOn = true, note = "Recommended AprilTag 3 family"),
    APRILTAG_STANDARD52H13("AprilTag Standard52h13", TagEngine.APRILTAG, 8, 48714, "52 bits", defaultOn = true),
    APRILTAG_CIRCLE49H12("AprilTag Circle49h12", TagEngine.APRILTAG, 5, 65535, "49 bits", defaultOn = true),
    APRILTAG_CUSTOM48H12("AprilTag Custom48h12", TagEngine.APRILTAG, 6, 42211, "48 bits", defaultOn = true),
    APRILTAG_36H10("AprilTag 36h10", TagEngine.APRILTAG, 1, 2320, "6×6"),
    APRILTAG_25H9("AprilTag 25h9", TagEngine.APRILTAG, 2, 35, "5×5", bitsCorrected = 1, minMargin = 45f),
    APRILTAG_CIRCLE21H7(
        "AprilTag Circle21h7", TagEngine.APRILTAG, 4, 38, "21 bits",
        note = "Small family: more false detections", bitsCorrected = 0, minMargin = 60f,
    ),
    APRILTAG_16H5(
        "AprilTag 16h5", TagEngine.APRILTAG, 3, 30, "4×4",
        note = "Small family: frequent false detections", bitsCorrected = 0, minMargin = 60f,
    ),

    // ArUco (OpenCV)
    ARUCO_4X4_50("ArUco 4x4 (50)", TagEngine.ARUCO, Objdetect.DICT_4X4_50, 50, "4×4", defaultOn = true, arucoGroup = 4),
    ARUCO_4X4_1000("ArUco 4x4 (1000)", TagEngine.ARUCO, Objdetect.DICT_4X4_1000, 1000, "4×4", note = "More IDs, more false detections", arucoGroup = 4),
    ARUCO_5X5_100("ArUco 5x5 (100)", TagEngine.ARUCO, Objdetect.DICT_5X5_100, 100, "5×5", arucoGroup = 5),
    ARUCO_5X5_1000("ArUco 5x5 (1000)", TagEngine.ARUCO, Objdetect.DICT_5X5_1000, 1000, "5×5", arucoGroup = 5),
    ARUCO_6X6_250("ArUco 6x6 (250)", TagEngine.ARUCO, Objdetect.DICT_6X6_250, 250, "6×6", arucoGroup = 6),
    ARUCO_6X6_1000("ArUco 6x6 (1000)", TagEngine.ARUCO, Objdetect.DICT_6X6_1000, 1000, "6×6", arucoGroup = 6),
    ARUCO_7X7_1000("ArUco 7x7 (1000)", TagEngine.ARUCO, Objdetect.DICT_7X7_1000, 1000, "7×7", arucoGroup = 7),
    ARUCO_ORIGINAL("ArUco original", TagEngine.ARUCO, Objdetect.DICT_ARUCO_ORIGINAL, 1024, "5×5"),
    ARUCO_MIP_36H12("ArUco MIP 36h12", TagEngine.ARUCO, Objdetect.DICT_ARUCO_MIP_36h12, 250, "6×6");

    /** Families that produce false detections easily; only used when turned on. */
    val errorProne: Boolean
        get() = this == APRILTAG_16H5 || this == APRILTAG_CIRCLE21H7 || this == ARUCO_4X4_1000

    /** The "format" string stored with scans of this family. */
    val formatName: String get() = name

    companion object {
        fun fromFormat(format: String): FiducialFamily? = entries.firstOrNull { it.name == format }

        fun fromAprilCode(code: Int): FiducialFamily? =
            entries.firstOrNull { it.engine == TagEngine.APRILTAG && it.code == code }

        val defaults: Set<String> = entries.filter { it.defaultOn }.map { it.name }.toSet()

        /** Families turned on by default when AprilTag 3 support was added (for existing installs). */
        val addedInV2: Set<String> = setOf(
            APRILTAG_STANDARD41H12, APRILTAG_STANDARD52H13, APRILTAG_CIRCLE49H12, APRILTAG_CUSTOM48H12,
        ).map { it.name }.toSet()
    }
}
