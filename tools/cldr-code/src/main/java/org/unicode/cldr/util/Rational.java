package org.unicode.cldr.util;

import com.google.common.base.Splitter;
import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableMap;
import com.google.common.collect.ImmutableSortedSet;
import com.google.common.collect.Streams;
import com.google.common.math.BigIntegerMath;
import com.ibm.icu.number.LocalizedNumberFormatter;
import com.ibm.icu.number.Notation;
import com.ibm.icu.number.NumberFormatter;
import com.ibm.icu.number.NumberFormatter.GroupingStrategy;
import com.ibm.icu.number.Precision;
import com.ibm.icu.text.UnicodeSet;
import com.ibm.icu.util.Freezable;
import com.ibm.icu.util.ICUException;
import com.ibm.icu.util.Output;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.unicode.cldr.util.FullUnitConverter.Log;

/**
 * Rational number class, for higher precision. Uses two BigIntegers internally.
 * <li>0/0 == NaN
 * <li>1/0 == INF
 * <li>-1/0 => -INF
 * <li>0/1 => 0
 * <li>0/-1 => -0 // as with double
 *
 *     <p>Invariants:
 * <li>The internal fraction is always the reduced form; that is, gcd(numerator, denominator) = 1
 * <li>If the denominator is 0, then the numerator is one of (-1, 0, 1)
 * <li>If the numerator is 0, then the denominator is one of (-1, 0, 1).
 *
 *     <p>There is little attempt to optimize, since it will just be used for testing and data
 *     production within CLDR.
 *
 * @author markdavis
 */
public final class Rational extends Number implements Comparable<Rational> {

    private static final Rational THREE = Rational.of(3);

    private static final long serialVersionUID = 1L;

    public final BigInteger numerator;
    public final BigInteger denominator;

    static final BigInteger BI_TWO = BigInteger.valueOf(2);
    static final BigInteger BI_FIVE = BigInteger.valueOf(5);
    static final BigInteger BI_MINUS_ONE = BigInteger.valueOf(-1);
    static final BigInteger BI_TEN = BigInteger.valueOf(10);

    static final BigDecimal BD_TWO = BigDecimal.valueOf(2);
    static final BigDecimal BD_FIVE = BigDecimal.valueOf(5);

    static final Double DOUBLE_NEGATIVE_ZERO = Double.valueOf(-0d);

    // Constraints:
    //   always stored in normalized form.
    //   no common factor > 1 (reduced)
    //   denominator never negative
    //   if numerator is zero, denominator is 1 or 0
    //   if denominator is zero, numerator is 1, -1, or 0

    // NOTE, the constructor doesn't do any checking, so everything other than these goes
    // through Rational.of(...), except where explicitly marked as safe.

    public static final Rational ZERO = new Rational(BigInteger.ZERO, BigInteger.ONE);
    public static final Rational ONE = new Rational(BigInteger.ONE, BigInteger.ONE);
    public static final Rational NaN = new Rational(BigInteger.ZERO, BigInteger.ZERO);
    public static final Rational INFINITY = new Rational(BigInteger.ONE, BigInteger.ZERO);

    public static final Rational NEGATIVE_ONE = ONE.negate();
    public static final Rational NEGATIVE_ZERO = ZERO.negate(); // following double
    public static final Rational NEGATIVE_INFINITY = INFINITY.negate();

    public static final Rational TWO = new Rational(BI_TWO, BigInteger.ONE);
    public static final Rational FIVE = new Rational(BI_FIVE, BigInteger.ONE);
    public static final Rational TEN = new Rational(BI_TEN, BigInteger.ONE);
    public static final Rational TENTH = TEN.reciprocal();

    public static final char REPTEND_MARKER = '˙';
    public static final String APPROX = "~";

    public static class RationalParser implements Freezable<RationalParser> {

        public static final RationalParser BASIC = new RationalParser().freeze();

        private static final Splitter slashSplitter = Splitter.on('/').trimResults();
        private static final Splitter starSplitter = Splitter.on('*').trimResults();

        private Map<String, Rational> constants;
        private Map<String, String> constantStatus;

        public RationalParser() {
            constants = new LinkedHashMap<>();
            constantStatus = new LinkedHashMap<>();
        }

        public RationalParser(
                Map<String, Rational> constants2, Map<String, String> constantStatus2) {
            frozen = false;
            constants = new LinkedHashMap<>(constants2);
            constantStatus = new LinkedHashMap<>(constantStatus2);
        }

        static final Pattern ALLOWED_IN_CONSTANTS =
                Pattern.compile("[A-Za-z]([A-Za-z0-9_]*[A-Za-z0-9])?");

        public RationalParser addConstant(String id, String value, String status) {
            if (!ALLOWED_IN_CONSTANTS.matcher(id).matches()) {
                throw new IllegalArgumentException("Disallowed character in " + id);
            }
            final Rational parsed = parse(value);
            if (constants.put(id, parsed) != null) {
                throw new IllegalArgumentException("Can't reset constant " + id + " = " + value);
            }
            if (status != null) {
                constantStatus.put(id, status);
            }
            return this;
        }

        /*
         * input = comp (/ comp)?
         * comp = comp2 (* comp2)*
         * comp2 = digits (. digits)? | constant
         * */

        public Rational parse(String input) {
            input = input.trim();
            switch (input) {
                case "NaN":
                    return NaN;
                case "∞":
                    return INFINITY;
                case "-∞":
                    return NEGATIVE_INFINITY;
            }
            if (input.startsWith(APPROX)) {
                input = input.substring(1);
            }
            input = input.replace(",", ""); // allow commas anywhere
            List<String> comps = slashSplitter.splitToList(input); // get num/den
            try {
                switch (comps.size()) {
                    case 1:
                        return process(comps.get(0));
                    case 2:
                        return process(comps.get(0)).divide(process(comps.get(1)));
                    default:
                        throw new IllegalArgumentException("too many slashes in " + input);
                }
            } catch (Exception e) {
                throw new ICUException("bad input: " + input, e);
            }
        }

