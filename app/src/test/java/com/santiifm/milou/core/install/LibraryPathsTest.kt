package com.santiifm.milou.core.install

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LibraryPathsTest {
    @Test
    fun folderOverridesStayInsideTheLibrary() {
        assertEquals("megadrive", LibraryPaths.sanitizeFolder(" megadrive "))
        assertEquals("..x", LibraryPaths.sanitizeFolder("../x"))
        assertEquals("ab", LibraryPaths.sanitizeFolder("a/b"))
        assertEquals("", LibraryPaths.sanitizeFolder(".."))
        assertEquals("", LibraryPaths.sanitizeFolder("/"))
        assertEquals("", LibraryPaths.sanitizeFolder("   "))
        assertEquals("Mega Drive_2", LibraryPaths.sanitizeFolder("Mega Drive_2"))
    }

    @Test
    fun primaryStorageDocumentIds() {
        assertEquals("primary:ROMs", LibraryPaths.primaryDocId("/storage/emulated/0/ROMs"))
        assertEquals("primary:ROMs", LibraryPaths.primaryDocId("/storage/emulated/0/ROMs/"))
        assertEquals("primary:Games/ROMs", LibraryPaths.primaryDocId("/sdcard/Games/ROMs"))
        assertNull(LibraryPaths.primaryDocId("/storage/1234-ABCD/ROMs"))
        assertNull(LibraryPaths.primaryDocId("/storage/emulated/0"))
    }

    @Test
    fun pickedFoldersArePaths() {
        assertEquals("/storage/emulated/0/ROMs", LibraryPaths.pathOfDocId("primary:ROMs"))
        assertEquals("/storage/emulated/0/Games/ROMs", LibraryPaths.pathOfDocId("primary:Games/ROMs/"))
        assertEquals("/storage/emulated/0", LibraryPaths.pathOfDocId("primary:"))
        assertEquals("/storage/1234-ABCD/ROMs", LibraryPaths.pathOfDocId("1234-ABCD:ROMs"))
        assertNull("not a storage document", LibraryPaths.pathOfDocId("msf:42"))
        assertNull(LibraryPaths.pathOfDocId("primary:ROMs/../Android"))
        assertNull(LibraryPaths.pathOfDocId("ROMs"))
        // Each way: the library folder's id names its path.
        assertEquals("primary:Games/ROMs", LibraryPaths.primaryDocId(LibraryPaths.pathOfDocId("primary:Games/ROMs")!!))
    }

    @Test
    fun aConsoleFolderIsOneLevelUnderTheLibrary() {
        assertEquals("lynx", LibraryPaths.folderUnder("primary:ROMs", "primary:ROMs/lynx"))
        assertEquals("My Games", LibraryPaths.folderUnder("primary:ROMs", "primary:ROMs/My Games"))
        assertNull("deeper", LibraryPaths.folderUnder("primary:ROMs", "primary:ROMs/psx/Final Fantasy VII"))
        assertNull("the library itself", LibraryPaths.folderUnder("primary:ROMs", "primary:ROMs"))
        assertNull("elsewhere", LibraryPaths.folderUnder("primary:ROMs", "primary:Download/gba"))
        assertNull("a folder whose name starts like the library's", LibraryPaths.folderUnder("primary:ROMs", "primary:ROMs2"))
        assertNull("no library folder in shared storage", LibraryPaths.folderUnder(null, "primary:ROMs/gba"))
        assertNull("a name an override can't hold", LibraryPaths.folderUnder("primary:ROMs", "primary:ROMs/a:b"))
    }
}
