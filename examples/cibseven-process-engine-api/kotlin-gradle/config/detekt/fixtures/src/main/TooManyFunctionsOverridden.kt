import java.util.AbstractList

/** Allowed: the functions an interface dictates do not count, only those a class adds of its own. */
class TooManyFunctionsOverridden(
    private val bikes: Array<String>,
) : AbstractList<String>() {
    override val size: Int get() = bikes.size

    override fun get(index: Int) = bikes[index]

    override fun isEmpty() = bikes.isEmpty()

    override fun contains(element: String) = bikes.contains(element)

    override fun indexOf(element: String) = bikes.indexOf(element)

    override fun lastIndexOf(element: String) = bikes.lastIndexOf(element)

    override fun iterator() = bikes.iterator()

    override fun containsAll(elements: Collection<String>) = elements.all { bikes.contains(it) }

    override fun subList(fromIndex: Int, toIndex: Int) = bikes.toList().subList(fromIndex, toIndex)

    override fun listIterator() = bikes.toList().listIterator()

    override fun listIterator(index: Int) = bikes.toList().listIterator(index)

    override fun hashCode() = bikes.contentHashCode()

    override fun equals(other: Any?) = other is TooManyFunctionsOverridden && bikes.contentEquals(other.bikes)

    override fun toString() = bikes.joinToString()
}
