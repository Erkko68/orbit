package com.orbit.app.core.share

/** Shares a UTF-8 JSON file, without uploading it. Returning means the system sheet was presented, not sent. */
fun interface JsonFileSharer {
    suspend fun share(contents: String)
}

/** Platform file storage and presentation, supplied by the platform DI module. */
expect class PlatformJsonFileSharer : JsonFileSharer {
    override suspend fun share(contents: String)
}
