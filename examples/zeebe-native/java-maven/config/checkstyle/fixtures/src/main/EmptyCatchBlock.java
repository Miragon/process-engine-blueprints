/** A caught exception that disappears. */
public class EmptyCatchBlock {

    public void parse(String number) {
        try {
            Integer.parseInt(number);
        } catch (NumberFormatException exception) {
        }
    }
}
