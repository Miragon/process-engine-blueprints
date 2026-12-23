package adapter.process;

/** Allowed: the build excludes the files bpmn-to-code generates, so PMD skips this one, complexity and all. */
public class FixtureProcessApi {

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
