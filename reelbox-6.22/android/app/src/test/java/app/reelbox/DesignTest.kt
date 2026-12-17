package app.reelbox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DesignTest {
    @Test fun idsAreUnique() = assertEquals(DESIGNS.size, DESIGNS.map { it.id }.toSet().size)
    @Test fun unknownFallsBackToMaterial3() = assertEquals("m3", designOf("nope").id)
    @Test fun expressiveIsRegistered() = assertTrue(designOf("expressive").expressive)
    @Test fun everyDesignBuildsBothSchemes() = DESIGNS.forEach { it.scheme(true); it.scheme(false) }
}
