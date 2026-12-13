package top.fseasy.imlog.data.commonmain.util

import kotlinx.serialization.json.Json

val defaultJson = Json {
  ignoreUnknownKeys = true
  encodeDefaults = true
}

/** For db serialization config */
val dbSerializationJson = Json {
  ignoreUnknownKeys = true
  encodeDefaults = true
  coerceInputValues = true
}
