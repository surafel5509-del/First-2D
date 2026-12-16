package dev.first2d.engine

import dev.first2d.engine.save.SaveData
import dev.first2d.engine.save.SaveStore
import kotlin.test.*

class SaveDataTest {
    private fun assertRejected(block: () -> Unit) = assertFailsWith<IllegalArgumentException>(block = block)

    @Test fun typedEntriesRoundTripThroughTheLineFormat() {
        val save = SaveData.EMPTY.with("coins", 12f).with("open", true).with("hero", "Ada\nLovelace\\")
        assertEquals(3, save.size)
        assertTrue(save.has("coins")); assertFalse(save.has("missing"))
        assertEquals(12f, save.number("coins")); assertEquals(0f, save.number("missing")); assertEquals(-1f, save.number("missing", -1f))
        assertTrue(save.flag("open")); assertFalse(save.flag("missing")); assertTrue(save.flag("missing", true))
        assertEquals("Ada\nLovelace\\", save.text("hero")); assertEquals("", save.text("missing")); assertEquals("?", save.text("missing", "?"))
        // Values only read back as their own type.
        assertEquals(0f, save.number("hero")); assertFalse(save.flag("coins")); assertEquals("n", save.text("coins", "n"))
        assertEquals(SaveData.VERSION, 1)
        val text = save.encode()
        assertTrue(text.startsWith("first2d-save:1\n")); assertEquals(4, text.lineSequence().count { it.isNotEmpty() })
        assertEquals("coins=n:12.0", text.lineSequence().elementAt(1)); assertEquals("open=b:1", text.lineSequence().elementAt(2))
        val back = SaveData.decode(text)
        assertEquals(save, back); assertEquals(text, back.encode())
        assertEquals(SaveData.EMPTY, SaveData.decode("first2d-save:1\n"), "the header alone is an empty save")
        assertEquals(SaveData.EMPTY, SaveData.decode("first2d-save:1"), "a missing final newline is tolerated")
        assertEquals(SaveData.EMPTY, SaveData.decode("first2d-save:1\n\n"), "blank lines are skipped")
    }

    @Test fun updatesAreImmutableAndRemoveKeys() {
        val base = SaveData.EMPTY.with("coins", 1f)
        val grown = base.with("coins", 2f).with("gems", 3f)
        assertEquals(1f, base.number("coins"), "the original is untouched"); assertEquals(1, base.size)
        assertEquals(2, grown.size); assertEquals(2f, grown.number("coins"), "overwrites do not grow the store")
        val trimmed = grown.without("coins")
        assertEquals(1, trimmed.size); assertFalse(trimmed.has("coins")); assertEquals(3f, trimmed.number("gems"))
        assertEquals(2, grown.size, "without() copies")
        assertEquals(grown, grown.without("nothing"))
        val tiny = SaveData.EMPTY.with("neg", -2.5f).with("big", 1e9f)
        assertEquals(-2.5f, tiny.number("neg")); assertEquals(1e9f, tiny.number("big"))
        assertEquals(0.5f, SaveData.decode(tiny.with("half", .5f).encode()).number("half"))
    }

    @Test fun badKeysNumbersAndTextAreRejected() {
        for (key in listOf("Bad", "a-b", "", "a".repeat(33), "with space", "é", "a.b")) {
            assertFalse(SaveData.isValidKey(key), key)
            assertRejected { SaveData.EMPTY.with(key, 1f) }
        }
        assertTrue(SaveData.isValidKey("a".repeat(32))); assertTrue(SaveData.isValidKey("level_2"))
        assertEquals(1, SaveData.EMPTY.with("a".repeat(32), 1f).size)
        assertRejected { SaveData.EMPTY.with("n", Float.NaN) }
        assertRejected { SaveData.EMPTY.with("n", Float.POSITIVE_INFINITY) }
        assertRejected { SaveData.EMPTY.with("n", 1.5e9f) }
        assertRejected { SaveData.EMPTY.with("t", "a".repeat(SaveData.MAX_VALUE + 1)) }
        assertRejected { SaveData.EMPTY.with("t", "a\u0000b") }
        assertRejected { SaveData.EMPTY.with("t", "tab\there") }
        assertEquals(SaveData.MAX_VALUE, SaveData.EMPTY.with("t", "x".repeat(SaveData.MAX_VALUE)).text("t").length)
        assertEquals("two\nlines", SaveData.EMPTY.with("t", "two\nlines").text("t"), "newlines are the one allowed control character")
    }

