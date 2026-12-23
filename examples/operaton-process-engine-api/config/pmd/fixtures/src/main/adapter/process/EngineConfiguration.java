package adapter.process;

/** Hand-written code next to the generated files is analysed like any other. */
public class EngineConfiguration {

    // expect: CognitiveComplexity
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
