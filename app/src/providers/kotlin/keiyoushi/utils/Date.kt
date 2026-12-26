// Adapted by Colossus TV from Yūzōnō under Apache-2.0. See app/src/providers/NOTICE.
package keiyoushi.utils

import java.text.ParsePosition
import java.text.SimpleDateFormat

fun SimpleDateFormat.tryParse(date: String?): Long {
    date ?: return 0L

    return parse(date, ParsePosition(0))?.time ?: 0L
}
