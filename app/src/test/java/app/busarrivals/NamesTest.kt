package app.busarrivals

import app.busarrivals.data.Lang
import app.busarrivals.data.Names
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NamesTest {
    private val n = Names("PEKING ROAD", "北京道")

    @Test fun singleLanguage() {
        assertEquals("Peking Road", n.of(Lang.En))
        assertEquals("北京道", n.of(Lang.Tc))
        assertNull(n.extra(Lang.En))
        assertNull(n.extra(Lang.Tc))
        assertEquals("北京道", n.main(Lang.Tc))
    }

    @Test fun both() {
        assertEquals("Peking Road", n.main(Lang.Both))
        assertEquals("北京道", n.extra(Lang.Both))
        assertEquals("Peking Road 北京道", n.of(Lang.Both))
    }

    @Test fun bothWithOneMissingOrSame() {
        assertEquals("北京道", Names("", "北京道").of(Lang.Both))
        assertNull(Names("", "北京道").extra(Lang.Both))
        assertEquals("A1", Names("A1", "").of(Lang.Both))
        assertNull(Names("A1", "A1").extra(Lang.Both))
    }
}
