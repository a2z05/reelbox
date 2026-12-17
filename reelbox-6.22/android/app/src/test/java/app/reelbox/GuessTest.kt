package app.reelbox

import org.junit.Assert.assertEquals
import org.junit.Test

class GuessTest {
    @Test fun tiktokByName() = assertEquals("TikTok", guess("Movies/", "tiktok_123.mp4"))
    @Test fun cameraByFolder() = assertEquals("Camera", guess("DCIM/Camera/", "VID_20260101.mp4"))
    @Test fun whatsapp() = assertEquals("WhatsApp", guess("Movies/WhatsApp Video/", "VID-20260101-WA0001.mp4"))
    @Test fun unknown() = assertEquals("Other", guess("Movies/", "clip.mp4"))
}
