package com.chenxiray.xfsearch

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.FileInputStream
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream

object ImportPack {
    fun import(context: Context, uri: Uri): Boolean {
        val work = File(context.cacheDir, "import_pack").apply {
            deleteRecursively()
            mkdirs()
        }
        val raw = File(work, "pack.bin")
        context.contentResolver.openInputStream(uri)?.use { input ->
            raw.outputStream().use { output -> input.copyTo(output) }
        } ?: return false
        if (raw.length() < 1000) return false

        val magic = ByteArray(4)
        FileInputStream(raw).use { it.read(magic) }
        val isZip = magic[0] == 'P'.code.toByte() && magic[1] == 'K'.code.toByte()
        val isGzip = magic[0] == 0x1f.toByte() && magic[1] == 0x8b.toByte()
        var dbFile: File? = null

        if (isZip) {
            ZipInputStream(FileInputStream(raw)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val name = entry.name.replace('\\', '/')
                        val base = name.substringAfterLast('/')
                        if (base.isNotEmpty() && !base.contains("..")) {
                            when {
                                base == "search.db" || base.endsWith(".db") -> {
                                    val out = File(work, "import.db")
                                    out.outputStream().use { zis.copyTo(it) }
                                    dbFile = out
                                }
                                base.endsWith(".db.gz") -> {
                                    val out = File(work, "import.db")
                                    GZIPInputStream(zis).use { gz ->
                                        out.outputStream().use { gz.copyTo(it) }
                                    }
                                    dbFile = out
                                }
                                name.startsWith("images/") -> {
                                    val out = File(context.filesDir, "images/$base")
                                    out.parentFile?.mkdirs()
                                    out.outputStream().use { zis.copyTo(it) }
                                }
                            }
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        } else if (isGzip) {
            val out = File(work, "import.db")
            GZIPInputStream(FileInputStream(raw)).use { gz ->
                out.outputStream().use { gz.copyTo(it) }
            }
            dbFile = out
        } else {
            dbFile = raw
        }

        val db = dbFile ?: return false
        if (!Db.validateDatabase(db)) return false
        return Db.replaceDatabase(context, db)
    }
}
