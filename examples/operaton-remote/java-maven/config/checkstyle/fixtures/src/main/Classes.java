/** The checks on classes, each on a nested class of its own. */
public class Classes {

    // expect: FinalClass
    public static class OnlyPrivateConstructors {

        private OnlyPrivateConstructors() {
        }

        public String name() {
            return "bike";
        }
    }

    public interface Named {

        // expect: RedundantModifier
        public String name();
    }

    public static class EqualsOnly {

        // expect: EqualsHashCode
        @Override
        public boolean equals(Object other) {
            return other instanceof EqualsOnly;
        }
    }
}
