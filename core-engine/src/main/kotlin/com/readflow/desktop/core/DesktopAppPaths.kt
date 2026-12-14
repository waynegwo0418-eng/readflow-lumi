package com.readflow.desktop.core

import java.io.File

class DesktopAppPaths(val rootDir: File) {
    val booksDir: File = File(rootDir, "books")
    val coversDir: File = File(rootDir, "covers")
    val fontsDir: File = File(rootDir, "fonts")
    val databaseFile: File = File(rootDir, "readflow.db")

    init {
        rootDir.mkdirs()
        booksDir.mkdirs()
        coversDir.mkdirs()
        fontsDir.mkdirs()
    }

    companion object {
        fun default(): DesktopAppPaths {
            val appData = System.getenv("APPDATA")?.takeIf { it.isNotBlank() }
            val baseDir = if (appData != null) {
                File(appData, "ReadFlow")
            } else {
                File(System.getProperty("user.home", "."), ".readflow")
            }
            return DesktopAppPaths(baseDir)
        }
    }
}
