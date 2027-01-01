package com.flue.launcher.applist.iconstore

import android.graphics.Bitmap
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * 自定义图标索引。
 *
 * 这份文件是用户图片唯一的一份「哪个应用用哪张图」的记录：写坏了不会崩，
 * 只会让图标静默退回系统图标，所以解码要能兜住任何脏数据，编码要能原样还原。
 *
 * 走 Robolectric 是因为索引走 `org.json`：项目的 `unitTests.isReturnDefaultValues = true`
 * 让 android.jar 里的 `org.json` 桩返回 null。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [27], manifest = Config.NONE)
class CustomIconStoreTest {

    @Test
    fun `index round trips component keys and file names`() {
        val entries = mapOf(
            "com.example.app/com.example.app.MainActivity" to "icon_0123456789abcdef0123456789abcdef.png",
            "com.dw.launcher/.MainActivity" to "icon_fedcba9876543210fedcba9876543210.png",
        )

        assertEquals(entries, decodeCustomIconIndex(encodeCustomIconIndex(entries)))
    }

    @Test
    fun `empty index round trips to an empty map`() {
        assertEquals(emptyMap<String, String>(), decodeCustomIconIndex(encodeCustomIconIndex(emptyMap())))
    }

    @Test
    fun `broken json degrades to an empty index instead of throwing`() {
        assertEquals(emptyMap<String, String>(), decodeCustomIconIndex(""))
        assertEquals(emptyMap<String, String>(), decodeCustomIconIndex("   "))
        assertEquals(emptyMap<String, String>(), decodeCustomIconIndex("{"))
        assertEquals(emptyMap<String, String>(), decodeCustomIconIndex("[]"))
        assertEquals(emptyMap<String, String>(), decodeCustomIconIndex("""{"version":1}"""))
        assertEquals(emptyMap<String, String>(), decodeCustomIconIndex("""{"icons":"nope"}"""))
    }

    @Test
    fun `entries with a blank key or file name are dropped`() {
        val raw = """{"version":1,"icons":{"": "icon_a.png","com.app/.Main":"  ","com.ok/.Main":"icon_b.png"}}"""

        assertEquals(mapOf("com.ok/.Main" to "icon_b.png"), decodeCustomIconIndex(raw))
    }

    @Test
    fun `file name is stable, unique per component and safe on disk`() {
        val first = customIconFileName("com.example.app/.MainActivity")
        val again = customIconFileName("com.example.app/.MainActivity")
        val other = customIconFileName("com.example.app/.OtherActivity")

        assertEquals(first, again)
        assertNotEquals(first, other)
        assertTrue(first.endsWith(".png"))
        assertTrue(first.none { it == '/' || it == '\\' || it == ':' })
    }

    @Test
    fun `a fresh install has no custom icons`() {
        val context = RuntimeEnvironment.getApplication()

        assertTrue(CustomIconStore.keys(context).isEmpty())
        assertNull(CustomIconStore.iconFile(context, "com.example.app/.MainActivity"))
        assertTrue(!CustomIconStore.has(context, "com.example.app/.MainActivity"))
    }

    @Test
    fun `save writes a png and an index entry, remove takes both away`() {
        val context = RuntimeEnvironment.getApplication()
        val componentKey = "com.example.app/.MainActivity"
        val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)

        try {
            assertTrue(CustomIconStore.save(context, componentKey, bitmap))
            val file = CustomIconStore.iconFile(context, componentKey)
            assertTrue("icon file should exist", file != null && file.isFile)
            assertTrue(CustomIconStore.has(context, componentKey))
            assertEquals(setOf(componentKey), CustomIconStore.keys(context))

            // 索引必须真的落盘：进程重启后靠这份文件恢复映射，不能只活在内存里。
            val indexFile = File(context.filesDir, "$CUSTOM_ICON_DIRECTORY/index.json")
            assertTrue(indexFile.isFile)
            assertEquals(
                mapOf(componentKey to file!!.name),
                decodeCustomIconIndex(indexFile.readText(Charsets.UTF_8)),
            )

            assertTrue(CustomIconStore.remove(context, componentKey))
            assertNull(CustomIconStore.iconFile(context, componentKey))
            assertTrue(CustomIconStore.keys(context).isEmpty())
        } finally {
            CustomIconStore.clear(context)
        }
    }
}
