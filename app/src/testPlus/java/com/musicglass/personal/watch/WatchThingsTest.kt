package com.musicglass.personal.watch

import androidx.test.core.app.ApplicationProvider
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WatchThingsTest {
    private val store = WatchStore(ApplicationProvider.getApplicationContext(), null)
    @After fun close() = store.close()

    @Test fun eachIsFoundUnderItsKindItsNameAndItsOwner() {
        store.keep("a", ThingKind.Mark, "v1|5000", 1) { put("note", "one") }; store.keep("a", ThingKind.Mark, "v1|9000", 2) { put("note", "two") }; store.keep("a", ThingKind.Mark, "v2|1", 3) { put("note", "x") }; store.keep("b", ThingKind.Mark, "v1|5000", 4) { }
        assertEquals(listOf("v1|9000", "v1|5000"), store.things("a", ThingKind.Mark, "v1|").map { it.id }); assertEquals("one", store.thing("a", ThingKind.Mark, "v1|5000")!!.body["note"].string); assertNull(store.thing("a", ThingKind.Note, "v1|5000"))
        store.keep("a", ThingKind.Mark, "v1|5000", 9) { put("note", "new") }; assertEquals("new", store.things("a", ThingKind.Mark).first().body["note"].string)
        store.drop("a", ThingKind.Mark, "v1|5000"); assertEquals(2, store.things("a", ThingKind.Mark).size); store.dropAll("a", ThingKind.Mark); assertEquals(0, store.things("a", ThingKind.Mark).size); assertEquals(1, store.things("b", ThingKind.Mark).size)
    }
    @Test fun namesOfKindsAreTheirOwn() = assertEquals(ThingKind.entries.size, ThingKind.entries.map { it.key }.toSet().size)
    @Test fun aListThatWasChangedJustNowCounts() {
        val lists = listOf(SaveList("WL", "", false), SaveList("a", "A", true), SaveList("b", "B", false), SaveList("c", "C", true))
        assertEquals(2, countHeld(lists, "v", emptyMap())); assertEquals(2, countHeld(lists, "v", mapOf("a|v" to false, "b|v" to true, "c|other" to false))); assertEquals(listOf("WL", "a", "c", "b"), lists.heldFirst().map { it.id })
    }
}