        private Rational process(String string) {
            Rational result = null;
            string = string.replace(HUMAN_EXPONENT, "E");
            for (String comp : starSplitter.split(string)) {
                Rational ratComp = process2(comp);
                result = result == null ? ratComp : result.multiply(ratComp);
            }
            return result;
        }

        static final UnicodeSet ALLOWED_CHARS =
                new UnicodeSet("[-A-Za-z0-9_]").add(REPTEND_MARKER).freeze();

        private Rational process2(String input) {
            final char firstChar = input.charAt(0);
            if (firstChar == '-' || (firstChar >= '0' && firstChar <= '9')) {
                int pos = input.indexOf(REPTEND_MARKER);
                if (pos < 0) {
                    return Rational.of(new BigDecimal(input));
                }
                if (!input.contains(".")) {
                    throw new IllegalArgumentException(
                            "The " + REPTEND_MARKER + " can only occur after '.'");
                } else if (pos == input.length()) {
                    throw new IllegalArgumentException(
                            "Must have at least one digit after " + REPTEND_MARKER);
                }
                // handle repeating fractions
                String reptend = input.substring(pos + 1);
                int rlen = reptend.length();
                input = input.substring(0, pos) + reptend;

                BigDecimal rf = new BigDecimal(input);
                BigDecimal rfPow = new BigDecimal(input + reptend).scaleByPowerOfTen(rlen);
                BigDecimal num = rfPow.subtract(rf);

                Rational result = Rational.of(num);
                Rational den =
                        Rational.of(
                                BigDecimal.ONE
                                        .scaleByPowerOfTen(rlen)
                                        .subtract(BigDecimal.ONE)); // could optimize
                return result.divide(den);
            } else {
                if (!ALLOWED_CHARS.containsAll(input)) {
                    throw new IllegalArgumentException("Bad characters in: " + input);
                }
                Rational result = constants.get(input);
                if (result == null) {
                    throw new IllegalArgumentException("Constant not defined: " + input);
                }
                return result;
            }
        }

        boolean frozen = false;

        @Override
        public boolean isFrozen() {
            return frozen;
        }

        @Override
        public RationalParser freeze() {
            if (!frozen) {
                frozen = true;
                constants = ImmutableMap.copyOf(constants);
                constantStatus = ImmutableMap.copyOf(constantStatus);
            }
            return this;
        }

        @Override
        public RationalParser cloneAsThawed() {
            return new RationalParser(constants, constantStatus);
        }

        public Map<String, Rational> getConstants() {
            return constants;
        }
    }

    public static Rational of(long numerator, long denominator) {
        return Rational.of(BigInteger.valueOf(numerator), BigInteger.valueOf(denominator));
    }

    public static Rational of(long numerator) {
        return Rational.of(BigInteger.valueOf(numerator), BigInteger.ONE);
    }

    public static Rational of(BigInteger numerator) {
        // ** NOTE: is already reduced, so safe to use constructor
        return new Rational(numerator, BigInteger.ONE);
    }

    public static Rational of(String simple) {
        return RationalParser.BASIC.parse(simple);
    }

    /** Main method for construction. Reduces arguments before creating Rational. */
    public static Rational of(BigInteger numerator, BigInteger denominator) {
        int dComparison = denominator.signum();
        if (dComparison == 0) {
            int nComparison = numerator.signum();
            return nComparison < 0 ? NEGATIVE_INFINITY : nComparison > 0 ? INFINITY : NaN;
        }
        if (numerator.signum() == 0) {
            return dComparison < 0 ? NEGATIVE_ZERO : ZERO;
        }
        if (dComparison < 0) {
            numerator = numerator.negate();
            denominator = denominator.negate();
        }
        BigInteger gcd = numerator.gcd(denominator);
        if (gcd.compareTo(BigInteger.ONE) > 0) {
            numerator = numerator.divide(gcd);
            denominator = denominator.divide(gcd);
        }

        // The private constructor doesn't check for unreduced fractions
        return new Rational(numerator, denominator);
    }

    /** WARNING — does not check that arguments are reduced. Don't call except when safe! */
    private Rational(BigInteger numerator, BigInteger denominator) {
        this.numerator = numerator;
        this.denominator = denominator;
    }

    public Rational add(Rational other) {
        boolean finite = isFinite();
        boolean otherFinite = other.isFinite();
        if (!finite || !otherFinite) {
            if (isNaN() || other.isNaN()) {
                return NaN;
            }
            if (finite == otherFinite) { // ∞ + -∞, or vice versa
                if (signum() != other.signum()) {
                    return NaN;
                } else {
                    return this;
                }
            } else if (finite) {
                return other;
            } else {
                return this;
            }
        }
        if (numerator.signum() == 0 && other.numerator.signum() == 0) { // handle -0 + 0
            // could only have denominators 1 or -1. To match double, only 0/-1 + 0/-1 return 0/-1
            if (denominator.signum() == -1 && other.denominator.signum() == -1) {
                return NEGATIVE_ZERO;
            } else {
                return ZERO;
            }
        }
        if (denominator.equals(other.denominator)) {
            return Rational.of(numerator.add(other.numerator), denominator);
        }
        BigInteger newNumerator =
                numerator.multiply(other.denominator).add(other.numerator.multiply(denominator));
        BigInteger newDenominator = denominator.multiply(other.denominator);
        return Rational.of(newNumerator, newDenominator);
    }

    public Rational subtract(Rational other) {
        return add(other.negate()); // for simplicity; could optimize
    }

    public Rational multiply(Rational other) {
        boolean thisNeg = (this.numerator.signum() < 0) ^ (this.denominator.signum() < 0);
        boolean otherNeg = (other.numerator.signum() < 0) ^ (other.denominator.signum() < 0);
        boolean resultNegative = thisNeg ^ otherNeg;

        BigInteger newNum = numerator.multiply(other.numerator);
        BigInteger newDen = denominator.multiply(other.denominator);

        if (newNum.signum() == 0 && newDen.signum() != 0) {
            return resultNegative ? NEGATIVE_ZERO : ZERO;
        }
        return Rational.of(newNum, newDen);
    }

