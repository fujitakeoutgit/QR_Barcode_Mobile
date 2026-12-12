// JNI bridge to the AprilTag 3 detector (https://github.com/AprilRobotics/apriltag).
// Used from com.qrbarcode.mobile.scan.AprilTagNative.

#include <jni.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>

#include "apriltag.h"
#include "tag16h5.h"
#include "tag25h9.h"
#include "tag36h10.h"
#include "tag36h11.h"
#include "tagCircle21h7.h"
#include "tagCircle49h12.h"
#include "tagCustom48h12.h"
#include "tagStandard41h12.h"
#include "tagStandard52h13.h"

// Family codes shared with AprilTagNative.kt.
enum {
    FAM_36H11 = 0,
    FAM_36H10 = 1,
    FAM_25H9 = 2,
    FAM_16H5 = 3,
    FAM_CIRCLE21H7 = 4,
    FAM_CIRCLE49H12 = 5,
    FAM_CUSTOM48H12 = 6,
    FAM_STANDARD41H12 = 7,
    FAM_STANDARD52H13 = 8,
    FAM_COUNT = 9,
};

// Floats per detection in nativeDetect's result.
#define DET_STRIDE 14

static apriltag_family_t *family_create(int code) {
    switch (code) {
        case FAM_36H11: return tag36h11_create();
        case FAM_36H10: return tag36h10_create();
        case FAM_25H9: return tag25h9_create();
        case FAM_16H5: return tag16h5_create();
        case FAM_CIRCLE21H7: return tagCircle21h7_create();
        case FAM_CIRCLE49H12: return tagCircle49h12_create();
        case FAM_CUSTOM48H12: return tagCustom48h12_create();
        case FAM_STANDARD41H12: return tagStandard41h12_create();
        case FAM_STANDARD52H13: return tagStandard52h13_create();
        default: return NULL;
    }
}

static void family_destroy(int code, apriltag_family_t *tf) {
    if (!tf) return;
    switch (code) {
        case FAM_36H11: tag36h11_destroy(tf); break;
        case FAM_36H10: tag36h10_destroy(tf); break;
        case FAM_25H9: tag25h9_destroy(tf); break;
        case FAM_16H5: tag16h5_destroy(tf); break;
        case FAM_CIRCLE21H7: tagCircle21h7_destroy(tf); break;
        case FAM_CIRCLE49H12: tagCircle49h12_destroy(tf); break;
        case FAM_CUSTOM48H12: tagCustom48h12_destroy(tf); break;
        case FAM_STANDARD41H12: tagStandard41h12_destroy(tf); break;
        case FAM_STANDARD52H13: tagStandard52h13_destroy(tf); break;
        default: break;
    }
}

typedef struct {
    apriltag_detector_t *td;
    int count;
    int codes[FAM_COUNT];
    apriltag_family_t *families[FAM_COUNT];
} handle_t;

static void handle_free(handle_t *h) {
    if (!h) return;
    if (h->td) apriltag_detector_destroy(h->td);  // also clears the families' decode tables
    for (int i = 0; i < h->count; i++) family_destroy(h->codes[i], h->families[i]);
    free(h);
}

JNIEXPORT jlong JNICALL
Java_com_qrbarcode_mobile_scan_AprilTagNative_nativeCreate(JNIEnv *env, jobject thiz, jintArray familyCodes,
                                                           jintArray bitsCorrected, jfloat decimate, jint threads) {
    (void) thiz;
    jsize n = (*env)->GetArrayLength(env, familyCodes);
    if (n <= 0 || n > FAM_COUNT || (*env)->GetArrayLength(env, bitsCorrected) != n) return 0;

    handle_t *h = calloc(1, sizeof(handle_t));
    if (!h) return 0;
    h->td = apriltag_detector_create();
    if (!h->td) {
        free(h);
        return 0;
    }
    h->td->quad_decimate = decimate < 1.0f ? 1.0f : decimate;
    h->td->quad_sigma = 0.0f;
    h->td->nthreads = threads < 1 ? 1 : threads;
    h->td->refine_edges = true;
    h->td->decode_sharpening = 0.25;
    h->td->debug = false;

    jint codes[FAM_COUNT];
    jint bits[FAM_COUNT];
    (*env)->GetIntArrayRegion(env, familyCodes, 0, n, codes);
    (*env)->GetIntArrayRegion(env, bitsCorrected, 0, n, bits);
    for (int i = 0; i < n; i++) {
        apriltag_family_t *tf = family_create(codes[i]);
        if (!tf) continue;
        int b = bits[i] < 0 ? 0 : (bits[i] > 3 ? 3 : bits[i]);
        h->codes[h->count] = codes[i];
        h->families[h->count] = tf;
        h->count++;
        apriltag_detector_add_family_bits(h->td, tf, b);
    }
    if (h->count == 0) {
        handle_free(h);
        return 0;
    }
    return (jlong) (intptr_t) h;
}

JNIEXPORT void JNICALL
Java_com_qrbarcode_mobile_scan_AprilTagNative_nativeDestroy(JNIEnv *env, jobject thiz, jlong handle) {
    (void) env;
    (void) thiz;
    handle_free((handle_t *) (intptr_t) handle);
}

