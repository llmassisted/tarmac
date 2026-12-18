# Tarmac mirroring review · December 18, 2026

Reviewed v1.0.26 and compared the affected paths with v1.0.25. Both versions reportedly freeze picture and sound after 30–35 seconds of screen mirroring. The TV was unavailable over ADB. No specific 30-second timer or on-device trigger has been confirmed.

## Findings by impact

| Priority | Finding and evidence | v1.0.27 change or remaining work |
| --- | --- | --- |
| High | In `raop.c`, any new RTSP control socket with CSeq could take over the receiver. With `nohold` enabled, even OPTIONS destroyed the existing connection, which owns both audio and video workers. A host test failed on this path before the fix. | Wait for RTSP SETUP before taking ownership. Verify on the affected network. A second SETUP can still take over. |
| High | Every accepted socket launched mirroring and every close signaled idle. A discovery probe could hide pairing or close the mirror three seconds later. Combined audio and video teardown handled only audio. | Bind the activity and wake lock to mirror stream 110. Handle both stream types, and suppress duplicate end notifications. |
| High | During the three-second grace period a new sender could feed its first keyframe to the previous decoder. Service restart could also leave a reused activity detached. | Detach on idle, drain buffered frames in order and rebuild the pipeline on a new intent. Test rapid reconnect and resolution changes. |
| High | Video recovery counted lifetime submissions and elapsed silence. A static desktop could trigger a reset on the first frame back. Overflow could skip the check entirely. | Check for sustained incoming traffic without output before queueing. Exclude hardware tunneling from the ordinary output callback test. Real decoder errors still request recovery. A reset needs a fresh keyframe. |
| High | Direct AirPlay Video is disabled in `raop_init`. JNI never enables the hls option. The playlist removal callback used in `http_handlers.h` is missing. | Keep disabled. Before enabling, implement and test playlist lifecycle, local HTTP playback, repeated play intents, pause/seek and disconnect. Screen mirroring uses a separate path. |
| Medium | Wi-Fi capability updates caused repeated JmDNS shutdown and registration, even if the interface address stayed constant. | React to IPv4 address changes and network loss. Test roaming and Ethernet. Discovery still binds one interface, preferring Wi-Fi. |
| Medium | Forcing HEVC on AVC input could repeat stop/start for every frame. HDR mode could apply HDR colors to SDR content. | Use the actual codec. Remove the incompatible override. Apply static HDR configuration only when metadata is present. Display resolution alone cannot establish decoder throughput. |
| Medium | Audio and video workers could finish without a join. Interrupted receives and reports could leak memory, and failed codec startup could leak decoders or threads. | Join on teardown, close abandoned sockets, free pending buffers and reports, and release failed decoders. Check resource use over long sessions. |
| Medium | AudioTrack writes still block the receive worker. The audio buffer setting is read at track creation, so changing it may require a service restart. | Count bytes actually written and release output buffers on failure. Measure underruns and time in writes before redesigning buffering. |
| Medium | The initial PIN can change when native pairing begins. The TV must display the current pairing challenge. | Confirm first pairing, wrong PIN, saved device, and reconnect on hardware. Do not collect PINs in diagnostic reports. |

## Verification and reproduction

Run `bash native/tests/run-session-test.sh` with a host C compiler and OpenSSL 3 (set OPENSSL_PREFIX if needed). The test registers an in-memory owner, sends real requests through the RTSP parser and dispatcher on secondary connections, then checks that only the owner’s TEARDOWN ends the session. It does not negotiate encrypted media.

Run `./gradlew :app:testDebugUnitTest :app:lintDebug :app:lintVitalRelease :app:assembleRelease`. The detector tests simulate a minute of moving video, a long quiet desktop, a blocked decoder and a gap during backlog. They do not exercise MediaCodec hardware.

## v1.0.28 follow-up

On the Sony KD-43X74, only received frames continued increasing. Of 2,200 arrivals, 619 reached the codec, 618 were output, 267 were counted as discarded, and the decoder reset once without reporting an error. Version 1.0.27 did not count frames rejected while waiting for the next keyframe after a reset.