    public Rational divide(Rational other) {
        // could be optimized
        return multiply(other.reciprocal());
    }

    public Rational pow(int i) {
        if (equals(Rational.NaN)) {
            return Rational.NaN;
        }
        if (i == 0) {
            return Rational.ONE;
        } else if (i < 0) {
            if (i == -1) {
                return reciprocal();
            }
            return Rational.of(denominator.pow(-i), numerator.pow(-i));
        } else if (i == 1) {
            return this;
        }
        return Rational.of(numerator.pow(i), denominator.pow(i));
    }

    public static Rational pow10(int i) {
        return i > 0 ? TEN.pow(i) : TENTH.pow(-i);
    }

    public Rational reciprocal() {
        return Rational.of(denominator, numerator);
    }

    /** Negate a value */
    public Rational negate() {
        // ** NOTE: is already reduced, so safe to use constructor
        if (numerator.signum() == 0 && denominator.signum() != 0) {
            return new Rational(numerator, denominator.negate()); // toggles 0/1 <-> 0/-1
        }
        return new Rational(numerator.negate(), denominator);
    }

    public BigDecimal toBigDecimal(MathContext mathContext) {
        if (!isFinite()) {
            throw new ArithmeticException(
                    "Cannot convert non-finite Rational to BigDecimal: " + this);
        }
        return new BigDecimal(numerator).divide(new BigDecimal(denominator), mathContext);
    }

    public BigDecimal toBigDecimal() {
        return toBigDecimal(MathContext.DECIMAL128); // prevent failures due to repeating fractions
    }

    @Override
    public double doubleValue() {
        if (!isFinite()) {
            switch (numerator.signum()) {
                case -1:
                    return Double.NEGATIVE_INFINITY;
                case 0:
                    return Double.NaN;
                case 1:
                    return Double.POSITIVE_INFINITY;
            }
        }
        if (equals(NEGATIVE_ZERO)) {
            return -0.0d;
        }
        return toBigDecimal(MathContext.DECIMAL64).doubleValue();
    }

    @Override
    public float floatValue() {
        if (!isFinite()) {
            switch (numerator.signum()) {
                case -1:
                    return Float.NEGATIVE_INFINITY;
                case 0:
                    return Float.NaN;
                case 1:
                    return Float.POSITIVE_INFINITY;
            }
        }
        if (equals(NEGATIVE_ZERO)) {
            return -0.0f;
        }
        return toBigDecimal(MathContext.DECIMAL32).floatValue();
    }

    public static Rational of(Number number) {
        if (number instanceof BigDecimal) {
            return of((BigDecimal) number);
        } else if (number instanceof BigInteger) {
            return of((BigInteger) number);
        } else if (number instanceof Rational) {
            return (Rational) number;
        } else if (number instanceof Long) {
            return of(number.longValue());
        } else {
            return Rational.of(number.doubleValue());
        }
    }

    public static Rational of(BigDecimal bigDecimal) {
        // scale()
        // If zero or positive, the scale is the number of digits to the right of the decimal point.
        // If negative, the unscaled value of the number is multiplied by ten to the power of the
        // negation of the scale.
        // For example, a scale of -3 means the unscaled value is multiplied by 1000.
        final int scale = bigDecimal.scale();
        final BigInteger unscaled = bigDecimal.unscaledValue();
        if (scale == 0) {
            return Rational.of(unscaled);
        } else if (scale >= 0) {
            return Rational.of(unscaled, BigDecimal.ONE.movePointRight(scale).toBigInteger());
        } else {
            // ** NOTE: is already reduced, so safe to use constructor
            return Rational.of(
                    unscaled.multiply(BigDecimal.ONE.movePointLeft(scale).toBigInteger()));
        }
    }

    public static Rational of(double doubleValue) {
        if (!Double.isFinite(doubleValue)) {
            if (Double.isNaN(doubleValue)) return Rational.NaN;
            return doubleValue < 0 ? Rational.NEGATIVE_INFINITY : Rational.INFINITY;
        }
        if (DOUBLE_NEGATIVE_ZERO.equals(doubleValue)) return Rational.NEGATIVE_ZERO;
        return of(new BigDecimal(doubleValue));
    }

    public enum FormatStyle {
        /**
         * Simple numerator / denominator, plain BigInteger.toString(), dropping " / 1". <br>
         * The spaces are thin space (2009).
         */
        plain,
        /**
         * Approximate value if small number of digits, dropping " / 1" <br>
         * The spaces are thin space (2009).
         */
        approx,
        /**
         * Repeating decimal where possible (otherwise = simple). The limit is 30 repeating digits.
         */
        repeating,
        /**
         * Repeating decimal where possible (otherwise = simple). The limit is 1000 repeating
         * digits.
         */
        repeatingAll,
        /**
         * Formatted numerator / denominator, dropping " / 1" <br>
         * The spaces are thin space (2009).
         */
        formatted,
        /** HTML Formatted numerator / denominator, using sup/sub, dropping "/1" */
        html,
        decimalApprox
    }

    @Override
    public String toString() {
        // could also return as "exact" decimal, if only factors of the denominator are 2 and 5
        return toString(FormatStyle.plain);
    }

    //    private static final BigInteger NUM_OR_DEN_LIMIT = BigInteger.valueOf(10000000);
    //    private static final BigInteger NUM_TIMES_DEN_LIMIT = BigInteger.valueOf(10000000);
    private static final BigInteger BIG_HIGH = BigInteger.valueOf(10000000);
    private static final double DOUBLE_HIGH = 10000000d;
    private static final double DOUBLE_LOW = 0.001d;

    static final String THIN_SPACE = "\u2009";
    static final String DIVIDER = "/";

    public String toString(MathContext mathContext) {
        return toString(mathContext, false);
    }

