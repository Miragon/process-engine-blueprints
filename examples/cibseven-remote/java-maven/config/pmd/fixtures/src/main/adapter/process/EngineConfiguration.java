package adapter.process;

/** Hand-written code in adapter.process is analysed like any other: cognitive complexity 11. */
public class EngineConfiguration {

    public int countRentable(java.util.List<String> bikes) {
        int rentable = 0;
        for (String bike : bikes) {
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
        }
        return rentable;
    }
}
