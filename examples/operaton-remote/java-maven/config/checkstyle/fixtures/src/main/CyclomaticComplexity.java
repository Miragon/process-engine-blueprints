/** Cyclomatic complexity 11: one branch per day of the week and then some. */
public class CyclomaticComplexity {

    public String rateOf(String day) {
        return switch (day) {
            case "MON" -> "weekday";
            case "TUE" -> "weekday";
            case "WED" -> "weekday";
            case "THU" -> "weekday";
            case "FRI" -> "weekday";
            case "SAT" -> "weekend";
            case "SUN" -> "weekend";
            case "HOLIDAY" -> "holiday";
            case "BRIDGE" -> "holiday";
            case "EVE" -> "holiday";
            default -> "unknown";
        };
    }
}
