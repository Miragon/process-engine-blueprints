/** Four nested blocks, one more than allowed. */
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
