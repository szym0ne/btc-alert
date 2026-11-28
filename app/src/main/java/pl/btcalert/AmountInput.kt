package pl.btcalert

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * Pola z kwotą. W polu trzymamy "surową" liczbę (cyfry i najwyżej jeden separator dziesiętny),
 * a separatory tysięcy dokłada tylko wyświetlanie ([ThousandsSeparatorTransformation]).
 * Dzięki temu kursor nie skacze, a zapisywana jest sama liczba.
 */
object AmountInput {
    private const val MAX_INT_DIGITS = 10
    private const val MAX_FRACTION_DIGITS = 2

    /** (separator tysięcy, separator dziesiętny): po polsku spacja i przecinek, po angielsku przecinek i kropka. */
    fun symbols(locale: Locale): Pair<Char, Char> {
        val s = DecimalFormatSymbols.getInstance(locale)
        return s.groupingSeparator to s.decimalSeparator
    }

    /**
     * Porządkuje to, co wpisał lub wkleił użytkownik, np. "96 412,5" → "96412,5".
     * Separator tysięcy wpisany ręcznie (po angielsku przecinek: "100,000") jest pomijany –
     * i tak dokłada go wyświetlanie. Po polsku przecinek i kropka oznaczają część dziesiętną.
     */
    fun sanitize(
        input: String,
        groupingSep: Char,
        decimalSep: Char,
        fractionDigits: Int = MAX_FRACTION_DIGITS,
    ): String {
        val cleaned = input.filter { (it.isDigit() || it == ',' || it == '.') && it != groupingSep }
        if (cleaned.count { it == ',' || it == '.' } > 1) {
            // Wklejona liczba z separatorami tysięcy, np. "96,412.50" albo "1.000.000".
            return parsePrice(cleaned)?.let { toRaw(it, decimalSep, fractionDigits) }
                ?: cleaned.filter { it.isDigit() }.take(MAX_INT_DIGITS)
        }
        val sepIndex = cleaned.indexOfFirst { it == ',' || it == '.' }
        val intPart = (if (sepIndex < 0) cleaned else cleaned.substring(0, sepIndex)).take(MAX_INT_DIGITS)
        val intTrimmed = intPart.trimStart('0').ifEmpty { if (intPart.isNotEmpty() || sepIndex >= 0) "0" else "" }
        // Waluty bez części dziesiętnej (JPY) – separator dziesiętny jest pomijany.
        if (sepIndex < 0 || fractionDigits == 0) return intTrimmed
        return intTrimmed + decimalSep + cleaned.substring(sepIndex + 1).take(fractionDigits)
    }

    /** Surowy tekst z pola → liczba (separator dziesiętny może być przecinkiem albo kropką). */
    fun parse(raw: String): Double? =
        raw.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 && !it.isInfinite() }

    /** Liczba → surowy tekst do pola, np. 96412.5 → "96412,5" po polsku. */
    fun toRaw(value: Double, decimalSep: Char, fractionDigits: Int = MAX_FRACTION_DIGITS): String =
        BigDecimal.valueOf(value)
            .setScale(fractionDigits, RoundingMode.HALF_UP)
            .stripTrailingZeros()
            .toPlainString()
            .replace('.', decimalSep)

    /**
     * Przelicza kwotę z pola przy zmianie waluty: × [ratio] (stosunek cen BTC w nowej i starej
     * walucie) i zaokrągla do pełnych jednostek. Puste pole zostaje puste.
     */
    fun convert(raw: String, ratio: Double, decimalSep: Char): String {
        val value = parse(raw) ?: return raw
        return toRaw(Math.round(value * ratio).toDouble(), decimalSep, fractionDigits = 0)
    }
}

/** Wyświetla "1000000" jako "1 000 000" (po polsku) albo "1,000,000" (po angielsku). */
class ThousandsSeparatorTransformation(
    private val grouping: Char,
    private val decimal: Char,
) : VisualTransformation {

    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        val sepIndex = raw.indexOfFirst { it == ',' || it == '.' }
        val intPart = if (sepIndex < 0) raw else raw.substring(0, sepIndex)
        val n = intPart.length
        val out = buildString {
            intPart.forEachIndexed { i, c ->
                if (i > 0 && (n - i) % 3 == 0) append(grouping)
                append(c)
            }
            if (sepIndex >= 0) {
                append(decimal)
                append(raw, sepIndex + 1, raw.length)
            }
        }
        val totalSeparators = if (n > 0) (n - 1) / 3 else 0

        val mapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int {
                val o = offset.coerceIn(0, raw.length)
                val separators = if (o >= n) totalSeparators else (1 until o).count { (n - it) % 3 == 0 }
                return (o + separators).coerceIn(0, out.length)
            }

            override fun transformedToOriginal(offset: Int): Int {
                val t = offset.coerceIn(0, out.length)
                var original = 0
                for (o in 0..raw.length) {
                    if (originalToTransformed(o) <= t) original = o else break
                }
                return original
            }
        }
        return TransformedText(AnnotatedString(out), mapping)
    }

    override fun equals(other: Any?): Boolean =
        other is ThousandsSeparatorTransformation && other.grouping == grouping && other.decimal == decimal

    override fun hashCode(): Int = 31 * grouping.hashCode() + decimal.hashCode()
}
