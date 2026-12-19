/** Cognitive complexity 11 at a cyclomatic complexity of 7: every condition sits inside the loop. */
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
