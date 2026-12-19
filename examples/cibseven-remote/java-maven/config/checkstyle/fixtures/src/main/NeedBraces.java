/** An if without braces. */
public class NeedBraces {

    public void rent(boolean available, StringBuilder log) {
        if (available)
            log.append("rented");
    }
}
