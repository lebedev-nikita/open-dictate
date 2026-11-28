package com.opendictate.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.io.IOException

/**
 * Icons of servers added from the MCP Registry, kept as PNG files in app-private storage so the
 * list shows them without asking the publisher again. Never synced; deleted with their server.
 */
class McpServerIcons(context: Context) {
    private val directory = File(context.filesDir, "mcp_icons")

    fun load(serverIds: Collection<String>): Map<String, Bitmap> = serverIds.mapNotNull { id ->
        val file = file(id)?.takeIf(File::isFile) ?: return@mapNotNull null
        BitmapFactory.decodeFile(file.path)?.let { id to it }
    }.toMap()

    /** Writes the icon whole or not at all, so a failed write never leaves a broken file. */
    fun save(serverId: String, icon: Bitmap): Boolean {
        val file = file(serverId) ?: return false
        val partial = File(directory, "${file.name}.partial")
        return try {
            directory.mkdirs()
            partial.outputStream().use { if (!icon.compress(Bitmap.CompressFormat.PNG, 100, it)) return false }
            partial.renameTo(file)
        } catch (_: IOException) {
            false
        } finally {
            partial.delete()
        }
    }

    fun delete(serverId: String) {
        file(serverId)?.delete()
    }

    /** Server IDs are generated UUIDs; anything else never becomes a path. */
    private fun file(serverId: String): File? = serverId.takeIf(SAFE_ID::matches)?.let { File(directory, "$it.png") }

    private companion object {
        val SAFE_ID = Regex("[A-Za-z0-9_-]{1,64}")
    }
}
