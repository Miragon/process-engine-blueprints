/** Three nested loops, one more than allowed. */
public class NestedForDepth {

    public int count(int[][][] fleets) {
        int count = 0;
        for (int[][] fleet : fleets) {
            for (int[] station : fleet) {
                for (int bike : station) {
                    count += bike;
                }
            }
        }
        return count;
    }
}