    public String toString(MathContext mathContext, boolean usePrecision) {
        if (denominator.signum() == 0) {
            switch (numerator.signum()) {
                case 0:
                    return "NaN";
                case 1:
                    return "∞";
                case -1:
                    return "-∞";
            }
        } else if (equals(NEGATIVE_ZERO)) {
            return "-0";
        }

        if (!usePrecision) {
            return toBigDecimal(mathContext).toPlainString();
        }
        int sigDigits = mathContext.getPrecision();
        BigDecimal bd =
                toBigDecimal(new MathContext(sigDigits + 10, mathContext.getRoundingMode()))
                        .round(mathContext);

        // 4. Adjust scale to enforce trailing zeros up to X significant digits
        int currentPrecision = bd.precision();
        int currentScale = bd.scale();
        int targetScale = sigDigits - (currentPrecision - currentScale);

        if (targetScale > currentScale) {
            bd = bd.setScale(targetScale, mathContext.getRoundingMode());
        }
        return bd.toPlainString();
    }

    public String toString(int significantDigits) {
        return toString(new MathContext(significantDigits, RoundingMode.HALF_EVEN));
    }

    public String toString(FormatStyle style) {
        if (denominator.signum() == 0) {
            switch (numerator.signum()) {
                case 0:
                    return "NaN";
                case 1:
                    return "∞";
                case -1:
                    return "-∞";
            }
        }
        if (equals(NEGATIVE_ZERO)) {
            return "-0";
        } else if (equals(ZERO)) {
            return "0";
        }

        boolean denIsOne = denominator.equals(BigInteger.ONE);
        BigInteger absNumerator = numerator.abs();
        String result;
        switch (style) {
            case plain:
                result = numerator + (denIsOne ? "" : DIVIDER + denominator);
                break;
            case decimalApprox:
                result = simpleFormat();
                break;
            case approx:
                if (denIsOne) {
                    if (absNumerator.compareTo(BIG_HIGH) < 0) {
                        result = formatGroup.format(numerator).toString();
                    } else {
                        result = replaceE(formatSciSigDig5.format(numerator).toString());
                    }
                } else {
                    int log10num = BigIntegerMath.log10(absNumerator, RoundingMode.UP);
                    int log10den = BigIntegerMath.log10(denominator, RoundingMode.UP);
                    if ((log10num <= 1 && log10den <= 4) || (log10num <= 4 && log10den <= 1)) {
                        result =
                                formatGroup.format(numerator)
                                        + DIVIDER
                                        + formatNoGroup.format(denominator);
                    } else {
                        result = simpleFormat();
                    }
                }
                break;
            default:
                Output<BigDecimal> newNumerator = new Output<>(new BigDecimal(numerator));
                final BigInteger newDenominator = minimalDenominator(newNumerator, denominator);
                final String numStr = formatGroup.format(newNumerator.value).toString();
                final String denStr = formatNoGroup.format(newDenominator).toString();
                denIsOne = newDenominator.equals(BigInteger.ONE);
                int limit = 1000;

                switch (style) {
                    case repeating:
                        limit = 30;
                    // fall through with smaller limit
                    case repeatingAll:
                        // if we come directly here, the limit is huge
                        result = toRepeating(limit);
                        if (result != null) { // null is returned if we can't fit into the limit
                            break;
                        }
                    // otherwise drop through to simple
                    case formatted:
                        // skip approximate test
                        result = denIsOne ? numStr : numStr + DIVIDER + denStr;
                        break;
                    case html:
                        // skip approximate test
                        return denIsOne
                                ? numStr
                                : "<sup>" + numStr + "</sup>" + "/<sub>" + denStr + "<sub>";
                    default:
                        throw new UnsupportedOperationException();
                }
        }
        Rational roundtrip = Rational.of(result);
        return replaceE(roundtrip.equals(this) ? result : APPROX + result);
    }

    private String simpleFormat() {
        String result;
        final double doubleValue = numerator.doubleValue() / denominator.doubleValue();
        double absDoubleValue = Math.abs(doubleValue);
        if (DOUBLE_LOW < absDoubleValue && absDoubleValue < DOUBLE_HIGH) {
            result = formatSigDig5.format(doubleValue).toString();
        } else {
            result = formatSciSigDig5.format(doubleValue).toString();
        }
        return result;
    }

    static final String HUMAN_EXPONENT = "×10ˆ";

    private String replaceE(String format2) {
        return format2.replace("E", HUMAN_EXPONENT);
    }

    private static final LocalizedNumberFormatter formatGroup =
            NumberFormatter.with().precision(Precision.unlimited()).locale(Locale.ENGLISH);

    private static final LocalizedNumberFormatter formatNoGroup =
            NumberFormatter.with()
                    .precision(Precision.unlimited())
                    .grouping(GroupingStrategy.OFF)
                    .locale(Locale.ENGLISH);

    private static final LocalizedNumberFormatter formatSigDig5 =
            NumberFormatter.with()
                    .precision(Precision.maxSignificantDigits(5))
                    .locale(Locale.ENGLISH);

    private static final LocalizedNumberFormatter formatSciSigDig5 =
            NumberFormatter.with()
                    .precision(Precision.maxSignificantDigits(5))
                    .notation(Notation.engineering())
                    .locale(Locale.ENGLISH);

    @Override
    /**
     * Compares two Rational numbers following java.lang.Double.compareTo semantics: -INF < negative
     * finite < -0 < +0 < positive finite < +INF < NaN
     *
     * <p>Note that: 1. -0 is strictly less than +0 (returns -1). 2. NaN is equal to NaN (returns
     * 0). 3. NaN is strictly greater than +INF (returns 1).
     */
    public int compareTo(Rational other) {
        // fast paths
        if (this == other) return 0;
        if (this.denominator.equals(other.denominator) && this.numerator.equals(other.numerator)) {
            return 0;
        }

        int c1 = category(this);
        int c2 = category(other);

        if (c1 != c2) {
            return Integer.compare(c1, c2);
        }

        // Categories 0 (-INF), 2 (-0), 3 (+0), 5 (+INF), and 6 (NaN) have unique canonical
        // representations.
        // If c1 == c2 for these categories, the two values are identical.
        if (c1 != 1 && c1 != 4) {
            return 0;
        }

        // Both numbers are finite non-zero with positive denominators (c1 == 1: negative, c1 == 4:
        // positive).
        return this.numerator
                .multiply(other.denominator)
                .compareTo(other.numerator.multiply(this.denominator));
    }

