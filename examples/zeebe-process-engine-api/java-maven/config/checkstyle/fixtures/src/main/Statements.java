/** The checks on statements and expressions. */
public class Statements {

    // expect: EmptyBlock
    static {
    }

    public void parse(String number) {
        try {
            Integer.parseInt(number);
        // expect: EmptyCatchBlock
        } catch (NumberFormatException exception) {
        }
    }

    public void rent(boolean available, StringBuilder log) {
        // expect: EmptyStatement
        ;
        // expect: NeedBraces
        if (available)
            log.append("rented");
        // expect: OneStatementPerLine
        log.append("rented"); log.append("returned");
    }

    public void log(String day, StringBuilder log) {
        // expect: MissingSwitchDefault
        switch (day) {
            case "MON":
                log.append("weekday");
                break;
        }
    }

    public boolean isRentable(boolean available) {
        // expect: SimplifyBooleanExpression
        return available == true;
    }

    public boolean isPaid(boolean paid) {
        // expect: SimplifyBooleanReturn
        if (paid) {
            return true;
        } else {
            return false;
        }
    }

    public String name(String bike) {
        // expect: UnnecessaryParentheses
        return (bike);
    }

    public String names() {
        // expect: MultipleVariableDeclarations
        String first = "city", second = "road";
        return first + second;
    }

    // expect: ModifierOrder
    static public String model() {
        return "city";
    }

    public int dailyRate() {
        // expect: MagicNumber
        return 42;
    }

    // expect: ReturnCount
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
