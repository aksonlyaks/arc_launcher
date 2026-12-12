package com.arc.launcher

import com.arc.launcher.data.DragDrop
import com.arc.launcher.data.DropTarget
import com.arc.launcher.data.Folder
import com.arc.launcher.data.HomeLayout
import com.arc.launcher.data.SlotBounds
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4

@RunWith(AndroidJUnit4::class)
class DragDropTest {
    /** 4 columns of 100x100 slots; [n] items. */
    private fun grid(n: Int) = (0 until n).map { i ->
        val c = i % 4; val r = i / 4
        SlotBounds(c * 100f, r * 100f, c * 100f + 100f, r * 100f + 100f)
    }

    @Test fun centreOfAnotherSlotMerges() {
        assertEquals(DropTarget.Merge(1), DragDrop.target(grid(6), from = 0, x = 150f, y = 50f))
        assertEquals(DropTarget.Merge(5), DragDrop.target(grid(6), from = 0, x = 140f, y = 160f))
    }

    @Test fun edgeOfAnotherSlotReorders() {
        assertEquals(DropTarget.Reorder(1), DragDrop.target(grid(6), from = 0, x = 105f, y = 50f))
        assertEquals(DropTarget.Reorder(2), DragDrop.target(grid(6), from = 0, x = 250f, y = 95f))
    }

    @Test fun mergeRefusedFallsBackToReorder() {
        assertEquals(DropTarget.Reorder(1), DragDrop.target(grid(6), 0, 150f, 50f, canMerge = { false }))
        assertEquals(DropTarget.Merge(2), DragDrop.target(grid(6), 0, 250f, 50f, canMerge = { it == 2 }))
    }

    @Test fun ownSlotAndOutsideAreNone() {
        assertSame(DropTarget.None, DragDrop.target(grid(6), 0, 50f, 50f))
        assertSame(DropTarget.None, DragDrop.target(grid(6), 0, -40f, 50f))
        assertSame(DropTarget.None, DragDrop.target(grid(6), 0, 50f, -40f))
        assertSame(DropTarget.None, DragDrop.target(grid(6), 9, 150f, 50f))
        assertSame(DropTarget.None, DragDrop.target(emptyList(), 0, 0f, 0f))
    }

    @Test fun pastLastItemMovesToEnd() {
        assertEquals(DropTarget.Reorder(5), DragDrop.target(grid(6), 0, 350f, 150f)) // empty cell on the last row
        assertEquals(DropTarget.Reorder(5), DragDrop.target(grid(6), 1, 50f, 260f))  // below the grid
        assertSame(DropTarget.None, DragDrop.target(grid(6), 5, 350f, 150f))         // already last
    }

    @Test fun dropOntoAppMakesFolderInTargetSlot() {
        val l = HomeLayout(home = listOf("a/A", "b/B", "c/C"))
        val r = l.dropOnto("c/C", "a/A", "f1", "Folder 1")
        assertEquals(listOf("folder:f1", "b/B"), r.home)
        assertEquals(Folder("f1", "Folder 1", listOf("a/A", "c/C")), r.folder("f1"))
    }

    @Test fun dropOntoFolderAddsApp() {
        val l = HomeLayout(home = listOf("folder:f1", "b/B"), folders = listOf(Folder("f1", "F", listOf("a/A"))))
        val r = l.dropOnto("b/B", "folder:f1", "new", "x")
        assertEquals(listOf("folder:f1"), r.home)
        assertEquals(listOf("a/A", "b/B"), r.folder("f1")!!.apps)
    }

    @Test fun invalidDropsAreNoOps() {
        val l = HomeLayout(home = listOf("folder:f1", "b/B"), folders = listOf(Folder("f1", "F", listOf("a/A"))))
        assertSame(l, l.dropOnto("b/B", "b/B", "n", "x"))
        assertSame(l, l.dropOnto("folder:f1", "b/B", "n", "x"))   // folders don't merge
        assertSame(l, l.dropOnto("z/Z", "b/B", "n", "x"))          // not on home
        assertSame(l, l.dropOnto("b/B", "q/Q", "n", "x"))
    }

    @Test fun viewModelMovesAndMerges() {
        val apps = listOf("A", "B", "C").map(::fakeApp)
        val store = InMemoryLayoutStore(HomeLayout(home = apps.map { it.key }))
        val vm = LauncherViewModel(FakeAppSource(apps), store, Dispatchers.Unconfined, newId = { "f9" })
        vm.refresh()
        vm.onEvent(LauncherEvent.MoveItem(apps[0].key, 2, 0)) // onto C: swaps
        assertEquals(listOf("C", "B", "A"), vm.state.value.homeApps.map { it.label })
        vm.onEvent(LauncherEvent.MoveItem(apps[0].key, 4, 3)) // empty cell
        assertEquals(com.arc.launcher.data.GridRect(4, 3), vm.state.value.layout.cells[apps[0].key])
        assertEquals(listOf("C", "B", "A"), vm.state.value.homeApps.map { it.label })
        vm.onEvent(LauncherEvent.DropOnHome(apps[0].key, apps[1].key))
        val folder = vm.state.value.homeItems.filterIsInstance<HomeItem.FolderItem>().single()
        assertEquals("Folder 1", folder.folder.name)
        assertEquals(listOf("B", "A"), folder.apps.map { it.label })
        assertEquals(vm.state.value.layout, store.saved)
    }
}
