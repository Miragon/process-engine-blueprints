/** Eight conditions in a row: 256 paths. */
public class NPathComplexity {

    public int countRentable(String bike) {
        int rentable = 0;
        if (bike.startsWith("city")) {
            rentable++;
        }
        if (bike.startsWith("road")) {
            rentable++;
        }
        if (bike.startsWith("cargo")) {
            rentable++;
        }
        if (bike.startsWith("gravel")) {
            rentable++;
        }
        if (bike.startsWith("mountain")) {
            rentable++;
        }
        if (bike.startsWith("folding")) {
            rentable++;
        }
        if (bike.startsWith("tandem")) {
            rentable++;
        }
        if (bike.startsWith("kids")) {
            rentable++;
        }
        return rentable;
    }
}
