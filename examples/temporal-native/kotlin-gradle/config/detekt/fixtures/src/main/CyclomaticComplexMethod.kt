/** Cyclomatic complexity 12 at a cognitive complexity of 1: one branch per day of the week and then some. */
fun rateOf(day: String) =
    when (day) {
        "MON" -> "weekday"
        "TUE" -> "weekday"
        "WED" -> "weekday"
        "THU" -> "weekday"
        "FRI" -> "weekday"
        "SAT" -> "weekend"
        "SUN" -> "weekend"
        "HOLIDAY" -> "holiday"
        "BRIDGE" -> "holiday"
        "EVE" -> "holiday"
        else -> "unknown"
    }
