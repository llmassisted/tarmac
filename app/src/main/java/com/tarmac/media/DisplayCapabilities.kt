package com.tarmac.media

import android.content.Context
import android.hardware.display.DisplayManager
import android.view.Display

/**
 * Snapshot of display hardware capabilities used both to gate HDR/4K codec
 * configuration in [VideoPipeline] and to inform Bonjour feature-bit
 * advertisement in [com.tarmac.service.BonjourAdvertiser].
 */
data class DisplayCapabilities(
    val supportsHdr10: Boolean,
    val supports4k: Boolean,
) {
    companion object {
        private const val UHD_LONG = 3840
        private const val UHD_SHORT = 2160

        /** No-capability sentinel; safe default before the probe has run. */
        val UNKNOWN = DisplayCapabilities(supportsHdr10 = false, supports4k = false)

        fun probe(ctx: Context?): DisplayCapabilities {
            if (ctx == null) return UNKNOWN
            val dm = runCatching {
                ctx.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
            }.getOrNull() ?: return UNKNOWN
            val display = dm.getDisplay(Display.DEFAULT_DISPLAY) ?: return UNKNOWN

            @Suppress("DEPRECATION") // Needed on API 26–33.
            val supportsHdr10 = display.hdrCapabilities?.supportedHdrTypes?.any {
                it == Display.HdrCapabilities.HDR_TYPE_HDR10
            } == true

            val supports4k = display.supportedModes.any { mode ->
                (mode.physicalWidth >= UHD_LONG && mode.physicalHeight >= UHD_SHORT) ||
                    (mode.physicalWidth >= UHD_SHORT && mode.physicalHeight >= UHD_LONG)
            }

            return DisplayCapabilities(supportsHdr10 = supportsHdr10, supports4k = supports4k)
        }
    }
}
