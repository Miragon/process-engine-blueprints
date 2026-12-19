/** Three nested ifs, one more than allowed. */
public class NestedIfDepth {

    public boolean isRentable(boolean available, boolean paid, boolean insured) {
        if (available) {
            if (paid) {
                if (insured) {
                    return true;
                }
            }
        }
        return false;
    }
}
