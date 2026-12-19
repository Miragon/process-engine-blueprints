import org.springframework.context.annotation.Configuration;

/** Allowed: Spring instantiates a configuration class. */
@Configuration
public class HideUtilityClassConstructorOfAConfiguration {

    public static String name() {
        return "bike";
    }
}
