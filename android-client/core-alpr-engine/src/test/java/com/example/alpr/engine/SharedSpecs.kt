package com.example.alpr.engine

import java.io.File

/** Locates shared-specs/ for JVM unit tests (set by Gradle, see core-alpr-engine/build.gradle.kts). */
object SharedSpecs {
    val dir: File by lazy {
        val path = System.getProperty("alpr.sharedSpecsDir")
            ?: error("System property alpr.sharedSpecsDir is not set; run tests through Gradle")
        File(path).also { require(it.isDirectory) { "shared-specs not found at $it" } }
    }

    fun read(relativePath: String): String = File(dir, relativePath).readText()
}
