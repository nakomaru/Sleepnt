package app.sleepnt.data

import kotlinx.serialization.json.Json

/**
 * One Json instance for everything persisted. `ignoreUnknownKeys` + `encodeDefaults` mean config
 * can gain fields in later versions without a database migration: old rows decode with defaults.
 */
val AppJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    classDiscriminator = "type"
}
