package com.arc.launcher

import com.arc.launcher.data.Folder
import com.arc.launcher.data.HomeLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderLayoutTest {
    private val base = HomeLayout(home = listOf("a", "b", "c"))

    @Test fun createFolderTakesTheAppsSlot() {
        val l = base.createFolder("f1", "Work", "b")
        assertEquals(listOf("a", "folder:f1", "c"), l.home)
        assertEquals(Folder("f1", "Work", listOf("b")), l.folder("f1"))
    }

    @Test fun createFolderForAppNotOnHomeAppends() {
        val l = base.createFolder("f1", "Work", "x")
        assertEquals(listOf("a", "b", "c", "folder:f1"), l.home)
    }

    @Test fun createFolderWhenHomeFullIsNoOp() {
        var l = HomeLayout()
        repeat(HomeLayout.HOME_CAPACITY) { l = l.pinToHome("app$it") }
        assertSame(l, l.createFolder("f1", "Work", "new"))
        // …but converting an app already on the full grid works
        assertEquals("folder:f1", l.createFolder("f1", "Work", "app3").home[3])
    }

    @Test fun addToFolderMovesAppOffHome() {
        val l = base.createFolder("f1", "Work", "a").addToFolder("f1", "c")
        assertEquals(listOf("folder:f1", "b"), l.home)
        assertEquals(listOf("a", "c"), l.folder("f1")!!.apps)
        assertSame(l, l.addToFolder("f1", "c"))
        assertSame(l, l.addToFolder("missing", "z"))
    }

    @Test fun appMovesBetweenFoldersAndEmptyFolderIsDeleted() {
        val l = base.createFolder("f1", "One", "a").createFolder("f2", "Two", "b").addToFolder("f2", "a")
        assertNull(l.folder("f1"))
        assertEquals(listOf("folder:f2", "c"), l.home)
        assertEquals(listOf("b", "a"), l.folder("f2")!!.apps)
    }

    @Test fun removingLastAppDeletesFolderAndSlot() {
        val l = base.createFolder("f1", "Work", "a").addToFolder("f1", "b")
        val one = l.removeFromFolder("f1", "a")
        assertEquals(listOf("b"), one.folder("f1")!!.apps)
        val none = one.removeFromFolder("f1", "b")
        assertNull(none.folder("f1"))
        assertEquals(listOf("c"), none.home)
    }

    @Test fun renameTrimsAndIgnoresBlank() {
        val l = base.createFolder("f1", "Work", "a")
        assertEquals("Games", l.renameFolder("f1", "  Games ").folder("f1")!!.name)
        assertSame(l, l.renameFolder("f1", "   "))
    }

    @Test fun removeFromHomeOnFolderSlotDeletesFolder() {
        val l = base.createFolder("f1", "Work", "a").removeFromHome("folder:f1")
        assertTrue(l.folders.isEmpty())
        assertEquals(listOf("b", "c"), l.home)
    }

    @Test fun prunesUninstalledFolderAppsAndEmptyFolders() {
        val l = HomeLayout(
            home = listOf("folder:f1", "folder:f2", "folder:ghost", "a"),
            folders = listOf(Folder("f1", "One", listOf("a", "gone")), Folder("f2", "Two", listOf("gone")), Folder("orphan", "O", listOf("a"))),
        ).prune(setOf("a"))
        assertEquals(listOf("folder:f1", "a"), l.home)
        assertEquals(listOf(Folder("f1", "One", listOf("a"))), l.folders)
    }
}