    /**
     * Returns ordering category:<br>
     * 0: -INF<br>
     * 1: negative finite<br>
     * 2: -0<br>
     * 3: +0<br>
     * 4: positive finite<br>
     * 5: +INF<br>
     * 6: NaN
     */
    private static int category(Rational r) {
        if (r.denominator.signum() == 0) {
            int s = r.numerator.signum();
            return s < 0 ? 0 : s > 0 ? 5 : 6; // -INF (0), +INF (5), NaN (6)
        }
        if (r.numerator.signum() == 0) {
            return r.denominator.signum() < 0 ? 2 : 3; // -0 (2), +0 (3)
        }
        return r.numerator.signum() < 0 ? 1 : 4; // negative finite (1), positive finite (4)
    }

    @Override
    /** Regular equality, but note that unlike double, NaN == NaN */
    public boolean equals(Object obj) {
        if (!(obj instanceof Rational)) return false;
        Rational other = (Rational) obj;
        return this.numerator.equals(other.numerator) && this.denominator.equals(other.denominator);
    }

    /** Regular equality, but note that unlike double, NaN == NaN */
    public boolean equals(Rational that) {
        if (this == that) return true;
        if (that == null) return false;
        return numerator.equals(that.numerator) && denominator.equals(that.denominator);
    }

    @Override
    public int hashCode() {
        return Objects.hash(numerator, denominator);
    }

    public Rational abs() {
        return (numerator.signum() < 0 || denominator.signum() < 0) ? this.negate() : this;
    }

    /**
     * Goal is to be able to display rationals in a short but exact form, like 1,234,567/3 or
     * 1.234567E21/3. To do this, find the smallest denominator (excluding powers of 2 and 5), and
     * modify the numerator in the same way.
     *
     * @param denominator TODO
     * @param current
     * @return
     */
    public static BigInteger minimalDenominator(
            Output<BigDecimal> outNumerator, BigInteger denominator) {
        if (denominator.equals(BigInteger.ONE) || denominator.equals(BigInteger.ZERO)) {
            return denominator;
        }
        BigInteger newDenominator = denominator;
        while (newDenominator.mod(BI_TWO).equals(BigInteger.ZERO)) {
            newDenominator = newDenominator.divide(BI_TWO);
            outNumerator.value = outNumerator.value.divide(BD_TWO);
        }
        while (newDenominator.mod(BI_FIVE).equals(BigInteger.ZERO)) {
            newDenominator = newDenominator.divide(BI_FIVE);
            outNumerator.value = outNumerator.value.divide(BD_FIVE);
        }
        return newDenominator;
    }

    public static class MutableLong {
        public long value;

        @Override
        public String toString() {
            return String.valueOf(value);
        }
    }

    public static class ContinuedFraction {
        public final List<BigInteger> sequence;

        public ContinuedFraction(Rational source) {
            List<BigInteger> _sequence = new ArrayList<>();
            while (true) {
                Rational floorRat = source.floor();
                BigInteger floor = floorRat.numerator;
                Rational remainder = source.subtract(Rational.of(floor, BigInteger.ONE));
                _sequence.add(floor);
                if (remainder.equals(Rational.ZERO)) {
                    break;
                }
                source = remainder.reciprocal();
            }
            sequence = ImmutableList.copyOf(_sequence);
        }

        public ContinuedFraction(long... items) {
            List<BigInteger> _sequence = new ArrayList<>();
            int count = 0;
            for (long item : items) {
                if (count != 0 && item < 0) {
                    throw new IllegalArgumentException("Only first item can be negative");
                }
                _sequence.add(BigInteger.valueOf(item));
                count++;
            }
            sequence = ImmutableList.copyOf(_sequence);
        }

        public Rational toRational(List<Rational> intermediates) {
            if (intermediates != null) {
                intermediates.clear();
            }
            BigInteger h0 = BigInteger.ZERO;
            BigInteger h1 = BigInteger.ONE;
            BigInteger k0 = BigInteger.ONE;
            BigInteger k1 = BigInteger.ZERO;
            for (BigInteger item : sequence) {
                BigInteger h2 = item.multiply(h1).add(h0);
                BigInteger k2 = item.multiply(k1).add(k0);
                if (intermediates != null) {
                    intermediates.add(Rational.of(h2, k2));
                }
                h0 = h1;
                h1 = h2;
                k0 = k1;
                k1 = k2;
            }
            if (intermediates != null) {
                Rational last = intermediates.get(intermediates.size() - 1);
                intermediates.remove(intermediates.size() - 1);
                return last;
            } else {
                return Rational.of(h1, k1);
            }
        }

        @Override
        public String toString() {
            return sequence.toString();
        }

        @Override
        public boolean equals(Object obj) {
            return sequence.equals(((ContinuedFraction) obj).sequence);
        }

        @Override
        public int hashCode() {
            return sequence.hashCode();
        }
    }

    /** Standard math floor(), largest integer less than or equal to this */
    public Rational floor() {
        if (!isFinite()) {
            return this;
        }
        BigInteger[] divRem = numerator.divideAndRemainder(denominator);
        BigInteger quotient = divRem[0];
        BigInteger remainder = divRem[1];

        // If remainder != 0 && negative, round down
        if (remainder.signum() != 0 && numerator.signum() < 0) {
            quotient = quotient.subtract(BigInteger.ONE);
        }
        return Rational.of(quotient, BigInteger.ONE);
    }

    /** Standard math ceil(), smallest integer greater than or equal to this */
    public Rational ceil() {
        if (!isFinite()) {
            throw new ArithmeticException("Infinite value or NaN");
        }
        BigInteger[] divRem = numerator.divideAndRemainder(denominator);
        BigInteger quotient = divRem[0];
        BigInteger remainder = divRem[1];

        // If remainder != 0 && positive round up
        if (remainder.signum() != 0 && numerator.signum() > 0) {
            quotient = quotient.add(BigInteger.ONE);
        }
        return Rational.of(quotient, BigInteger.ONE);
    }

