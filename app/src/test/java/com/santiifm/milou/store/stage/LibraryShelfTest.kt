package com.santiifm.milou.store.stage

import com.santiifm.milou.store.stage.LibraryShelf.Pose
import com.santiifm.milou.store.state.StoreFixtures.GBA
import com.santiifm.milou.store.state.StoreFixtures.PSP
import com.santiifm.milou.store.state.StoreFixtures.PSX
import com.santiifm.milou.store.state.StoreFixtures.SNES
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** The Library as one bookcase: consoles' sets side by side on its planks, a bit lived in, the cursor along them. */
class LibraryShelfTest {
    private val GC = "nintendo_gamecube"

    private fun group(key: String, consoleId: String, n: Int, name: String = key) =
        LibraryShelf.Group(key, name, consoleId, List(n) { "$key/game$it" })

    /** A console's key (of many tried) whose games, [n] of them, rest as [want] says. */
    private fun keyFor(n: Int, want: (List<Pose>) -> Boolean): String =
        (0 until 400).map { "LIB:try$it" }.first { k -> want(LibraryShelf.arrange(k, List(n) { "$k/game$it" })) }

    private fun corners(q: LibraryShelf.Piece, lift: Float = q.lift, lean: Float = q.lean, shift: Float = 0f): List<Pair<Float, Float>> {
        // y up from the plank; a clockwise lean on the screen is a negative turn here.
        val a = Math.toRadians(-lean.toDouble())
        val cx = q.cx + shift
        val cy = q.h / 2 + lift
        return listOf(-1 to -1, 1 to -1, 1 to 1, -1 to 1).map { (sx, sy) ->
            val ux = sx * q.d / 2
            val uy = sy * q.h / 2
            (cx + ux * cos(a) - uy * sin(a)).toFloat() to (cy + ux * sin(a) + uy * cos(a)).toFloat()
        }
    }

    @Test
    fun `consoles share a plank, each set behind a bookend with its tag, all of it in view with room to pull one out`() {
        val groups = listOf(group("LIB:psp", PSP, 4), group("LIB:snes", SNES, 3), group("LIB:psx", PSX, 1))
        val pack = LibraryShelf.of(groups)
        assertEquals(1, pack.planks.size)
        val plank = pack.planks[0]
        assertEquals(3, plank.ends.size)
        assertEquals(listOf(0, 1, 2), plank.tags.map { it.group })
        assertEquals("reading order", groups.flatMapIndexed { g, it -> it.ids.indices.map { c -> g to c } }, plank.pieces.map { it.group to it.col })
        assertTrue(plank.length + plank.room <= SceneLayout.VIEW)
        plank.pieces.zipWithNext().forEach { (a, b) ->
            if (a.pile < 0 || a.pile != b.pile) assertTrue("${a.id} and ${b.id} apart on the floor", a.right <= b.left + 0.01f)
        }
        // Every set after the first starts at its bookend, past the set before it.
        for (g in 1..2) {
            val end = plank.ends.first { it.group == g }
            assertTrue(plank.pieces.filter { it.group == g - 1 }.maxOf { it.right } < end.x)
            assertTrue(plank.pieces.filter { it.group == g }.minOf { it.left } >= end.x + LibraryShelf.BOOKEND_T)
        }
        // Every game rests on the plank or on another game, none in it.
        plank.pieces.forEach { q -> assertTrue(q.id, corners(q).minOf { it.second } >= -0.01f) }
    }

    @Test
    fun `a long library goes on onto more planks, a set carried over gets a bookend of its own there`() {
        val groups = listOf(group("LIB:a", PSP, 40), group("LIB:b", PSX, 25), group("LIB:c", GBA, 60), group("LIB:d", SNES, 9))
        val pack = LibraryShelf.of(groups)
        assertTrue(pack.planks.size >= 3)
        val order = pack.planks.flatMap { p -> p.pieces.map { it.group to it.col } }
        assertEquals(groups.flatMapIndexed { g, it -> it.ids.indices.map { c -> g to c } }, order)
        pack.planks.forEach { p ->
            assertTrue(p.length + p.room <= SceneLayout.VIEW)
            assertEquals("a bookend for each set on it", p.pieces.map { it.group }.distinct(), p.ends.map { it.group })
        }
        val (p, i) = pack.find(2, 59)!!
        assertEquals(2 to 59, pack.planks[p].pieces[i].let { it.group to it.col })
    }

