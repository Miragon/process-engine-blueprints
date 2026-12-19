/** Three nested try blocks, one more than allowed. */
public class NestedTryDepth {

    public int parse(String number) {
        try {
            try {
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
}
