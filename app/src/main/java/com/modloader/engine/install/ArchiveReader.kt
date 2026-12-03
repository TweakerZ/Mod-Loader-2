package com.modloader.engine.install

import java.io.File

interface ArchiveReader {
    fun read(
        archive: File,
        writer: ArchiveEntryWriter
    )
}