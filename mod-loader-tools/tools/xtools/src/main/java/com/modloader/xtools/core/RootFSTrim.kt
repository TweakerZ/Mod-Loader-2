package com.modloader.xtools.core

import android.content.Context
import android.util.Log
import com.winlator.core.FileUtils
import com.winlator.xenvironment.RootFS
import java.io.File

/**
 * Parts of the unpacked image a tool run never touches.
 *
 * The image is mostly Wine. What goes here is Wine's own debugger, its
 * self-referencing build tools (only useful when compiling Wine), its example
 * game, the locale definitions used by `localedef` (the compiled locales
 * stay), and the compiled message catalogs. Wine neither reads nor ships any
 * of them at run time.
 *
 * Deliberately kept: the 32-bit and 64-bit Windows DLL sets, the wineprefix
 * pattern, the sound and graphics stacks, the NLS codepage tables, the Light
 * visual style and the fonts. The start menu entries that pointed at the
 * removed tools are dropped from `wine_startmenu.json` instead.
 */
object RootFSTrim {

    private const val TAG = "RootFSTrim"

    private val PATHS = arrayOf(
        "usr/share/i18n",
        "usr/lib/locale",

        "opt/wine/lib/wine/i386-windows/winedbg.exe",
        "opt/wine/lib/wine/x86_64-windows/winedbg.exe",
        "opt/wine/lib/wine/i386-windows/winemine.exe",
        "opt/wine/lib/wine/x86_64-windows/winemine.exe",

        "opt/wine/bin/widl",
        "opt/wine/bin/winebuild",
        "opt/wine/bin/winedump",
        "opt/wine/bin/winegcc",
        "opt/wine/bin/winemaker",
        "opt/wine/bin/wmc",
        "opt/wine/bin/wrc",
        "opt/wine/bin/function_grep.pl"
    )

    /**
     * Removes the paths above. Called before the engine starts, so an install
     * that was unpacked by an older build is trimmed as well; after the first
     * call every path is a missing-file check.
     */
    @JvmStatic
    fun trim(context: Context) {
        val root = RootFS.find(context).rootDir
        var removed = 0

        for (path in PATHS) {
            val file = File(root, path)
            if (file.exists() && FileUtils.delete(file)) removed++
        }

        if (removed > 0) Log.i(TAG, "Removed $removed unused paths from the image")
    }
}
