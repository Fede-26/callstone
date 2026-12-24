package top.zotti.callstone.engine.modem

/**
 * FX.25: Reed-Solomon error correction around an ordinary frame, from the specification of the Stensat Group, 2006.
 * A receiver without FX.25 still finds the frame inside the block.
 */
internal object Fx25 {
    /** The sizes, in bytes, of the block that follows a [tag]. A tag travels with its lowest bit first. */
    class Mode(tag: ULong, val data: Int, val check: Int) {
        val tag = tag.toLong()
        val size = data + check
    }

    val modes = listOf(
        Mode(0xB74DB7DF8A532F3EuL, 239, 16), Mode(0x26FF60A600CC8FDEuL, 128, 16), Mode(0xC7DC0508F3D9B09EuL, 64, 16),
        Mode(0x8F056EB4369660EEuL, 32, 16), Mode(0x6E260B1AC5835FAEuL, 223, 32), Mode(0xFF94DC634F1CFF4EuL, 128, 32),
        Mode(0x1EB7B9CDBC09C00EuL, 64, 32), Mode(0xDBF869BD2DBB1776uL, 32, 32), Mode(0x3ADB0C13DEAE2836uL, 191, 64),
        Mode(0xAB69DB6A543188D6uL, 128, 64), Mode(0x4A4ABEC4A724B796uL, 64, 64),
    )

    /** The mode whose tag is in [bits], the newest one on top. The tags differ in many more than eight bits. */
    fun match(bits: Long): Mode? = modes.find { (bits xor it.tag).countOneBits() <= 8 }

    /** The smallest mode with this many [check] bytes and room for [data] bytes, or null. */
    fun choose(data: Int, check: Int): Mode? = modes.filter { it.check == check && it.data >= data }.minByOrNull { it.data }

    // The field with 256 elements, polynomial 0x11D. Powers twice in a row, to add two logarithms without a remainder.
    private val power = IntArray(510)
    private val logarithm = IntArray(256)

    init {
        var x = 1
        for (i in 0 until 255) {
            power[i] = x
            power[i + 255] = x
            logarithm[x] = i
            x = x shl 1
            if (x and 0x100 != 0) x = x xor 0x11D
        }
    }

    private fun times(a: Int, b: Int) = if (a == 0 || b == 0) 0 else power[logarithm[a] + logarithm[b]]

    private fun over(a: Int, b: Int) = if (a == 0) 0 else power[logarithm[a] + 255 - logarithm[b]]

    /** Writes the check bytes after the data of [block]. */
    fun encode(mode: Mode, block: ByteArray) {
        val n = mode.check
        // The highest power first.
        val generator = IntArray(n + 1).also { it[0] = 1 }
        for (root in 1..n) for (j in root downTo 1) generator[j] = generator[j] xor times(generator[j - 1], power[root])
        val rest = IntArray(n)
        // Zeros that nobody sends fill the space between data and check, up to a block of 255.
        for (i in 0 until 255 - n) {
            val feedback = (if (i < mode.data) block[i].toInt() and 0xFF else 0) xor rest[0]
            rest.copyInto(rest, 0, 1)
            rest[n - 1] = 0
            for (j in 0 until n) rest[j] = rest[j] xor times(generator[j + 1], feedback)
        }
        for (i in 0 until n) block[mode.data + i] = rest[i].toByte()
    }

    /** Repairs [block] in place. Returns the number of wrong bytes, or null if there are too many. */
    fun correct(mode: Mode, block: ByteArray): Int? {
        val n = mode.check
        val syndrome = IntArray(n) { j ->
            var sum = 0
            for (i in 0 until mode.size) {
                sum = times(sum, power[j + 1]) xor (block[i].toInt() and 0xFF)
                // Skip the zeros between data and check at once.
                if (i == mode.data - 1 && sum != 0) sum = power[(logarithm[sum] + (255 - mode.size) * (j + 1)) % 255]
            }
            sum
        }
        if (syndrome.all { it == 0 }) return 0

        // Berlekamp-Massey: the polynomial whose roots are the places of the wrong bytes.
        val locator = IntArray(n + 1).also { it[0] = 1 }
        var before = locator.copyOf()
        var wrong = 0
        var gap = 1
        var scale = 1
        for (j in 0 until n) {
            var error = syndrome[j]
            for (i in 1..wrong) error = error xor times(locator[i], syndrome[j - i])
            if (error == 0) {
                gap++
                continue
            }
            val factor = over(error, scale)
            val copy = locator.copyOf()
            for (i in gap..n) locator[i] = locator[i] xor times(factor, before[i - gap])
            if (2 * wrong <= j) {
                wrong = j + 1 - wrong
                before = copy
                scale = error
                gap = 1
            } else {
                gap++
            }
        }
        if (wrong > n / 2) return null

        val evaluator = IntArray(n) { i -> (0..minOf(i, wrong)).fold(0) { sum, j -> sum xor times(locator[j], syndrome[i - j]) } }

        // Try every place that was sent. A root elsewhere means that the block is beyond repair.
        val repairs = ArrayList<Pair<Int, Int>>()
        for (i in 0 until mode.size) {
            val exponent = if (i < mode.data) 254 - i else mode.size - 1 - i
            val inverse = power[(255 - exponent) % 255]
            if ((wrong downTo 0).fold(0) { sum, j -> times(sum, inverse) xor locator[j] } != 0) continue
            val square = times(inverse, inverse)
            val odd = if (wrong % 2 == 1) wrong else wrong - 1
            val slope = (odd downTo 1 step 2).fold(0) { sum, j -> times(sum, square) xor locator[j] }
            val top = (n - 1 downTo 0).fold(0) { sum, j -> times(sum, inverse) xor evaluator[j] }
            if (slope == 0) return null
            repairs += i to over(top, slope)
        }
        if (repairs.size < wrong) return null
        for ((i, value) in repairs) block[i] = (block[i].toInt() xor value).toByte()
        return wrong
    }
}
