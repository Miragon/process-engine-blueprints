/** An if that returns a boolean literal on each branch. */
public class SimplifyBooleanReturn {

    public boolean isRentable(boolean available) {
        if (available) {
            return true;
        } else {
            return false;
        }
    }
}
