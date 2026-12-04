package com.jake.duolauncher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderStylesTest {
    @Test fun aFoldersStyleKeyIsOneABackupKeeps() {
        // A folder's id is "folder:" and a UUID; a backup keeps only keys of letters, digits and underscores, at most 48 long.
        val id = com.jake.duolauncher.folders.newFolderId()
        val key = FolderStyles.key(id)
        assertTrue(key, Regex("[A-Za-z0-9_]{1,48}").matches(key))
        assertTrue(SettingsBackup.exportable(SettingsBackup.APPEARANCE, key))
        assertTrue(key.startsWith(FolderStyles.PREFIX))
        // One key per folder, the same every time.
        assertEquals(key, FolderStyles.key(id))
        assertNotEquals(key, FolderStyles.key(com.jake.duolauncher.folders.newFolderId()))
        // It never collides with a widget's style key.
        assertTrue(!key.startsWith(WidgetStyleRules.PREFIX))
    }
}
