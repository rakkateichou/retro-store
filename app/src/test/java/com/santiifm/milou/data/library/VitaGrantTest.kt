package com.santiifm.milou.data.library

import android.provider.DocumentsContract
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The owner's grant on Vita3K ZX's storage: the whole of it (`VitaRoot`), kept across restarts. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class VitaGrantTest {
    private val resolver = RuntimeEnvironment.getApplication().contentResolver
    private val authority = "org.vita3k.emulator.ikhoeyZX.provider"

    @Test
    fun `the picker opens at Vita3K's storage`() {
        assertEquals("content://org.vita3k.emulator.ikhoeyZX.provider/root/VitaRoot", VitaGrant.initialUri().toString())
    }

    @Test
    fun `only the whole of Vita3K's storage is taken`() {
        assertTrue(VitaGrant.isRootTree(DocumentsContract.buildTreeDocumentUri(authority, "VitaRoot")))
        assertFalse("a folder in it", VitaGrant.isRootTree(DocumentsContract.buildTreeDocumentUri(authority, "VitaRoot:ux0")))
        assertFalse("another app's", VitaGrant.isRootTree(DocumentsContract.buildTreeDocumentUri("com.android.externalstorage.documents", "VitaRoot")))
        assertFalse("not a tree", VitaGrant.isRootTree(DocumentsContract.buildRootUri(authority, "VitaRoot")))
    }

    @Test
    fun `a folder in it is refused with a reason, and the storage itself is kept`() {
        val sub = DocumentsContract.buildTreeDocumentUri(authority, "VitaRoot:ux0")
        assertNotNull(VitaGrant.accept(resolver, sub))
        assertNull(VitaGrant.tree(resolver))

        val root = DocumentsContract.buildTreeDocumentUri(authority, "VitaRoot")
        assertNull(VitaGrant.accept(resolver, root))
        assertEquals(root, VitaGrant.tree(resolver))
    }
}
