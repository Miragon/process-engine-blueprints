import org.junit.jupiter.api.Test

// expect: FunctionNaming
fun `reads like a sentence`() = Unit

// allowed: the shared architecture rules are tests in src/main, named like sentences
@Test
fun `reads like a test`() = Unit
