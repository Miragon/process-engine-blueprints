/** equals without hashCode. */
public class EqualsHashCode {

    @Override
    public boolean equals(Object other) {
        return other instanceof EqualsHashCode;
    }
}
