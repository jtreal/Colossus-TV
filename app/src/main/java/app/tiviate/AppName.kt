// Modified for Colossus TV on 2026-12-26. See NOTICE and LICENSE.
package app.tiviate

/** Localised source strings use the upstream name. Substitute the name of this build on display. */
val APP_NAME: String = "Colossus TV"

/** Every name the app has had: a backup from any of them restores (Couchwave TV was the Play build's first name). */
val APP_NAMES = listOf("Colossus TV", "Tiviate", "TVphile", "Couchwave")

fun branded(text: String): String = text.replace("Tiviate", APP_NAME)