    /** If NaN (0/0) returns Integer.MAX_VALUE, otherwise returns regular signum (-1, 0, 1). */
    public int signum() {
        int nSig = numerator.signum();
        if (nSig == 0) {
            switch (denominator.signum()) {
                case -1:
                    return -1;
                case 1:
                    return 1;
                case 0:
                    return Integer.MAX_VALUE;
            }
        }
        return nSig;
    }

    /** The symmetric difference of a and b is 2 * |a - b| / (|a| + |b|) */
    public Rational symmetricDiff(Rational b) {
        return equals(b) ? ZERO : subtract(b).abs().multiply(TWO).divide(abs().add(b.abs()));
    }

    /** Return repeating fraction, as long as the length is reasonable */
    private String toRepeating(int stringLimit) {
        BigInteger p = numerator;
        BigInteger q = denominator;
        StringBuilder s = new StringBuilder();

        // Edge cases
        final int pTo0 = p.signum();
        if (q.signum() == 0) {
            return pTo0 == 0 ? "NaN" : pTo0 > 0 ? "∞" : "-∞";
        }
        if (pTo0 == 0) {
            return "0";
        } else if (pTo0 < 0) {
            p = p.negate();
            s.append('-');
        }
        final int pToq = p.compareTo(q);
        if (pToq == 0) {
            s.append('1');
            return s.toString();
        } else if (pToq > 0) {
            BigInteger intPart = p.divide(q);
            s.append(formatNoGroup.format(intPart));
            p = p.remainder(q);
            if (p.signum() == 0) {
                return s.toString();
            }
        } else {
            s.append('0');
        }

        // main loop
        s.append(".");
        int pos = -1; // all places are right to the radix point
        Map<BigInteger, Integer> occurs = new HashMap<>();
        while (!occurs.containsKey(p)) {
            occurs.put(p, pos); // the position of the place with remainder p
            BigInteger p10 = p.multiply(BigInteger.TEN);
            BigInteger z = p10.divide(q); // index z of digit within: 0 ≤ z ≤ b-1
            p = p10.subtract(z.multiply(q)); // 0 ≤ p < q
            s = s.append(((char) ('0' + z.intValue()))); // append the character of the digit
            if (p.equals(BigInteger.ZERO)) {
                return s.toString();
            } else if (s.length() > stringLimit) {
                return null;
            }
            pos -= 1;
        }
        int L = occurs.get(p) - pos; // the length of the reptend (being < q)
        s.insert(s.length() - L, REPTEND_MARKER);
        return s.toString();
    }

    public boolean absIsPowerOfTen() {
        if (numerator.signum() == 0 || denominator.signum() == 0) {
            return false;
        }

        if (denominator.equals(BigInteger.ONE)) {
            return absIsPowerOfTen(numerator);
        }
        if (numerator.equals(BigInteger.ONE)) {
            return absIsPowerOfTen(denominator);
        }
        return false;
    }

    public static final Rational EPSILON = Rational.of(1, 1000000);

    /** Approximately equal when symmetric difference of a and b < epsilon (default EPSILON) */
    public boolean approximatelyEquals(Rational b, Rational epsilon) {
        return symmetricDiff(b).compareTo(epsilon) < 0;
    }

    public boolean approximatelyEquals(Rational b) {
        return approximatelyEquals(b, EPSILON);
    }

    public boolean approximatelyEquals(Number b) {
        return approximatelyEquals(Rational.of(b), EPSILON);
    }

    @Override
    public int intValue() {
        return toBigDecimal().intValue();
    }

    @Override
    public long longValue() {
        return toBigDecimal().longValue();
    }

    public boolean isFinite() {
        return denominator.signum() != 0;
    }

    public boolean isInteger() {
        return denominator.abs().equals(BigInteger.ONE);
    }

    public boolean isNaN() {
        return numerator.signum() == 0 && denominator.signum() == 0;
    }

    /** Numbers that need special handling in certain circumstances: -∞, -0, 0, ∞, NaN */
    public boolean isSpecial() {
        return numerator.signum() == 0 || denominator.signum() == 0;
    }

    /**
     * Rounds this Rational to the specified number of significant digits using HALF_EVEN rounding.
     */
    public Rational roundToSignificant(int significantDigits) {
        return roundToSignificant(significantDigits, RoundingMode.HALF_EVEN);
    }

    /**
     * Rounds this Rational to the specified number of significant digits using the given
     * RoundingMode. Supports HALF_UP, HALF_DOWN, and HALF_EVEN.
     */
    public Rational roundToSignificant(int significantDigits, RoundingMode roundingMode) {
        if (!isFinite()) {
            return this;
        }
        int firstDigitPosition = orderOfMagnitude() + 1;
        Rational increment = getIncrement(firstDigitPosition, significantDigits);
        return roundByIncrement(increment, roundingMode);
    }

    /**
     * The increment is the power of 10 that is just below the last significant digit. So with
     * 345.67 and 2 significant digits, the value is 10. So with 4 significant digits, the value is
     * 0.01.
     */
    public static Rational getIncrement(int firstDigit, int significantDigits) {
        return Rational.pow10(firstDigit - significantDigits);
    }

    /**
     * Returns roundByIncrement(increment, RoundingMode.HALF_EVEN)
     *
     * @param increment
     * @return
     */
    public Rational roundByIncrement(Rational increment) {
        return roundByIncrement(increment, RoundingMode.HALF_EVEN);
    }

    static final Rational LOG10_THREE = TWO;

