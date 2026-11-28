package app.busarrivals

import app.busarrivals.about.Changelog
import app.busarrivals.about.Release
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ChangelogTest {
    // Unit tests run with the app module as the working directory.
    private val file = File("../changelog/CHANGELOG.md")
    private val version = Regex("versionName = \"(.*)\"").find(File("build.gradle.kts").readText())!!.groupValues[1]

    @Test fun parsesVersionsAndBulletsNewestFirst() {
        val r = Changelog.parse("# title\nintro text\n\n## 1.2.0\n- one\n- two that\n  wraps\n\n## v1.1.0\n* older\n\n## 1.0.0\n")
        assertEquals(listOf("1.2.0", "1.1.0"), r.map { it.version })
        assertEquals(listOf("one", "two that wraps"), r[0].items)
        assertEquals(listOf("older"), r[1].items)
    }

    @Test fun emptyOrJunkGivesNothingRatherThanCrashing() {
        assertEquals(emptyList<Release>(), Changelog.parse(""))
        assertEquals(emptyList<Release>(), Changelog.parse("just some words\n- a stray bullet"))
    }

    /** The guard: a version can't ship without saying what's new, because the release notes come from this file. */
    @Test fun theVersionBeingBuiltHasAnEntryAndItIsTheNewest() {
        val releases = Changelog.parse(file.readText())
        assertTrue("changelog/CHANGELOG.md has no '## $version' section", releases.any { it.version == version })
        assertEquals("the newest changelog entry should be the version being built", version, releases.first().version)
        assertTrue(releases.all { it.items.isNotEmpty() })
        assertEquals("duplicate versions in the changelog", releases.size, releases.map { it.version }.toSet().size)
    }

    @Test fun theSummaryLineBelongsToItsRelease() {
        val r = Changelog.parse("## 1.2.0\n> Faster map\n- one\n\n## 1.1.0\n- older\n> not a summary after the bullets\n")
        assertEquals("Faster map", r[0].summary)
        assertEquals(listOf("one"), r[0].items)
        assertEquals(null, r[1].summary)
    }

    /** What's new shows older releases by their summary alone, so every entry needs one. */
    @Test fun everyReleaseHasAShortSummary() {
        val missing = Changelog.parse(file.readText()).filter { it.summary.isNullOrBlank() || it.summary!!.length > 70 }.map { it.version }
        assertEquals("entries without a \"> \" summary line of 70 characters or fewer", emptyList<String>(), missing)
    }
}
