/** Only static methods, but a public constructor; Checkstyle checks top-level classes only. */
// expect: HideUtilityClassConstructor
public class UtilityClass {

    public static String name() {
        return "bike";
    }
}