The earlier fixture had an IDR every second, masking indefinite waits. The new Android test uses a 2,200-frame AVC clip with one IDR and a burst of 82 submissions starting at frame index 619. The older implementation failed during startup with one reset and no output. On v1.0.28 all 2,200 frames reached the decoder. At the final sample it had released 1,371 frames for display and skipped 826 presentations, with three still pending and no compressed frame drops, resets or errors. The emulator clock jumped near the end, so this measures progress, not throughput. The quick reconnect also passed.

When the codec queue fills, the video receive thread now waits for decoder capacity. This can increase latency under sustained load. The display can skip stale decoded output without losing the references required for the next frame. A genuinely failed decoder can still require a fresh keyframe or reconnect. Physical TV and audio verification remain outstanding.

## v1.0.27 emulator results

A temporary Android 16 phone emulator initially rejected AudioTrack creation. The receiver now retries unavailable audio output while media arrives and keeps video and discovery available. The signed v1.0.27 APK installed over v1.0.26, started the foreground service, advertised both Bonjour records and answered RTSP OPTIONS without activating mirroring.

Run the Android test on a dedicated emulator with the debug build and `./gradlew :app:connectedDebugAndroidTest`. It feeds a locally generated 640×360 H.264 test pattern into the Java callback at 30 fps. It bypasses the network, pairing, decryption and audio. During a 65-second run the emulator reported 1,382 output buffer releases and 538 drops from 1,950 incoming frames, with 30 remaining in flight at the last sample. Output progressed at every five-second checkpoint. There were no resets or decoder errors. A second five-second session started after a 500 ms disconnect.

The emulator's Goldfish decoder took about 2.4 seconds to configure. The test catches up to the original timeline, so late submissions can arrive in bursts. The receiver discards its video backlog after 31 queued frames and waits for a keyframe. Drops also occurred later. These results establish liveness on this emulator, with no guarantee of smooth output or end-to-end AirPlay performance.

## On-TV checks

1. Install signed v1.0.27 over v1.0.26. Use the same TV, sender, network and media as before. Mirror continuous motion and sound for at least two minutes. Press the remote’s center button to toggle counters.
2. Compare the overlay before and after the usual freeze. If video received and audio input both stop advancing during moving content, inspect the sender, connection and native workers first. If received advances but output stops, inspect decoder submissions, drops and resets. Output counts are buffer releases, not proof of physical display. Tunneled playback may omit output callbacks.
3. Keep a static desktop for 40 seconds and resume motion. Disconnect and reconnect within three seconds, then after ten seconds. Check both sound and picture. Repeat in extended display mode.
4. Test a second device browsing receivers without connecting. Check that the first session survives. Then deliberately switch senders and verify ownership transfers.
5. Repeat over Ethernet and Wi-Fi. Include a 30-minute session, screen sleep/wake, and a 4K/HDR source on supported hardware. Capture `adb shell dumpsys activity service com.tarmac/.service.TarmacService` before and during any freeze.

## Miracast feasibility

Samsung Smart View mirroring and wireless DeX are both relevant clients. First establish whether the target TV can advertise a Wi-Fi Display sink. Android's [setWfdInfo](https://developer.android.com/reference/android/net/wifi/p2p/WifiP2pManager#setWfdInfo(android.net.wifi.p2p.WifiP2pManager.Channel,%20android.net.wifi.p2p.WifiP2pWfdInfo,%20android.net.wifi.p2p.WifiP2pManager.ActionListener)) requires CONFIGURE_WIFI_DISPLAY. The [platform manifest](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/core/res/AndroidManifest.xml#6395) restricts that permission to platform or recognized signers. Ordinary sideloading provides no such grant.

If firmware offers a supported receiver interface, test discovery with a Galaxy device before investing in the protocol. The app could reuse the TV surface, decoder and diagnostics. New work includes Wi-Fi Direct group handling, Wi-Fi Display negotiation, media transport and demultiplexing, clock recovery, audio formats and reconnect handling. Treat protected playback as separate scope. A TV with a built-in Miracast receiver can already handle these clients independently of Tarmac.