    @Test
    fun `a slumped game leans its top on its neighbour, its foot slid out`() {
        val key = keyFor(4) { it.last() == Pose.LEAN_L }
        val plank = LibraryShelf.of(listOf(group(key, PSP, 4))).planks.single()
        val q = plank.pieces.last()
        val support = plank.pieces[plank.pieces.size - 2]
        assertEquals(Pose.LEAN_L, q.pose)
        assertTrue("it leans left", q.lean < -LibraryShelf.LEAN_MIN + 0.5f)
        assertEquals(listOf(plank.pieces.size - 2), q.on)
        val c = corners(q)
        assertEquals("on the plank", 0f, c.minOf { it.second }, 0.01f)
        val leftmost = c.minOf { it.first }
        assertTrue("its top at its neighbour: $leftmost vs ${support.right}", leftmost >= support.right - 0.01f && leftmost <= support.right + 4f)
        val foot = c.filter { it.second < 0.01f }.minOf { it.first }
        assertTrue("its foot slid out from it", foot - support.right > 5f)
    }

    @Test
    fun `a pile lies flat, each game on the one under it, its spine out and reading left to right, one leaning on it`() {
        val key = keyFor(5) { it.takeLast(4) == listOf(Pose.LEAN_R, Pose.LIE, Pose.LIE, Pose.LIE) }
        val plank = LibraryShelf.of(listOf(group(key, PSP, 5))).planks.single()
        val pile = plank.pieces.filter { it.pose == Pose.LIE }
        assertEquals(3, pile.size)
        assertEquals(listOf(0, 1, 2), pile.map { it.level })
        assertTrue(pile.all { it.lean == -90f })
        var y = 0f
        pile.forEach { q ->
            assertEquals(q.id, y, corners(q).minOf { it.second }, 0.01f)
            y += q.d + LibraryShelf.PILE_GAP
        }
        val leaner = plank.pieces.single { it.pose == Pose.LEAN_R }
        assertTrue("it leans right", leaner.lean > 0f)
        val c = corners(leaner)
        assertEquals(0f, c.minOf { it.second }, 0.01f)
        // Its right side passes over the pile's top-left corner.
        val pileLeft = pile.minOf { it.left }
        assertTrue(c.maxOf { it.first } > pileLeft)
        assertEquals(pile.map { plank.pieces.indexOf(it) }, leaner.on)
    }

    @Test
    fun `the focused game comes out with room either side, the ones after it moving over with their bookends and tags`() {
        val groups = listOf(group("LIB:psp", PSP, 6), group("LIB:psx", PSX, 3))
        val plank = LibraryShelf.of(groups).planks.single()
        val f = plank.pieces.indexOfFirst { it.pose == Pose.SPINE }
        val q = plank.pieces[f]
        val pulled = LibraryShelf.pull(plank, f)
        val extra = LibraryShelf.roomOf(q)
        assertTrue(extra > 0f)
        (0 until f).forEach { assertEquals(0f, pulled.shift[it], 0f) }
        (f + 1 until plank.pieces.size).forEach { assertEquals(extra, pulled.shift[it], 1e-4f) }
        val left = q.cx + pulled.shift[f] - q.w / 2
        val right = q.cx + pulled.shift[f] + q.w / 2
        assertTrue("clear of the one before", left - plank.pieces[f - 1].right >= LibraryShelf.ROOM - 0.01f)
        assertTrue("clear of the one after", plank.pieces[f + 1].left + extra - right >= LibraryShelf.ROOM - 0.01f)
        assertEquals(0f, pulled.lean[f], 0f)
        assertEquals(0f, pulled.lift[f], 0f)
        val second = plank.ends.indexOfFirst { it.group == 1 }
        assertEquals(extra, pulled.endShift[second], 1e-4f)
        assertEquals(0f, pulled.endShift[0], 0f)
        assertEquals(extra, pulled.tagShift[plank.tags.indexOfFirst { it.group == 1 }], 1e-4f)
        assertTrue("still in view", plank.length + extra <= SceneLayout.VIEW)
    }

