// Each function goes one step beyond its limit.

// expect: CognitiveComplexMethod
fun countRentable(bikes: List<String>): Int {
    var rentable = 0
    for (bike in bikes) {
        if (bike.startsWith("city")) rentable++
        if (bike.startsWith("road")) rentable++
        if (bike.startsWith("cargo")) rentable++
        if (bike.startsWith("gravel")) rentable++
        if (bike.startsWith("mountain")) rentable++
    }
    return rentable
}

// expect: CyclomaticComplexMethod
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

// expect: NestedBlockDepth
fun firstRentable(fleets: List<List<Int>>): Int? {
    for (fleet in fleets) {
        for (bike in fleet) {
            if (bike > 0) {
                if (bike % 2 == 0) {
                    return bike
                }
            }
        }
    }
    return null
}

// expect: LongMethod
fun longMethod(input: String): String {
    val step1 = input + "1"
    val step2 = input + "2"
    val step3 = input + "3"
    val step4 = input + "4"
    val step5 = input + "5"
    val step6 = input + "6"
    val step7 = input + "7"
    val step8 = input + "8"
    val step9 = input + "9"
    val step10 = input + "10"
    val step11 = input + "11"
    val step12 = input + "12"
    val step13 = input + "13"
    val step14 = input + "14"
    val step15 = input + "15"
    val step16 = input + "16"
    val step17 = input + "17"
    val step18 = input + "18"
    val step19 = input + "19"
    val step20 = input + "20"
    val step21 = input + "21"
    val step22 = input + "22"
    val step23 = input + "23"
    val step24 = input + "24"
    val step25 = input + "25"
    val step26 = input + "26"
    val step27 = input + "27"
    val step28 = input + "28"
    val step29 = input + "29"
    val step30 = input + "30"
    val step31 = input + "31"
    val step32 = input + "32"
    val step33 = input + "33"
    val step34 = input + "34"
    val step35 = input + "35"
    val step36 = input + "36"
    val step37 = input + "37"
    val step38 = input + "38"
    return step38
}
