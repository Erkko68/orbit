package com.orbit.app.core.share

import androidx.core.content.FileProvider

/** A distinct provider keeps the export cache separate from any other shared files. */
class ExportFileProvider : FileProvider()