    @Test
    fun `one leaning on the game pulled out stands up, and the ones lying on it come down`() {
        val slump = keyFor(4) { it.last() == Pose.LEAN_L }
        var plank = LibraryShelf.of(listOf(group(slump, PSP, 4))).planks.single()
        val leaner = plank.pieces.size - 1
        var pulled = LibraryShelf.pull(plank, plank.pieces[leaner].on.single())
        assertEquals(0f, pulled.lean[leaner], 0f)
        assertEquals(0f, pulled.lift[leaner], 0f)

        val piled = keyFor(5) { it.takeLast(3) == listOf(Pose.LIE, Pose.LIE, Pose.LIE) }
        plank = LibraryShelf.of(listOf(group(piled, PSP, 5))).planks.single()
        val pile = plank.pieces.withIndex().filter { it.value.pose == Pose.LIE }
        val bottom = pile.first()
        pulled = LibraryShelf.pull(plank, bottom.index)
        pile.drop(1).forEach { (i, q) -> assertEquals(q.lift - (bottom.value.d + LibraryShelf.PILE_GAP), pulled.lift[i], 1e-4f) }
        assertEquals("it stands up", 0f, pulled.lean[bottom.index], 0f)
        plank.pieces.withIndex().filter { it.value.pose == Pose.LEAN_R }.forEach { (i, _) -> assertEquals(0f, pulled.lean[i], 0f) }
    }

    /** A piece's outline on the plank's face (x along it, y up), as [pull] leaves it; the one out faces front, [w] wide. */
    private fun outline(q: LibraryShelf.Piece, pulled: LibraryShelf.Pulled, i: Int, focus: Int): List<Pair<Float, Float>> {
        if (i != focus) return corners(q, pulled.lift[i], pulled.lean[i], pulled.shift[i])
        val l = q.cx + pulled.shift[i] - q.w / 2
        val r = l + q.w
        return listOf(l to 0f, r to 0f, r to q.h, l to q.h)
    }

    /** Whether two convex outlines overlap by more than [slack] dp (separating axes). */
    private fun overlap(a: List<Pair<Float, Float>>, b: List<Pair<Float, Float>>, slack: Float = 0.05f): Boolean {
        for (poly in listOf(a, b)) for (k in poly.indices) {
            val (x0, y0) = poly[k]
            val (x1, y1) = poly[(k + 1) % poly.size]
            val len = kotlin.math.hypot(x1 - x0, y1 - y0)
            if (len < 1e-6f) continue
            val nx = -(y1 - y0) / len
            val ny = (x1 - x0) / len
            val pa = a.map { it.first * nx + it.second * ny }
            val pb = b.map { it.first * nx + it.second * ny }
            if (pa.max() - slack <= pb.min() || pb.max() - slack <= pa.min()) return false
        }
        return true
    }

    @Test
    fun `a game taken from a pile stands beside it, clear of the games left in it, and one leaning on the pile stands up on its own floor`() {
        // The owner's report: in a GameCube pile, the game picked stood up through the ones lying on and under it.
        var piles = 0
        for (console in listOf(GC, PSP, PSX)) for (n in 2..6) {
            for (t in 0 until 40) {
                val key = "LIB:pile$t"
                val plank = LibraryShelf.of(listOf(group(key, console, n))).planks.single()
                if (plank.pieces.none { it.pose == Pose.LIE }) continue
                piles++
                plank.pieces.indices.forEach { f ->
                    val pulled = LibraryShelf.pull(plank, f)
                    val shapes = plank.pieces.mapIndexed { i, q -> outline(q, pulled, i, f) }
                    for (i in shapes.indices) for (j in i + 1 until shapes.size) {
                        assertTrue("$console x$n $key, game $f out: ${plank.pieces[i].pose} $i into ${plank.pieces[j].pose} $j",
                            !overlap(shapes[i], shapes[j]))
                    }
                    val room = LibraryShelf.roomOf(plank.pieces[f])
                    assertTrue("still in view", plank.length + room <= SceneLayout.VIEW + 0.01f)
                }
            }
        }
        assertTrue(piles > 10)
    }

