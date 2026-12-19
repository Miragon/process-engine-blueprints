/** Allowed: a JPA entity takes one constructor argument per column. */
public class BikeEntity {

    private final String columns;

    public BikeEntity(String a, String b, String c, String d, String e, String f, String g, String h) {
        this.columns = a + b + c + d + e + f + g + h;
    }

    public String columns() {
        return columns;
    }
}
