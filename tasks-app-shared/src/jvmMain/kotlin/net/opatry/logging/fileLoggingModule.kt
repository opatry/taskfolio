package net.opatry.logging

import org.koin.dsl.module
import java.io.File

/** Debug-only logging: console output plus a file. Replaces `loggingModule` on desktop debug builds. */
fun fileLoggingModule(file: File) = module {
    single<Logger> { FileLogger(PrintLogger(get()), file, get()) }
}
