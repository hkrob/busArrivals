package app.busarrivals

import app.busarrivals.data.Company
import app.busarrivals.data.FavRoute
import app.busarrivals.data.FavStop
import app.busarrivals.data.Favourites
import app.busarrivals.data.Names
import app.busarrivals.data.Stop
import app.busarrivals.data.StopLink
import app.busarrivals.data.StopMerge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/** The web app's favourites.test.ts. */
class FavouritesTest {
    private fun fav(co: Company, id: String, label: String? = null) = FavStop(co, id, Names(id, ""), 22.3, 114.17, label)
    private fun kmb(id: String, label: String? = null) = fav(Company.KMB, id, label)
    // K1 and C1 are one shared stand, shown as Citybus's stop.
    private val shown = { f: FavStop -> if (f.id == "K1") "CTB:C1" else f.key }
    private val list = listOf(kmb("A"), kmb("K1"), kmb("B"), fav(Company.CTB, "C1"))
    private fun ids(l: List<FavStop>) = l.map { it.id }

    @Test fun namesAreOneTrimmedLineOfAtMost40Characters() {
        assertEquals("Home stop", Favourites.cleanLabel("  Home \n stop "))
        assertNull(Favourites.cleanLabel(" \n "))
        assertEquals("家".repeat(40), Favourites.cleanLabel("家".repeat(50)))
        assertEquals("🚌".repeat(40), Favourites.cleanLabel("🚌".repeat(41)))
    }

    @Test fun aSharedStandSavedAsTwoFavouritesIsOneRowAndMovesAsOne() {
        assertEquals(listOf("A", "K1", "B"), ids(Favourites.stopRows(list, shown)))
        assertEquals(listOf("A", "B", "K1", "C1"), ids(Favourites.moveStop(list, "KMB:B", -1, shown)))
        assertEquals(listOf("K1", "C1", "A", "B"), ids(Favourites.moveStop(list, "KMB:K1", -1, shown)))
        assertEquals(listOf("A", "B", "K1", "C1"), ids(Favourites.moveStop(list, "KMB:K1", 1, shown)))
    }

    @Test fun nothingMovesPastEitherEnd() {
        assertSame(list, Favourites.moveStop(list, "KMB:A", -1, shown))
        assertSame(list, Favourites.moveStop(list, "KMB:B", 1, shown))
        assertSame(list, Favourites.moveStop(list, "KMB:gone", 1, shown))
    }

    @Test fun aNameGoesToBothHalvesOfASharedStandAndAnEmptyOneTakesItAway() {
        val named = Favourites.labelStop(list, "KMB:K1", " Work ", shown)
        assertEquals(listOf(null, "Work", null, "Work"), named.map { it.label })
        assertEquals(list, Favourites.labelStop(named, "KMB:K1", "", shown))
        assertEquals("Work", Favourites.stopRows(listOf(kmb("K1"), fav(Company.CTB, "C1", "Work")), shown)[0].label)
    }

    @Test fun aBusIsNamedByItsOwnKey() {
        fun r(route: String) = FavRoute(Company.KMB, route, "O", 1, Names("X", ""), kmb("A"))
        assertEquals(listOf(null, "To work"), Favourites.labelRoute(listOf(r("1"), r("2")), r("2").key, "To work").map { it.label })
    }

    @Test fun undoingARemovalPutsItBackInItsPlaceWithItsName() {
        val before = listOf(kmb("A"), kmb("B", "Home"), kmb("C"))
        assertEquals(before + kmb("D"), Favourites.restored(before, listOf(before[0], before[2], kmb("D"))) { it.key })
    }

    @Test fun aNameSurvivesItsStopBeingMergedIntoAnother() {
        val merged = Stop(Company.KMB, "A", Names("A", ""), 22.3, 114.17, listOf("B"))
        val find = { k: String -> merged.takeIf { k == "KMB:A" || k == "KMB:B" } }
        assertEquals(listOf(kmb("A", "Home")), StopMerge.migrate(listOf(kmb("B", "Home")), emptyList(), find)!!.first)
        assertEquals(listOf(kmb("A", "Home")), StopMerge.migrate(listOf(kmb("A"), kmb("B", "Home")), emptyList(), find)!!.first)
    }

    @Test fun aLinkOpensTheStopItWasMadeFor() {
        assertEquals("https://bus.robcloud.org/stop/KMB/18492910339410B1", StopLink.of(Stop(Company.KMB, "18492910339410B1", Names("", ""), 0.0, 0.0)))
        assertEquals("KMB:18492910339410B1", StopLink.key("/stop/KMB/18492910339410B1"))
        assertEquals("CTB:001234", StopLink.key("/stop/CTB/001234/"))
        for (p in listOf(null, "/stop/", "/stop/KMB", "/stop/NLB/12", "/stop/KMB/1/2", "/stop/KMB/<b>")) assertNull(StopLink.key(p))
    }
}
