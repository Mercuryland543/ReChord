package com.music.bitchord.playback

import kotlinx.serialization.Serializable

/** An output the listener would recognise as the same one the next time it is connected. */
data class SoundDevice(
    /** What its settings are filed under. Unlike Android's device id, it survives a reconnect. */
    val key: String,
    val kind: AudioRouting.Kind,
    /** What it calls itself; blank for those with no name of their own. */
    val name: String,
) {
    companion object {
        /**
         * Android names a DAC differently from Direct USB, so one is known by its USB ids ([usbIds]).
         * Wired headphones say nothing about themselves: they all share one entry.
         */
        fun of(kind: AudioRouting.Kind, name: String, usbIds: Pair<Int, Int>? = null): SoundDevice? {
            val label = name.trim()
            val key = when (kind) {
                AudioRouting.Kind.PHONE -> "phone"
                AudioRouting.Kind.WIRED -> "wired"
                AudioRouting.Kind.USB -> usbIds?.let { (vendor, product) -> "usb:$vendor:$product" } ?: "usb"
                AudioRouting.Kind.BLUETOOTH -> "bluetooth:$label"
                AudioRouting.Kind.HDMI -> "hdmi"
                // A car or another unknown route.
                AudioRouting.Kind.OTHER -> return null
            }
            val named = kind == AudioRouting.Kind.USB || kind == AudioRouting.Kind.BLUETOOTH
            return SoundDevice(key, kind, if (named) label else "")
        }
    }
}

/** What an output remembers. */
@Serializable
data class DeviceSound(
    /** Its own sound, or null while it uses the general one. */
    val profile: SoundProfile? = null,
    /** Plays everything as released: no equaliser, effects or volume levelling. Keeps [profile] for later. */
    val original: Boolean = false,
    /** The measured correction for the headphones on this output, under any sound it is heard with. */
    val headphones: HeadphoneCorrection? = null,
) {
    /** Whether it is heard with anything but the general sound. The correction is not part of that. */
    val hasOwnSound: Boolean get() = original || profile != null
}
