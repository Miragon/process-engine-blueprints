/** The complexity and size limits, each one beyond its limit. */
public class Complexity {

    // expect: CyclomaticComplexity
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

    // expect: NPathComplexity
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

    // expect: MethodLength#methodLength
    public String longMethod(String input) {
        String step1 = input + "1";
        String step2 = input + "2";
        String step3 = input + "3";
        String step4 = input + "4";
        String step5 = input + "5";
        String step6 = input + "6";
        String step7 = input + "7";
        String step8 = input + "8";
        String step9 = input + "9";
        String step10 = input + "10";
        String step11 = input + "11";
        String step12 = input + "12";
        String step13 = input + "13";
        String step14 = input + "14";
        String step15 = input + "15";
        String step16 = input + "16";
        String step17 = input + "17";
        String step18 = input + "18";
        String step19 = input + "19";
        String step20 = input + "20";
        String step21 = input + "21";
        String step22 = input + "22";
        String step23 = input + "23";
        String step24 = input + "24";
        String step25 = input + "25";
        String step26 = input + "26";
        String step27 = input + "27";
        String step28 = input + "28";
        String step29 = input + "29";
        String step30 = input + "30";
        String step31 = input + "31";
        String step32 = input + "32";
        String step33 = input + "33";
        String step34 = input + "34";
        String step35 = input + "35";
        String step36 = input + "36";
        String step37 = input + "37";
        String step38 = input + "38";
        return step38;
    }

    public boolean isRentable(boolean available, boolean paid, boolean insured) {
        if (available) {
            if (paid) {
                // expect: NestedIfDepth
                if (insured) {
                    return true;
                }
            }
        }
        return false;
    }

    public int count(int[][][] fleets) {
        int count = 0;
        for (int[][] fleet : fleets) {
            for (int[] station : fleet) {
                // expect: NestedForDepth
                for (int bike : station) {
                    count += bike;
                }
            }
        }
        return count;
    }

    public int parse(String number) {
        try {
            try {
                // expect: NestedTryDepth
                try {
                    return Integer.parseInt(number);
                } finally {
                    number.trim();
                }
            } finally {
                number.strip();
            }
        } finally {
            number.isBlank();
        }
    }

    // expect: ParameterNumber
    public String quote(String a, String b, String c, String d, String e, String f, String g, String h) {
        return a + b + c + d + e + f + g + h;
    }
}
