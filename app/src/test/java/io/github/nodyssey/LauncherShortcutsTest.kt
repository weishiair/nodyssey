package io.github.nodyssey

import android.content.Context
import android.content.Intent
import android.content.res.XmlResourceParser
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.xmlpull.v1.XmlPullParser

/**
 * The launcher's long-press shortcuts as the installed app carries them, read back from the packaged
 * resource rather than from the template.
 *
 * Pins a real bug: a shortcut's `targetPackage` is a literal the launcher launches as written, and
 * every published fork build — `io.github.nodyssey.debug` — shipped shortcuts naming
 * `io.github.nodyssey`, so each one reported the app as not installed, or opened the official app
 * where that was installed beside it. The file is generated per variant now (`GenerateShortcuts` in
 * app/build.gradle.kts). The extras are the other half: they are spelled out again in the XML, and a
 * typo there gives a shortcut that opens the app and asks it for nothing.
 */
@RunWith(RobolectricTestRunner::class)
class LauncherShortcutsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `every shortcut opens this app's own activity`() {
        val intents = shortcutIntents()

        assertFalse(intents.isEmpty())
        intents.forEach { intent ->
            assertEquals(context.packageName, intent.component?.packageName)
            assertEquals(MainActivity::class.java.name, intent.component?.className)
        }
    }

    @Test
    fun `every shortcut asks the activity for something it understands`() {
        val intents = shortcutIntents()

        assertFalse(intents.isEmpty())
        intents.forEach { intent -> assertNotNull(intent.extras.toString(), requestOf(intent)) }
    }

    private fun shortcutIntents(): List<Intent> {
        val intents = mutableListOf<Intent>()
        context.resources.getXml(R.xml.shortcuts).use { parser ->
            while (parser.next() != XmlPullParser.END_DOCUMENT) {
                if (parser.eventType != XmlPullParser.START_TAG) continue
                when (parser.name) {
                    "intent" ->
                        intents +=
                            Intent(parser.android("action"))
                                .setClassName(parser.android("targetPackage")!!, parser.android("targetClass")!!)

                    "extra" -> intents.last().putExtra(parser.android("name"), parser.android("value"))
                }
            }
        }
        return intents
    }

    private fun XmlResourceParser.android(name: String): String? = getAttributeValue(ANDROID_NAMESPACE, name)
}

private const val ANDROID_NAMESPACE = "http://schemas.android.com/apk/res/android"
