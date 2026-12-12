# Libraries used here (CameraX, ML Kit, ZXing) ship their own consumer rules.
# OpenCV's JNI layer looks up its Java classes/fields by name.
-keep class org.opencv.** { *; }

# The AprilTag JNI bridge is looked up by class and method name.
-keep class com.qrbarcode.mobile.scan.AprilTagNative {
    native <methods>;
}
