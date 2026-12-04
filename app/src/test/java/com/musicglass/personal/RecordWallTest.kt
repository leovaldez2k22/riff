package com.musicglass.personal

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** 0.46.0 "See all": the lists behind it, the posters' pattern and the field's geometry. */
@RunWith(RobolectricTestRunner::class)
class RecordWallTest {
    private fun cards(range: IntRange) = range.map { ProviderHomeCard("Record $it", "Album", null, browseId = "MPREb_$it", kind = CatalogKind.Album) }
    private val albumOrders = mapOf(RecordOrder.Popular to "a-pop", RecordOrder.Newest to "a-new", RecordOrder.Title to "a-az")
    private val singleOrders = mapOf(RecordOrder.Popular to "s-pop", RecordOrder.Newest to "s-new", RecordOrder.Title to "s-az")
    private fun kinds(second: Boolean) = listOf(RecordKind("Albums", "a", !second), RecordKind("Singles & EPs", "s", second))
    private val asked = mutableListOf<String?>()
    private val wall = RecordWall { token -> asked += token
        Result.success(when (token) {
            null, "a" -> CatalogPage(cards(1..4), records = RecordChoices(kinds(false), albumOrders))
            "s" -> CatalogPage(cards(21..24), records = RecordChoices(kinds(true), singleOrders))
            "a-pop" -> CatalogPage(cards(1..4).reversed(), next = "a-pop-2", records = RecordChoices(kinds(false), albumOrders))
            "a-pop-2" -> CatalogPage(cards(4..7))
            "s-pop" -> CatalogPage(cards(21..24).reversed())
            else -> CatalogPage(cards(31..33))
        })
    }

    @Test fun youTubesOwnAnswerGivesTheSwitchAndTheOrders() {
        val page = catalogPage(Json.parseToJsonElement(requireNotNull(javaClass.getResourceAsStream("/quality/artists/disc.json")).reader().readText()))
        val choices = page.records!!
        assertEquals(listOf("Albums" to true, "Singles & EPs" to false), choices.kinds.map { it.title to it.selected })
        assertEquals(setOf(RecordOrder.Popular, RecordOrder.Newest, RecordOrder.Title), choices.orders.keys)
        assertEquals("every choice is a request of its own", 5, (choices.kinds.map { it.token } + choices.orders.values).toSet().size)
        assertTrue(page.cards.all { it.kind == CatalogKind.Album && it.facts?.year != null })
        assertNull(catalogPage(Json.parseToJsonElement(requireNotNull(javaClass.getResourceAsStream("/quality/artists/abba.json")).reader().readText())).records)
    }

    @Test fun eachChoiceIsAskedForOnce() = runBlocking {
        wall.show(null, RecordOrder.Popular)
        assertEquals(listOf(null, "a-pop"), asked); assertEquals("Record 4", wall.list!!.cards.first().title); assertEquals(RecordOrder.Popular, wall.order)
        wall.more()
        assertEquals("a repeated record stands once", 7, wall.list!!.cards.size); assertNull(wall.list!!.next)
        wall.show(1, RecordOrder.Popular)
        assertEquals("Record 24", wall.list!!.cards.first().title); assertEquals(1, wall.kind)
        val before = asked.size
        wall.show(0, RecordOrder.Popular)
        assertEquals("kept, with its second page", 7, wall.list!!.cards.size); assertEquals(before, asked.size)
        wall.show(1, RecordOrder.Newest); assertEquals(before + 1, asked.size); assertEquals("s-new", asked.last())
    }

    @Test fun withoutOrdersThePageItselfIsShown() = runBlocking {
        val plain = RecordWall { Result.success(CatalogPage(cards(1..2))) }
        plain.show(null, RecordOrder.Popular)
        assertEquals(2, plain.list!!.cards.size); assertNull("no place to claim", plain.order); assertFalse(plain.offers(RecordOrder.Newest)); assertFalse(plain.loading)
    }

