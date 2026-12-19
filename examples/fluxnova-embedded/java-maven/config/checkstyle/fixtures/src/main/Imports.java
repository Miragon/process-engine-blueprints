// expect: AvoidStarImport
import java.time.*;
// allowed: java.util may be imported with a wildcard
import java.util.*;
// expect: RedundantImport, UnusedImports
import java.lang.String;
// expect: UnusedImports
import java.time.Duration;

/** The import checks. */
public class Imports {

    public List<Instant> times() {
        return new ArrayList<>();
    }
}