    /**
     * Round an number V to an increment in the following way: the result is a number R such that R
     * is an integer multiple of increment, and |R - V| < increment. There may be one such number
     * (where V == R), but there are typically 2 such numbers, and the roundingMode is used to
     * choose between them.
     */
    public Rational roundByIncrement(Rational increment, RoundingMode roundingMode) {
        if (this.isNaN() || increment.isNaN() || increment.signum() == 0 || !this.isFinite()) {
            return this;
        }

        Rational scaled = this.divide(increment);
        BigInteger num = scaled.numerator;
        BigInteger den = scaled.denominator;

        // Use absolute values to compute magnitude quotient (q) and remainder (r)
        BigInteger absNum = num.abs();
        BigInteger absDen = den.abs();
        BigInteger[] divRem = absNum.divideAndRemainder(absDen);
        BigInteger q = divRem[0];
        BigInteger r = divRem[1];

        // If there is no remainder (r == 0), scaled is already an exact integer multiple
        if (r.signum() == 0) {
            return scaled.multiply(increment);
        }

        final boolean isNegative = num.signum() < 0;
        boolean roundUp = false;

        switch (roundingMode) {
            case CEILING:
                roundUp = !isNegative; // For negative numbers, do not increase magnitude
                break;

            case FLOOR:
                roundUp = isNegative; // For negative numbers, increase magnitude
                break;

            case UP:
                roundUp = true;
                break;

            case DOWN:
                roundUp = false;
                break;

            case HALF_UP:
            case HALF_DOWN:
            case HALF_EVEN:
                // Compare 2 * remainder against denominator
                int cmp = r.shiftLeft(1).compareTo(absDen);
                if (cmp > 0) {
                    roundUp = true;
                } else if (cmp < 0) {
                    roundUp = false;
                } else { // Exactly halfway
                    if (roundingMode == RoundingMode.HALF_UP) {
                        roundUp = true;
                    } else if (roundingMode == RoundingMode.HALF_DOWN) {
                        roundUp = false;
                    } else { // HALF_EVEN: round up if quotient q is odd
                        roundUp = q.testBit(0);
                    }
                }
                break;

            default:
                throw new UnsupportedOperationException(
                        "Unsupported rounding mode: " + roundingMode);
        }

        BigInteger roundedMagnitude = roundUp ? q.add(BigInteger.ONE) : q;
        BigInteger resultNum = isNegative ? roundedMagnitude.negate() : roundedMagnitude;

        return Rational.of(resultNum, BigInteger.ONE).multiply(increment);
    }

    /**
     * Returns floor(log10(|x|)), one minus the first digit position, where 10 -> 2, 1 -> 1, ….
     *
     * <p>Special cases:
     * <li>If X is 0, returns 0 (it has the same 'first digit' as 1)
     * <li>If X is +INF, returns Integer.MAX_VALUE.
     * <li>Else if !isFinite(), return Integer.MIN_VALUE
     */
    public int orderOfMagnitude() {
        if (this.equals(Rational.ZERO) || this.equals(Rational.NEGATIVE_ZERO)) {
            return 0;
        } else if (!isFinite()) {
            return numerator.signum() > 0 ? Integer.MAX_VALUE : Integer.MIN_VALUE;
        }

        BigInteger absNumerator = numerator.abs();
        if (denominator.equals(BigInteger.ONE)) {
            return BigIntegerMath.log10(absNumerator, RoundingMode.FLOOR);
        }
        // 1. Calculate floor(log10) for numerator and denominator independently
        int logNum = BigIntegerMath.log10(absNumerator, RoundingMode.FLOOR);
        int logDen = BigIntegerMath.log10(denominator, RoundingMode.FLOOR);
        int logDiff = logNum - logDen;

        // 2. Adjust boundary if (num / 10^logNum) < (den / 10^logDen)
        BigInteger lhs = absNumerator.multiply(BigInteger.TEN.pow(logDen));
        BigInteger rhs = denominator.multiply(BigInteger.TEN.pow(logNum));
        if (lhs.compareTo(rhs) < 0) {
            logDiff--;
        }
        return logDiff;
    }

    public static boolean absIsPowerOfTen(BigInteger n) {
        if (n == null || n.signum() == 0) {
            return false;
        }
        n = n.abs();
        int exponent = BigIntegerMath.log10(n, RoundingMode.FLOOR);
        return BigInteger.TEN.pow(exponent).equals(n);
    }

    /** matches zero or minus zero */
    public boolean hasZeroValue() {
        return numerator.signum() == 0 && denominator.signum() != 0;
    }

    public enum TargetPrecision {
        fineAsNeeded,
        alwaysFine,
        mostlyFine,
        balancedHalves,
        mostlyCoarse,
        coarse,
        coarse5,
        semifine5,
        ;
        public final String abbr;

        private TargetPrecision() {
            abbr = Character.toUpperCase(name().charAt(0)) + name().replaceAll("[a-z]", "");
        }

        public static final Set<TargetPrecision> TO_SHOW =
                ImmutableSortedSet.of(
                        fineAsNeeded, alwaysFine, mostlyFine, balancedHalves, mostlyCoarse, coarse);
        public static final Set<TargetPrecision> REDIRECTING =
                ImmutableSortedSet.of(mostlyFine, balancedHalves, mostlyCoarse);
    }

    public record RoundingResult(
            int significantDigits, Rational result, TargetPrecision precision) {
        @Override
        public final String toString() {
            return significantDigits + " " + result.toString(FormatStyle.approx) + " " + precision;
        }

        public final String toRounded() {
            return result.toString(significantDigits);
        }
    }

    /**
     * Computes the minimum number of significant digits for this positive value (V > 0) such that
     * rounding V to the closest value (using HALF_EVEN on ties) falls within the closed interval [V
     * - deltaL, V + deltaU] and never rounds to 0.
     *
     * @param targetPrecision TODO
     * @param log internal for logging changes for debugging and describing examples of processing.
     * @param deltaL Lower uncertainty (V - lowerBound), strictly > 0
     * @param deltaU Upper uncertainty (upperBound - V), strictly > 0
     * @return RoundingResult containing the significant digits and the positive rounded Rational
     */
    public RoundingResult computeSignificantDigits(
            Rational lowerBound, Rational upperBound, TargetPrecision targetPrecision, Log log) {
        return computeSignificantDigits(lowerBound, true, upperBound, true, targetPrecision, log);
    }