    @Test fun corruptOrForeignBlobsAreRejected() {
        assertRejected { SaveData.decode("") }
        assertRejected { SaveData.decode("coins=12") }
        assertRejected { SaveData.decode("first2d-save:\n") }
        assertRejected { SaveData.decode("first2d-save:x\n") }
        assertRejected { SaveData.decode("first2d-save:0\n") }
        assertRejected { SaveData.decode("first2d-save:2\ncoins=n:1\n") }
        assertRejected { SaveData.decode("first2d-save:1\nBad=n:1\n") }
        assertRejected { SaveData.decode("first2d-save:1\nnonsense\n") }
        assertRejected { SaveData.decode("first2d-save:1\n=n:1\n") }
        assertRejected { SaveData.decode("first2d-save:1\na=1\n") }
        assertRejected { SaveData.decode("first2d-save:1\na=n:abc\n") }
        assertRejected { SaveData.decode("first2d-save:1\na=n:NaN\n") }
        assertRejected { SaveData.decode("first2d-save:1\na=b:2\n") }
        assertRejected { SaveData.decode("first2d-save:1\na=s:one\\two\n") }
        assertRejected { SaveData.decode("first2d-save:1\na=s:tail\\\n") }
        assertRejected { SaveData.decode("first2d-save:1\na=" + "s:x".repeat(300) + "\n") }
        assertRejected { SaveData.decode("first2d-save:1\n" + "x".repeat(SaveData.MAX_CHARS + 200)) }
        assertRejected { SaveData.decode("x".repeat(SaveData.MAX_CHARS + 129)) }
        assertEquals("a\\b\nc", SaveData.decode("first2d-save:1\nt=s:a\\\\b\\nc\n").text("t"))
        // A repeated key keeps the last value, as a store overwriting it would.
        assertEquals(2f, SaveData.decode("first2d-save:1\nn=n:1\nn=n:2\n").number("n"))
    }

    @Test fun storesAreBoundedByKeysAndCharacters() {
        var save = SaveData.EMPTY
        repeat(SaveData.MAX_KEYS) { save = save.with("k$it", it.toFloat()) }
        assertEquals(SaveData.MAX_KEYS, save.size)
        assertEquals(SaveData.MAX_KEYS, SaveData.decode(save.encode()).size)
        assertRejected { save.with("overflow", 1f) }
        assertEquals(99f, save.with("k99", 99f).number("k99"), "rewriting at the cap is fine")
        var bulky = SaveData.EMPTY
        var keys = 0
        val error = assertFailsWith<IllegalArgumentException> {
            while (true) { bulky = bulky.with("long$keys", "x".repeat(200)); keys++ }
        }
        assertTrue(error.message!!.contains("characters"), error.message)
        assertTrue(keys in 30..40, "ran out of room after $keys long values")
        assertTrue(bulky.encode().length <= SaveData.MAX_CHARS)
        assertEquals(SaveData.MAX_KEYS, 128); assertEquals(SaveData.MAX_CHARS, 8_192)
        val crowded = buildString { append("first2d-save:1\n"); repeat(SaveData.MAX_KEYS + 1) { append("k$it=n:1\n") } }
        assertRejected { SaveData.decode(crowded) }
    }

    @Test fun storeTracksModificationsAndLoadsSnapshots() {
        val store = SaveStore()
        assertFalse(store.modified); assertEquals(0L, store.writes); assertEquals(0, store.data.size)
        assertTrue(store.setNumber("coins", 3f)); assertTrue(store.modified); assertEquals(1L, store.writes)
        assertEquals(3f, store.number("coins")); assertEquals(0f, store.number("gems"))
        val saved = store.snapshot()
        assertFalse(store.modified, "the host acknowledged the write"); assertTrue(saved.startsWith("first2d-save:1\n"))
        assertFalse(store.setNumber("Bad Key", 1f)); assertFalse(store.setFlag("Bad Key", true)); assertFalse(store.setText("t", "a\u0001"))
        assertFalse(store.setNumber("nan", Float.NaN))
        assertEquals(1L, store.writes, "rejected writes do not count"); assertFalse(store.modified)
        assertTrue(store.setFlag("open", true)); assertTrue(store.setText("name", "Ada")); assertTrue(store.erase("name"))
        assertEquals(4L, store.writes); assertFalse(store.data.has("name")); assertEquals("", store.text("name"))
        assertTrue(store.modified)
        val fresh = SaveStore(SaveData.EMPTY.with("gems", 9f))
        assertEquals(9f, fresh.number("gems"))
        assertTrue(fresh.load(store.snapshot())); assertFalse(fresh.modified)
        assertEquals(3f, fresh.number("coins")); assertTrue(fresh.flag("open")); assertEquals(0f, fresh.number("gems"), "loading replaces everything")
        assertFalse(fresh.load("junk")); assertFalse(fresh.modified)
        assertEquals(3f, fresh.number("coins"), "a failed load keeps the previous data")
        fresh.clear(); assertEquals(0, fresh.data.size); assertTrue(fresh.modified)
        assertEquals("first2d-save:1\n", fresh.snapshot()); assertFalse(fresh.modified)
    }
}
