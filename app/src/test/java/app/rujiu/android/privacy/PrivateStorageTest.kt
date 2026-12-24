package app.rujiu.android.privacy

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class PrivateStorageTest {
    @Test
    fun resolvesOnlyPathsInsideTheGivenRoot() {
        val root = Files.createTempDirectory("rujiu-files").toFile()
        val cache = Files.createTempDirectory("rujiu-cache").toFile()
        val storage = PrivateStorage(root, cache)
        try {
            assertNotNull(storage.resolveFileInsideRoot(root, "media/avatar.png"))
            assertNull(storage.resolveFileInsideRoot(root, "../escape.txt"))
            assertNull(storage.resolveFileInsideRoot(root, "..\\escape.txt"))
            assertNull(storage.resolveFileInsideRoot(root, ""))
            val outside = Files.createTempFile("rujiu-outside", ".txt").toFile()
            assertFalse(storage.isInsideRoot(root, outside))
            assertTrue(storage.isInsideRoot(root, java.io.File(root, "media/a.png")))
        } finally {
            root.deleteRecursively()
            cache.deleteRecursively()
        }
    }
}