    private static final Rational SEVEN_AND_HALF = Rational.of(75, 10);

    /**
     * Same as {@link #computeSignificantDigits(Rational, Rational, TargetPrecision, Log)}, with
     * explicit inclusivity for each bound so adjacent HALF_EVEN source intervals remain disjoint
     * after affine offsets (e.g., celsius ↔ kelvin).
     *
     * @param targetPrecision TODO
     */
    public RoundingResult computeSignificantDigits(
            Rational lowerBound,
            boolean lowerInclusive,
            Rational upperBound,
            boolean upperInclusive,
            TargetPrecision targetPrecision,
            Log log) {
        if (compareTo(lowerBound) <= 0 || compareTo(upperBound) >= 0) {
            throw new IllegalArgumentException(
                    "Bad bounds: " + lowerBound + ", " + this + ", " + upperBound);
        }
        int thisMag = orderOfMagnitude();
        log.put("VMag", thisMag);
        Rational deltaL = subtract(lowerBound);
        Rational deltaU = upperBound.subtract(this);
        // we are guaranteed that the deltas are greater than zero
        log.put(
                "Δ",
                Pair.of(
                        deltaL.toString(MathContext.DECIMAL32),
                        deltaU.toString(MathContext.DECIMAL32)));

        // Get the tighter bound's magnitude (clamped by vm so candidate > 0).
        int minDeltaMag = Math.min(deltaU.orderOfMagnitude(), deltaL.orderOfMagnitude());
        log.put("ΔMag", minDeltaMag);
        int targetMagnitude = Math.min(thisMag, minDeltaMag) + 1;

        Rational increment = pow10(targetMagnitude);
        switch (targetPrecision) {
            case mostlyCoarse:
            case mostlyFine:
            case balancedHalves:
                TargetPrecision oldPrecision = targetPrecision;
                Rational minDelta = deltaL.min(deltaU);
                Rational minDeltaScaled = minDelta.divide(pow10(minDeltaMag));
                // We now have a value scaled to a value in [1, 10)
                // Thus 31 => 3.1, 759 => 7.59, etc.

                // Rules:
                // x < 3 => alwaysFine
                // 7.5 < x => coarse
                // 3 <= x <= 75
                // 	mostlyFine => coarse
                // 	balancedHaves => course5
                // 	mostlyCoarse => alwaysFine
                switch (targetPrecision) {
                    case mostlyFine:
                        targetPrecision =
                                minDeltaScaled.compareTo(SEVEN_AND_HALF) <= 0
                                        ? TargetPrecision.alwaysFine
                                        : TargetPrecision.coarse;
                        break;
                    case balancedHalves:
                        targetPrecision =
                                minDeltaScaled.compareTo(THREE) < 0
                                        ? TargetPrecision.alwaysFine
                                        : minDeltaScaled.compareTo(SEVEN_AND_HALF) <= 0
                                                ? TargetPrecision.coarse5
                                                : TargetPrecision.coarse;
                        break;
                    case mostlyCoarse:
                        targetPrecision =
                                minDeltaScaled.compareTo(THREE) < 0
                                        ? TargetPrecision.alwaysFine
                                        : TargetPrecision.coarse;
                        break;
                    default:
                }
                log.put("MTP", targetPrecision);
                break;
            default:
        }

        // Terminates in at most 2 iterations since
        // 0.5 * 10^(minDeltaMag - 1) < min(deltaU, deltaL)
        Rational candidate = null;
        boolean did2 = false;

        switch (targetPrecision) {
            case coarse:
                candidate = roundByIncrement(increment, RoundingMode.HALF_EVEN);
                break;
            case coarse5:
                targetMagnitude--; // this has the effect of increasing the sig digits?
                increment = increment.divide(TWO);
                candidate = roundByIncrement(increment, RoundingMode.HALF_EVEN);
                break;
            case alwaysFine:
                targetMagnitude--;
                increment = increment.divide(TEN);
                candidate = roundByIncrement(increment, RoundingMode.HALF_EVEN);
                break;
            case fineAsNeeded:
            case semifine5:
                while (true) {
                    log.put("Inc", increment);
                    candidate = roundByIncrement(increment, RoundingMode.HALF_EVEN);

                    int cmpUpper = candidate.compareTo(upperBound);
                    int cmpLower = candidate.compareTo(lowerBound);
                    boolean withinUpper = upperInclusive ? cmpUpper <= 0 : cmpUpper < 0;
                    boolean withinLower = lowerInclusive ? cmpLower >= 0 : cmpLower > 0;
                    if (withinUpper && withinLower) {
                        break;
                    }
                    log.put("TRL", candidate);
                    if (targetPrecision == TargetPrecision.semifine5) {
                        if (did2) {
                            increment = increment.divide(FIVE);
                        } else {
                            targetMagnitude--;
                            increment = increment.divide(TWO);
                        }
                        did2 = !did2;
                    } else {
                        targetMagnitude--;
                        increment = increment.divide(TEN);
                    }
                }
                break;
            default:
        }
        int sigFigs =
                candidate.hasZeroValue()
                        ? Math.max(1, -targetMagnitude + 1)
                        : (candidate.orderOfMagnitude() - targetMagnitude) + 1;
        return new RoundingResult(sigFigs, candidate, targetPrecision);
    }

    public Rational min(Rational other) {
        int compareThisToOther = compareTo(other);
        return compareThisToOther <= 0 ? this : other;
    }

    public static List<Rational> fromMixed(String source) {
        return Streams.stream(Splitters.COLON.split(source)).map(x -> Rational.of(x)).toList();
    }

    public static String toString(List<Rational> rationals, MathContext mathContext) {
        // only apply the precision to the final item
        return IntStream.range(0, rationals.size())
                .mapToObj(
                        i -> {
                            Rational item = rationals.get(i);
                            boolean isLast = (i == rationals.size() - 1);
                            return isLast
                                    ? item.toString(mathContext, true)
                                    : item.toString(MathContext.DECIMAL32);
                        })
                .collect(Collectors.joining(":"));
    }
}
