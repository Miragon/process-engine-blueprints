/** A switch without a default. */
public class MissingSwitchDefault {

    public void log(String day, StringBuilder log) {
        switch (day) {
            case "MON":
                log.append("weekday");
                break;
        }
    }
}