    @Test fun aFailureKeepsWhatIsShown() = runBlocking {
        var fail = false
        val wall = RecordWall { if (fail) Result.failure(Exception("offline")) else Result.success(CatalogPage(cards(1..2), next = "x", records = RecordChoices(kinds(false), albumOrders))) }
        wall.show(null, RecordOrder.Popular); fail = true
        wall.more(); assertEquals("offline", wall.moreProblem); assertEquals(2, wall.list!!.cards.size); assertNull(wall.problem)
        wall.show(null, RecordOrder.Newest); assertEquals("offline", wall.problem); assertEquals(2, wall.list!!.cards.size)
        fail = false; wall.show(null, RecordOrder.Newest); assertNull(wall.problem); assertEquals(RecordOrder.Newest, wall.order)
    }

    @Test fun everyRecordHasOnePlaceOnTheWall() {
        for (n in 0..60) for (flat in listOf(true, false)) for (columns in listOf(3, 5)) {
            val rows = posterRows(n, flat, columns)
            assertEquals("$n $flat $columns", (0 until n).toList(), rows.flatMap { it.cards })
            assertTrue(rows.filter { it.shape == PosterRow.Shape.BigLeft || it.shape == PosterRow.Shape.BigRight }.all { it.cards.size == 3 })
            if (!flat && columns == 3 && n > 7) assertEquals("the last row is full", 3, rows.last().cards.size)
        }
        assertEquals("the top stands still while more arrives", posterRows(100, false, 3, 100).take(20), posterRows(200, false, 3, 100).take(20))
    }

    @Test fun theFieldFillsFromTheMiddle() {
        for (n in listOf(0, 1, 2, 7, 19, 300)) assertEquals(n, DriftLayout.places(n).toSet().size)
        val places = DriftLayout.places(300)
        assertEquals(Offset.Zero, places[0]); assertEquals(places.take(40), DriftLayout.places(40))
        assertTrue("six around the first", places.subList(1, 7).all { it.getDistance() in 115f..117f })
        assertTrue("never two on one place", places.indices.all { i -> places.indices.all { j -> i == j || (places[i] - places[j]).getDistance() > 110f } })
        for (i in listOf(0, 5, 123, 299)) assertEquals(i, DriftLayout.nearest(places, places[i] + Offset(20f, -15f)))
        val right = DriftLayout.step(places, 0, 1, 0); assertEquals(116f, places[right].x, 1f); assertEquals(0, DriftLayout.step(places, right, -1, 0))
    }

    @Test fun theMiddleOneIsLargestAndTheFarOnesAreLeftOut() {
        val sizes = (0..6).mapNotNull { DriftLayout.spot(it * 100f, 0f)?.scale }
        assertEquals(sizes.sortedDescending(), sizes); assertNull(DriftLayout.spot(DriftLayout.SEEN + 1, 0f))
        val places = DriftLayout.places(1000); assertTrue(DriftLayout.near(places, Offset.Zero).size < 160)
        assertFalse(DriftLayout.nearEdge(places, Offset.Zero)); assertTrue(DriftLayout.nearEdge(places, places.last())); assertTrue(DriftLayout.nearEdge(DriftLayout.places(20), Offset.Zero))
    }

    @Test fun coloursStandInARowWithGreysLast() {
        val order = listOf(Color.Red, Color(0xFFE0A000), Color.Green, Color.Blue, Color.White, Color.Black)
        assertEquals(order, order.shuffled().sortedBy(::colourPlace))
    }

    @Test fun theFourMostPlayedKeepTheirPlaceOnTheRecord() {
        val songs = listOf(5L, 90L, null, 40L, 10L, 80L).map { ProviderHomeCard("s", "", null, videoId = "v$it", facts = CardFacts(number = it)) }
        assertEquals(listOf(1, 5, 3, 4), mostPlayed(songs).map { it.first }); assertEquals(1f, mostPlayed(songs)[0].second, 0f)
        assertTrue(mostPlayed(songs.take(1)).isEmpty()); assertEquals("22nd", ordinal(22))
        assertEquals("https://x/y=w226-h226-l90-rj", smallCover("https://x/y=w544-h544-l90-rj", 226)); assertNull(smallCover("", 226))
    }
}