    @Test
    fun `each console rests its own way, the same every time, and a set of two or more is never all upright`() {
        val ways = HashSet<List<Pose>>()
        for (k in 0 until 60) for (n in 2..14) {
            val ids = List(n) { "LIB:$k/$it" }
            val a = LibraryShelf.arrange("LIB:$k", ids)
            assertEquals(n, a.size)
            assertEquals(a, LibraryShelf.arrange("LIB:$k", ids))
            assertTrue(a.any { it == Pose.LEAN_L || it == Pose.LEAN_R || it == Pose.LIE })
            if (n == 4) ways += a
        }
        assertEquals(listOf(Pose.FACE), LibraryShelf.arrange("LIB:x", listOf("one")))
        assertTrue("more than one way for a set of four", ways.size >= 3)
    }

    @Test
    fun `up and down go to the nearest game on the plank over or under, nowhere past the first and last`() {
        val groups = listOf(group("LIB:a", PSP, 50), group("LIB:b", PSX, 30))
        val pack = LibraryShelf.of(groups)
        assertTrue(pack.planks.size >= 2)
        val from = pack.planks[1].pieces[pack.planks[1].pieces.size / 2]
        val up = LibraryShelf.vertical(pack, from.group, from.col, -1)
        assertNotNull(up)
        val (p, i) = pack.find(up!!.first, up.second)!!
        assertEquals(0, p)
        val best = pack.planks[0].pieces.minOf { abs(it.cx - from.cx) }
        assertEquals(best, abs(pack.planks[0].pieces[i].cx - from.cx), 1e-4f)
        val top = pack.planks[0].pieces[0]
        assertNull(LibraryShelf.vertical(pack, top.group, top.col, -1))
        val last = pack.planks.last().pieces.last()
        assertNull(LibraryShelf.vertical(pack, last.group, last.col, 1))
    }

    @Test
    fun `a set carried over to the next plank never starts it with a game leaning on the bookend alone`() {
        var carried = 0
        for (k in 0 until 160) {
            val groups = listOf(group("LIB:a$k", PSP, 18 + k % 23), group("LIB:b$k", SNES, 2 + k % 6), group("LIB:c$k", GBA, 3 + k % 4))
            LibraryShelf.of(groups).planks.forEach { p ->
                p.pieces.forEachIndexed { i, q ->
                    if (q.pose == Pose.LEAN_L) assertTrue("${q.id} leans on its own set's game", i > 0 && p.pieces[i - 1].group == q.group)
                    val firstOfSet = i == 0 || p.pieces[i - 1].group != q.group
                    val g = groups[q.group]
                    if (firstOfSet && q.col > 0 && LibraryShelf.arrange(g.key, g.ids)[q.col] == Pose.LEAN_L) {
                        carried++
                        assertEquals(Pose.FACE, q.pose)
                    }
                }
            }
        }
        assertTrue("some slumped game was carried over: $carried", carried > 0)
    }

    @Test
    fun `tags on a plank never run into each other, a narrow set's saying its short name`() {
        var shortened = 0
        for (k in 0 until 200) {
            val groups = listOf(
                group("LIB:x$k", PSP, 6 + k % 40, name = "Portable One"), group("LIB:y$k", SNES, 1 + k % 4, name = "Super Famiko"),
                group("LIB:z$k", GBA, 1 + k % 3, name = "Gameboy Advc"), group("LIB:w$k", PSX, 2 + k % 2, name = "PlayStation"),
            )
            LibraryShelf.of(groups).planks.forEach { p ->
                p.tags.zipWithNext().forEach { (a, b) ->
                    assertTrue("${a.text} at ${a.x} runs into ${b.text} at ${b.x}", a.x + LibraryShelf.tagWidth(a.text) <= b.x)
                }
                shortened += p.tags.count { it.text != groups[it.group].name.uppercase() }
            }
        }
        assertTrue("some tag was shortened", shortened > 0)
    }

    @Test
    fun `a tag says the console's name when it fits a strip of tape, else its short name`() {
        assertEquals("PLAYSTATION", LibraryShelf.tagText("PlayStation", PSX))
        assertEquals("PSP", LibraryShelf.tagText("PlayStation Portable", PSP))
        assertTrue(LibraryShelf.tagText("Super Nintendo Entertainment System", SNES).length <= LibraryShelf.TAG_CHARS)
    }
}
