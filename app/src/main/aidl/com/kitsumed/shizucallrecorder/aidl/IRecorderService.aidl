package com.kitsumed.shizucallrecorder.aidl;

import android.os.ParcelFileDescriptor;

/** Binder contract implemented by the privileged (UID 2000 shell) user service. */
interface IRecorderService {
    /** Reserved by Shizuku. Must be the first method and must exit the process. */
    void destroy() = 16777114;

    /** Silently grants runtime permissions and battery exemption for this package. */
    int initialize(String packageName) = 1;

    /** Starts uplink + downlink capture into the app-owned MPEG-4/AAC descriptor. */
    boolean startRecording(in ParcelFileDescriptor output, int bitRate, int sampleRate) = 2;

    /** Stops capture and finalises the file. */
    void stopRecording() = 3;

    boolean isRecording() = 4;
}
