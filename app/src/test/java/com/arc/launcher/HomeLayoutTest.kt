package com.arc.launcher

import com.arc.launcher.data.HomeLayout
import com.arc.launcher.data.GridRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeLayoutTest {
    @Test fun pinAndUnpinHome() {
        val l = HomeLayout().pinToHome("a").pinToHome("b")
        assertEquals(listOf("a", "b"), l.home)
        assertEquals(listOf("b"), l.removeFromHome("a").home)
    }

    @Test fun pinningTwiceIsNoOp() {
        val l = HomeLayout().pinToHome("a")
        assertSame(l, l.pinToHome("a"))
    }

    @Test fun homeRespectsCapacity() {
        var l = HomeLayout()
        repeat(HomeLayout.HOME_CAPACITY + 5) { l = l.pinToHome("app$it") }
        assertEquals(HomeLayout.HOME_CAPACITY, l.home.size)
        assertTrue(l.homeFull)
    }

    @Test fun dockRespectsCapacity() {
        var l = HomeLayout()
        repeat(9) { l = l.pinToDock("d$it") }
        assertEquals(HomeLayout.DOCK_CAPACITY, l.dock.size)
        assertEquals(listOf("d1", "d2", "d3", "d4"), l.removeFromDock("d0").dock)
    }

    @Test fun arrangedGivesCellsInReadingOrder() {
        val l = HomeLayout(home = listOf("a", "b", "c"), cells = mapOf("c" to GridRect(0, 0)))
        val (a, _) = l.arranged(emptyList())
        assertEquals(listOf("c", "a", "b"), a.home)
        assertEquals(GridRect(1, 0), a.cells["a"])
        assertEquals(GridRect(2, 0), a.cells["b"])
        assertSame(a, a.arranged(emptyList()).first)
    }

    @Test fun folderTakesTheCellOfTheAppItReplaces() {
        val l = HomeLayout(home = listOf("a", "b"), cells = mapOf("a" to GridRect(3, 4), "b" to GridRect(0, 0)))
        val f = l.createFolder("f1", "F", "a")
        assertEquals(GridRect(3, 4), f.cells["folder:f1"])
        val d = l.dropOnto("b", "a", "f2", "F2")
        assertEquals(mapOf("folder:f2" to GridRect(3, 4)), d.cells)
        assertEquals(mapOf("b" to GridRect(0, 0)), l.removeFromHome("a").cells)
    }

    @Test fun pruneRemovesUninstalledAndDuplicates() {
        val l = HomeLayout(home = listOf("a", "gone", "a", "b"), dock = listOf("x", "gone"))
        val p = l.prune(setOf("a", "b", "x"))
        assertEquals(listOf("a", "b"), p.home)
        assertEquals(listOf("x"), p.dock)
    }
}
