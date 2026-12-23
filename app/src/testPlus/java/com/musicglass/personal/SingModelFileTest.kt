package com.musicglass.personal

import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SingModelFileTest {
    @get:Rule val folder = TemporaryFolder()
    private val asset = ReleaseAsset("m.onnx", 4, "https://github.com/a/b/releases/download/models-1/m.onnx", "0".repeat(64))

    @Test fun aCheckedModelStaysUntilItIsDeleted() = runBlocking {
        val model = SingModelFile(folder.root, asset) { Long.MAX_VALUE }; assertNull(model.kept()); var asked = 0; val seen = mutableListOf<Float>()
        assertNull(model.fetch({ _, to, got -> asked++; to.writeBytes(ByteArray(4)); got(2); got(4); null }) { seen += it }); assertNotNull(model.kept()); assertEquals(listOf(.5f, 1f), seen)
        assertNull(model.fetch({ _, _, _ -> error("asked again") }) {}); assertEquals(1, asked); model.delete(); assertNull(model.kept()); assertEquals(2, model.changed.value)
    }
    @Test fun whatFailsTheCheckLeavesNothing() = runBlocking {
        val model = SingModelFile(folder.root, asset) { Long.MAX_VALUE }
        assertEquals(InstallFailure.WrongDigest, model.fetch({ _, to, _ -> to.writeBytes(ByteArray(4)); InstallFailure.WrongDigest }) {}); assertNull(model.kept()); assertTrue(folder.root.listFiles().orEmpty().isEmpty())
        assertEquals(InstallFailure.NoSpace, SingModelFile(folder.root, asset) { 0 }.fetch({ _, _, _ -> error("asked") }) {})
    }
    /** What the app asks for is the file this project made: a changed model needs its new size and SHA-256 here. */
    @Test fun theAddressIsOfTheModelItself() {
        val file = listOf(File("src/plusDebug/assets/$SING_MODEL_ASSET"), File("app/src/plusDebug/assets/$SING_MODEL_ASSET")).first { it.isFile }; assertEquals(SING_MODEL.bytes, file.length())
        val digest = java.security.MessageDigest.getInstance("SHA-256"); file.inputStream().use { input -> val buffer = ByteArray(1 shl 20); while (true) { val n = input.read(buffer); if (n < 0) break; digest.update(buffer, 0, n) } }
        assertEquals(SING_MODEL.sha256, digest.digest().joinToString("") { "%02x".format(it) }); assertTrue(SING_MODEL.url!!.startsWith("https://github.com/"))
    }
}