// Returns DET_STRIDE floats per detection:
// family code, id, hamming, decision margin, center x, center y, then corners p0..p3 (x, y),
// in AprilTag's order (counter-clockwise as seen in the image).
JNIEXPORT jfloatArray JNICALL
Java_com_qrbarcode_mobile_scan_AprilTagNative_nativeDetect(JNIEnv *env, jobject thiz, jlong handle, jbyteArray data,
                                                           jint width, jint height, jint stride) {
    (void) thiz;
    handle_t *h = (handle_t *) (intptr_t) handle;
    if (!h || width <= 0 || height <= 0 || stride < width) return (*env)->NewFloatArray(env, 0);
    if ((*env)->GetArrayLength(env, data) < (jsize) stride * (height - 1) + width) return (*env)->NewFloatArray(env, 0);

    jbyte *buf = (*env)->GetByteArrayElements(env, data, NULL);
    if (!buf) return (*env)->NewFloatArray(env, 0);
    image_u8_t im = {.width = width, .height = height, .stride = stride, .buf = (uint8_t *) buf};
    zarray_t *dets = apriltag_detector_detect(h->td, &im);
    (*env)->ReleaseByteArrayElements(env, data, buf, JNI_ABORT);
    if (!dets) return (*env)->NewFloatArray(env, 0);

    int n = zarray_size(dets);
    jfloat *out = n > 0 ? malloc(sizeof(jfloat) * DET_STRIDE * n) : NULL;
    int written = 0;
    for (int i = 0; i < n && out; i++) {
        apriltag_detection_t *det;
        zarray_get(dets, i, &det);
        int code = -1;
        for (int k = 0; k < h->count; k++) {
            if (h->families[k] == det->family) {
                code = h->codes[k];
                break;
            }
        }
        if (code < 0) continue;
        jfloat *o = out + DET_STRIDE * written;
        o[0] = (jfloat) code;
        o[1] = (jfloat) det->id;
        o[2] = (jfloat) det->hamming;
        o[3] = det->decision_margin;
        o[4] = (jfloat) det->c[0];
        o[5] = (jfloat) det->c[1];
        for (int k = 0; k < 4; k++) {
            o[6 + k * 2] = (jfloat) det->p[k][0];
            o[7 + k * 2] = (jfloat) det->p[k][1];
        }
        written++;
    }
    apriltag_detections_destroy(dets);

    jfloatArray result = (*env)->NewFloatArray(env, DET_STRIDE * written);
    if (result && written > 0) (*env)->SetFloatArrayRegion(env, result, 0, DET_STRIDE * written, out);
    free(out);
    return result;
}

// Renders tag [id] of a family, one byte per module: 0 = black, 255 = white. Modules that are
// not part of the tag (the cut corners of circle families) are white. The result is square;
// its side is sqrt(length). Returns null for an unknown family or id.
JNIEXPORT jbyteArray JNICALL
Java_com_qrbarcode_mobile_scan_AprilTagNative_nativeRender(JNIEnv *env, jobject thiz, jint familyCode, jint id) {
    (void) thiz;
    apriltag_family_t *tf = family_create(familyCode);
    if (!tf) return NULL;
    if (id < 0 || (uint32_t) id >= tf->ncodes) {
        family_destroy(familyCode, tf);
        return NULL;
    }
    image_u8_t *im = apriltag_to_image(tf, (uint32_t) id);
    int tw = (int) tf->total_width;

    // For tags with a reversed border, modules outside the black border ring that carry no
    // data bit don't belong to the tag; leave them white instead of black.
    if (tf->reversed_border) {
        int border_start = (tw - (int) tf->width_at_border) / 2;
        int black_ring = border_start - 1;
        uint8_t *is_bit = calloc((size_t) tw * tw, 1);
        if (is_bit) {
            for (uint32_t i = 0; i < tf->nbits; i++) {
                int x = (int) tf->bit_x[i] + border_start;
                int y = (int) tf->bit_y[i] + border_start;
                if (x >= 0 && y >= 0 && x < tw && y < tw) is_bit[y * tw + x] = 1;
            }
            for (int y = 0; y < tw; y++) {
                for (int x = 0; x < tw; x++) {
                    int ring = x;
                    if (y < ring) ring = y;
                    if (tw - 1 - x < ring) ring = tw - 1 - x;
                    if (tw - 1 - y < ring) ring = tw - 1 - y;
                    if (ring < black_ring && !is_bit[y * tw + x]) im->buf[y * im->stride + x] = 255;
                }
            }
            free(is_bit);
        }
    }

    jbyteArray result = (*env)->NewByteArray(env, tw * tw);
    if (result) {
        for (int y = 0; y < tw; y++) {
            (*env)->SetByteArrayRegion(env, result, y * tw, tw, (const jbyte *) (im->buf + y * im->stride));
        }
    }
    image_u8_destroy(im);
    family_destroy(familyCode, tf);
    return result;
}
