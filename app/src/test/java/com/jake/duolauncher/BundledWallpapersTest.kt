package com.jake.duolauncher

import com.jake.duolauncher.appearance.BundledWallpapers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class BundledWallpapersTest {
    @Test fun readsSectionsInOrderAndSkipsWhatIsMissing() {
        val sections = BundledWallpapers.parse("""{"sections":[{"title":"Featured","ids":["b","a","zz","b"]},{"title":"Empty","ids":["zz"]},{"title":"","ids":["a"]}],
            "wallpapers":[{"id":"a","title":"Alpha","file":"a.webp","light":true},{"id":"b","title":"","file":"b.png"}]}""")
        assertEquals(listOf("Featured", "Wallpapers"), sections.map { it.title })
        assertEquals(listOf("b", "a"), sections[0].wallpapers.map { it.id })
        assertEquals("b", sections[0].wallpapers[0].title)
        assertTrue(sections[0].wallpapers[1].light)
    }

    @Test fun refusesNamesThatAreNotPlainFiles() {
        val sections = BundledWallpapers.parse("""{"sections":[{"title":"S","ids":["../x","ok","bad"]}],
            "wallpapers":[{"id":"../x","file":"x.webp"},{"id":"ok","file":"ok.webp"},{"id":"bad","file":"../../bad.webp"},{"id":"exe","file":"exe.sh"}]}""")
        assertEquals(listOf("ok"), sections.single().wallpapers.map { it.id })
    }

    @Test fun rubbishGivesNothing() {
        assertTrue(BundledWallpapers.parse("not json").isEmpty())
        assertTrue(BundledWallpapers.parse("{}").isEmpty())
    }

    /** The index the app ships names only pictures that are there, each with its thumbnail. */
    @Test fun theShippedIndexMatchesTheShippedFiles() {
        val dir = sequenceOf("src/main/assets/wallpapers", "app/src/main/assets/wallpapers").map(::File).first { it.isDirectory }
        val sections = BundledWallpapers.parse(File(dir, "index.json").readText())
        assertTrue(sections.size >= 4)
        assertEquals("Featured", sections.first().title)
        val all = sections.flatMap { it.wallpapers }.distinctBy { it.id }
        assertTrue(all.size >= 30)
        all.forEach {
            assertTrue("full ${it.file}", File(dir, "full/${it.file}").isFile)
            assertTrue("thumb ${it.id}", File(dir, "thumb/${it.id}.webp").isFile)
        }
        // Nothing shipped that the index does not name.
        assertEquals(all.map { it.file }.toSet(), File(dir, "full").list()!!.toSet())
        assertTrue(all.none { it.id == "coil" || it.id == "moss" })
    }
}
