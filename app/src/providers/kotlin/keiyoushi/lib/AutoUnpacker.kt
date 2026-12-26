// Adapted by Colossus TV from Yūzōnō under Apache-2.0. See app/src/providers/NOTICE.
package keiyoushi.lib

import keiyoushi.lib.jsunpacker.JsUnpacker
import keiyoushi.lib.unpacker.Unpacker

fun autoUnpacker(packedScript: String): String? = runCatching {
    val jsUnpacker = try {
        JsUnpacker.unpackAndCombine(packedScript)
    } catch (e: Exception) {
        null
    }
    jsUnpacker ?: Unpacker.unpack(packedScript).takeIf(String::isNotBlank)
}.getOrNull()
