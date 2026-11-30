package com.jake.duolauncher.appearance

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import org.json.JSONObject
import java.io.File

/** One of Uno's own wallpapers, shipped in the app (assets/wallpapers): its name, its picture, and whether it is a light picture. */
internal data class BundledWallpaper(val id: String, val title: String, val file: String, val light: Boolean)

/** A row of the collection, as the Wallpapers page shows it. A wallpaper may be in more than one (Featured repeats the best of the others). */
internal data class WallpaperSection(val title: String, val wallpapers: List<BundledWallpaper>)

/**
 * Uno's wallpaper collection. The pictures are files in the app, so nothing is fetched; one is copied to the cache when it is chosen and then
 * goes through the same preview, framing and Done as a photo from the picker (LauncherBackgroundController.choosePicture). Credits for the
 * photographs some are made from are in assets/licenses/Uno-wallpapers-CREDITS.md.
 */
internal object BundledWallpapers {
    private const val DIR = "wallpapers"

    /** Reads the index. Pure, so it is unit-tested: a wallpaper a section names but the list lacks is skipped, as is an empty section. */
    fun parse(json: String): List<WallpaperSection> = runCatching {
        val root = JSONObject(json)
        val all = root.getJSONArray("wallpapers").let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
            .mapNotNull { o ->
                val id = o.optString("id"); val file = o.optString("file")
                if (!safe(id) || !safeFile(file)) null else BundledWallpaper(id, o.optString("title").ifBlank { id }, file, o.optBoolean("light", false))
            }.associateBy { it.id }
        root.getJSONArray("sections").let { a -> (0 until a.length()).map { a.getJSONObject(it) } }.mapNotNull { s ->
            val ids = s.getJSONArray("ids").let { a -> (0 until a.length()).map { a.getString(it) } }
            val found = ids.mapNotNull { all[it] }.distinctBy { it.id }
            if (found.isEmpty()) null else WallpaperSection(s.optString("title").ifBlank { "Wallpapers" }, found)
        }
    }.getOrDefault(emptyList())

    /** Names go into file paths, so only plain ones are taken. */
    private fun safe(id: String) = id.isNotEmpty() && id.all { it.isLetterOrDigit() || it == '-' || it == '_' }
    private fun safeFile(file: String) = file.substringBeforeLast('.').let(::safe) && file.substringAfterLast('.', "") in setOf("webp", "png", "jpg")

    @Volatile private var memo: List<WallpaperSection>? = null
    fun sections(context: Context): List<WallpaperSection> = memo ?: runCatching {
        context.assets.open("$DIR/index.json").bufferedReader().use { it.readText() }
    }.map(::parse).getOrDefault(emptyList()).also { memo = it }

    private val thumbs = android.util.LruCache<String, Bitmap>(48)
    /** The small picture for the page. Call off the main thread. */
    fun thumbnail(context: Context, wallpaper: BundledWallpaper): Bitmap? = thumbs.get(wallpaper.id) ?: runCatching {
        context.assets.open("$DIR/thumb/${wallpaper.id}.webp").use { BitmapFactory.decodeStream(it) }
    }.getOrNull()?.also { thumbs.put(wallpaper.id, it) }

    /**
     * Copies the full picture to the cache and gives its address, for the wallpaper editor to open. One file is kept, replaced each time,
     * so the collection never grows the cache; the editor copies what it needs, so the file is only read while the preview is being made.
     * Call off the main thread.
     */
    fun stage(context: Context, wallpaper: BundledWallpaper): Uri? = runCatching {
        val dir = File(context.cacheDir, "uno-wallpaper").apply { mkdirs() }
        dir.listFiles()?.forEach { if (it.name != wallpaper.file) it.delete() }
        val out = File(dir, wallpaper.file)
        context.assets.open("$DIR/full/${wallpaper.file}").use { input -> out.outputStream().use { input.copyTo(it) } }
        Uri.fromFile(out)
    }.getOrNull()
}
