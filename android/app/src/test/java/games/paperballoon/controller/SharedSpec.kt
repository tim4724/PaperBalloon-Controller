package games.paperballoon.controller

import org.json.JSONObject

/** The app's unit-test resources include the shared JSON files from tests/. */
internal object SharedSpec {
  fun load(name: String): JSONObject {
    val url = checkNotNull(javaClass.getResource("/$name.json")) { "Missing tests/$name.json" }
    return JSONObject(url.readText())
  }
}

internal fun JSONObject.objects(key: String): List<JSONObject> {
  val array = getJSONArray(key)
  return List(array.length(), array::getJSONObject)
}
