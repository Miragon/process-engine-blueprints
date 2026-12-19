/** Three returns, one more than allowed. */
public class ReturnCount {

    public String rateOf(String day) {
        if (day.isEmpty()) {
            return "unknown";
        }
        if (day.startsWith("S")) {
            return "weekend";
        }
        return "weekday";
    }
}
