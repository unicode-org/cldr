package org.unicode.cldr.util;

import com.google.common.base.Joiner;
import com.google.common.base.Splitter;
import com.ibm.icu.impl.Pair;
import com.ibm.icu.impl.number.DecimalFormatProperties;
import com.ibm.icu.impl.number.PatternStringParser;
import com.ibm.icu.number.FractionPrecision;
import com.ibm.icu.number.LocalizedNumberFormatter;
import com.ibm.icu.number.Precision;
import com.ibm.icu.util.Output;
import com.ibm.icu.util.OutputInt;
import java.math.BigInteger;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import org.unicode.cldr.util.FullUnitConverter.BoundedNumber.PrecisionType;
import org.unicode.cldr.util.Rational.RoundingResult;
import org.unicode.cldr.util.UnitConverter.ConversionInfo;

/**
 * Code for converting from an unmixed or mixed unit to either an unmixed or mixed unit, and back,
 * maintaining exact Rational numbers throughout the pipeline.
 *
 * <p>TODO: extend to offsets (eg, temperature) and bizarre units (eg, Beaufort).
 */
public class FullUnitConverter {

    private static final Rational MAX_LONG_FROM_RATIONAL =
            Rational.of(BigInteger.valueOf(1L << 53));

    private static final UnitConverterPU UNIT_CONVERTER = new UnitConverterPU();

    // In deriving significant digits, just base it on first digit positions
    // Don't try fewer digits
    private static final boolean ONE_SHOT = true;

    private final boolean invertSource;
    private final List<Rational> toTargetFactors; // largest first
    private final List<Rational> fromSourceFactors; // largest first: size = sourceUnitIds.size - 1
    private final List<String> sourceUnitIds;
    private final List<String> targetUnitIds;

    private final UnitConverterPU unitConverter; // note, this is mutable; TODO add clone

    private FullUnitConverter(
            List<String> sourceUnitIds,
            List<String> targetUnitsIds,
            List<Rational> fromSourceFactors,
            List<Rational> toTargetFactors,
            boolean invertSource,
            UnitConverterPU unitConverter) {
        this.sourceUnitIds = sourceUnitIds;
        this.targetUnitIds = targetUnitsIds;
        this.fromSourceFactors = List.copyOf(fromSourceFactors); // copy for safety
        this.toTargetFactors = List.copyOf(toTargetFactors);
        this.invertSource = invertSource;

        this.unitConverter = unitConverter; // not part of the identity
    }

    @Override
    public boolean equals(Object obj) {
        if (!(obj instanceof FullUnitConverter)) return false;
        FullUnitConverter that = (FullUnitConverter) obj;
        return sourceUnitIds.equals(that.sourceUnitIds)
                && targetUnitIds.equals(that.targetUnitIds)
                && fromSourceFactors.equals(that.fromSourceFactors)
                && toTargetFactors.equals(that.toTargetFactors)
                && invertSource == that.invertSource;
    }

    @Override
    public int hashCode() {
        return getSourceUnitId().hashCode()
                + (((((invertSource ? 31 : 0) + sourceUnitIds.hashCode()) * 31
                                                                + targetUnitIds.hashCode())
                                                        * 31
                                                + fromSourceFactors.hashCode())
                                        * 31
                                + toTargetFactors.hashCode())
                        * 31;
    }

    /** Create a converter from source/target units. */
    public static FullUnitConverter getConverter(final String sourceUnit, final String targetUnit) {
        return getConverter(sourceUnit, targetUnit, UNIT_CONVERTER);
    }

    /** Get a converter for converting from the target to source. */
    public FullUnitConverter getInverseConverter() {
        return getConverter(getTargetUnitId(), getSourceUnitId(), unitConverter);
    }

    /**
     * Create a converter from source/target units, plus a UnitConverterPU. The UnitConverterPU is
     * an extension that allows for private-use units.
     */
    public static FullUnitConverter getConverter(
            final String sourceUnit_, final String targetUnit, UnitConverterPU unitConverter) {
        List<String> sourceSubunits = Splitter.on("-and-").splitToList(sourceUnit_);
        List<String> targetSubunits = Splitter.on("-and-").splitToList(targetUnit);

        // Compute conversion factors between adjacent source subunits (from smallest to largest)
        List<Rational> fromSourceConversions = new ArrayList<>();
        for (int i = sourceSubunits.size() - 1; i > 0; --i) {
            Rational factor =
                    unitConverter.convert(
                            Rational.ONE, sourceSubunits.get(i), sourceSubunits.get(i - 1), false);
            if (factor.equals(Rational.NaN)) {
                throw new UnitException(
                        "Can’t convert from "
                                + sourceSubunits.get(i)
                                + " to "
                                + sourceSubunits.get(i - 1));
            }
            fromSourceConversions.add(factor);
        }

        List<Rational> toTargetConversions = new ArrayList<>();

        Output<String> baseUnitId = new Output<>();
        ConversionInfo info = unitConverter.parseUnitId(sourceSubunits.get(0), baseUnitId, false);
        if (baseUnitId.value == null) {
            throw new UnitException("Unit not recognized: " + sourceUnit_);
        }
        String normalizedSourceUnitId = unitConverter.getReducedUnit(baseUnitId.value);

        Rational lastFactor = null;
        String lastUnit = null;
        boolean invertSource = false;

        // Compute conversion factors from largest source to largest target,
        // then from largest target to next-largest target, and so on to the smallest target subunit
        for (String unit : targetSubunits) {
            info = unitConverter.parseUnitId(unit, baseUnitId, false);
            if (baseUnitId.value == null) {
                throw new UnitException("Unit not recognized: " + unit);
            }
            String normalizedBaseUnitID = unitConverter.getReducedUnit(baseUnitId.value);
            if (!normalizedBaseUnitID.equals(normalizedSourceUnitId)) {
                if (lastFactor == null) {
                    String reciprocalUnit = unitConverter.reciprocalOf(normalizedBaseUnitID);
                    if (reciprocalUnit.equals(normalizedSourceUnitId)) {
                        invertSource = true;
                    }
                }
                if (!invertSource) {
                    throw new UnitException(
                            mismatched(
                                    sourceUnit_,
                                    normalizedSourceUnitId,
                                    unit,
                                    normalizedBaseUnitID));
                }
            }
            if (lastFactor == null) {
                lastFactor = info.factor;
                lastUnit = unit;
            } else if (info.factor.compareTo(lastFactor) >= 0) {
                throw new UnitException(badMixed(info, lastFactor, lastUnit, unit));
            }
        }

        List<String> targetUnits = new ArrayList<>();
        targetUnits.add(sourceSubunits.get(0));
        targetUnits.addAll(targetSubunits);

        for (int i = 1; i < targetUnits.size(); ++i) {
            Rational conversion =
                    unitConverter.convert(
                            Rational.ONE, targetUnits.get(i - 1), targetUnits.get(i), false);
            toTargetConversions.add(conversion); // Keep conversion factor exact as Rational
        }

        return new FullUnitConverter(
                sourceSubunits,
                targetSubunits,
                fromSourceConversions,
                toTargetConversions,
                invertSource,
                unitConverter);
    }

    private static String badMixed(
            ConversionInfo info, Rational lastFactor, String lastUnit, String unit) {
        return "Bad mixed units: "
                + lastUnit
                + " ("
                + lastFactor
                + ")"
                + " <= "
                + unit
                + " ("
                + info.factor
                + ")";
    }

    private static String mismatched(
            final String sourceUnit,
            String normalizedSourceUnitId,
            String unit,
            String normalizedBaseUnitID) {
        return "Mismatched baseUnitIds for "
                + sourceUnit
                + "&"
                + unit
                + ": "
                + normalizedSourceUnitId
                + "≠"
                + normalizedBaseUnitID;
    }

    public String getSourceUnitId() {
        return Joiner.on("-and-").join(sourceUnitIds);
    }

    public String getTargetUnitId() {
        return Joiner.on("-and-").join(targetUnitIds);
    }

    public boolean isInvertSource() {
        return invertSource;
    }

    @Override
    public String toString() {
        Rational current = Rational.TWO;
        StringBuilder sb = new StringBuilder().append(sourceUnitIds.get(sourceUnitIds.size() - 1));
        StringBuilder example = new StringBuilder().append(current);
        for (int i = fromSourceFactors.size() - 1; i >= 0; --i) {
            Rational conversionFactor = fromSourceFactors.get(i);
            sb.append(" ÷ ").append(conversionFactor).append(" → ").append(sourceUnitIds.get(i));
            current = current.multiply(conversionFactor);
            example.append(" → ").append(current.toString(MathContext.DECIMAL32));
        }
        if (invertSource) {
            sb.append(" 1/x");
            current = current.reciprocal();
            example.append(" → ").append(current.toString(MathContext.DECIMAL32));
        }

        for (int i = 0; i < toTargetFactors.size(); ++i) {
            if (i != 0) {
                sb.append(" rem");
            }
            Rational conversionFactor = toTargetFactors.get(i);
            sb.append(" ÷ ").append(conversionFactor).append(" → ").append(targetUnitIds.get(i));
            current = current.multiply(conversionFactor);
            example.append(" → ").append(current.toString(MathContext.DECIMAL32));
        }
        return sb.toString() + " (ie, " + example + ")";
    }

    /**
     * Convert a rational source, using the precision from a HackLocalizedNumberFormatter. This
     * converts the input into a BoundRational, and processes from there.
     *
     * <p>The only reason for a HackLocalizedNumberFormatter is that NormalizedNumberFormatter and
     * LocalizedNormalizedNumberFormatter don't allow access to precision.
     */
    public Converted convert(List<Rational> sourceAmounts, HackLocalizedNumberFormatter rp) {
        return convert(
                sourceAmounts,
                BoundedNumber.PrecisionType.significant,
                rp.getMinimumSignificantDigits(),
                rp.getMaximumSignificantDigits());
    }

    /**
     * Convert a rational source, using the source precision information. This converts the input
     * into a BoundRational, and processes from there.
     *
     * <p>Warning, the precision supplied is applies to just the *final* value in source amounts. So
     * trailing zero units, like 1 foot 0 inches. For example, with a precision of 4 sig. digits,
     * (1, 0) can result in a different value than (1), because these are equivalent to (1,0.000) vs
     * (1.000), respectively.
     *
     * @param sourceAmounts When the source unit is unmixed, this will have exactly 1 value. When it
     *     is mixed (such as foot-and-inch), then it will have 1 or more values. Trailing 0 values
     *     may be omitted, so for 1 feet 0 inches either (1, 0) or (1) works. However leading zeros
     *     are <b>not</b> omitted, so for 0 feet 1 inch, the values (0, 1) must be present.
     */
    public Converted convert(
            List<Rational> sourceAmounts,
            PrecisionType precisionType,
            int minimumSFDigits,
            int maximumSFDigits) {
        if (sourceAmounts.size() < 1) {
            throw new UnitException("Must have at least one source value.");
        }
        if (sourceAmounts.size() > sourceUnitIds.size()) {
            throw new UnitException(
                    "Number of source values exceeds source subunits: "
                            + sourceAmounts.size()
                            + "> #"
                            + sourceUnitIds);
        }
        Converted result = new Converted(); // for testing, Converted carries a log with it.

        // 1. Create BoundedNumber from the smallest (last) source subunit value with precision
        int lastIdx = sourceAmounts.size() - 1;
        Rational smallestSource = sourceAmounts.get(lastIdx);
        result.log("SRC", smallestSource);
        BoundedNumber boundedRational =
                BoundedNumber.from(smallestSource, precisionType, maximumSFDigits, result.getLog());
        result.log("BN", boundedRational.clone());

        // 2. Fold higher source subunits into boundedRational (from right to left)
        for (int i = lastIdx - 1; i >= 0; --i) {
            // Index factor based on absolute position in sourceUnitIds (sourceUnitIds.size() - 2 -
            // i)
            // This is because the number of supplied values may be fewer than the factors.
            Rational sourceConvFactor = fromSourceFactors.get(sourceUnitIds.size() - 2 - i);
            boundedRational.multiply(sourceConvFactor);
            result.log("×", sourceConvFactor);
            result.log("BN", boundedRational.clone());
            result.log("+", sourceAmounts.get(i));
            boundedRational.add(sourceAmounts.get(i));
            result.log("BN", boundedRational.clone());
        }
        // We now have a clean BoundedNumber for the highest source unit
        // Convert a BoundRational source and the converter's source unit to the target value
        // (in the target unit), modifying the input 'Converted' to contain the result.

        BoundedNumber original = boundedRational.clone(); // for debugging

        if (invertSource) {
            boundedRational.invert();
            result.log("1/x", boundedRational.clone());
        }
        if (!boundedRational.getValue().isFinite() || boundedRational.getValue().hasZeroValue()) {
            result.setFinal(boundedRational.getValue(), 1, 1, boundedRational);
            if (boundedRational.getNegative() == Sign.negative) {
                result.negate();
            }
            return result;
        }

        int last = toTargetFactors.size() - 1;
        for (int i = 0; i <= last; ++i) {
            Rational conversionFactor = toTargetFactors.get(i);
            result.log("×", conversionFactor);
            boundedRational.multiply(conversionFactor);
            result.log("BN", boundedRational.clone());

            if (i == last
                    || boundedRational.getValue().compareTo(MAX_LONG_FROM_RATIONAL) > 0
                    || boundedRational.boundsContainInteger()) {
                // The following was for roundtripping
                //                BoundedNumber old = boundedRational.clone(); // just for debugging
                // boundedRational.adjustBounds();
                //                if (!old.equals(boundedRational)) {
                //                    result.log("adjBN", boundedRational.clone());
                //                }
                //                int sigDigits =
                // boundedRational.toSignificantDigits(result.getLog());
                //                result.log("SD", sigDigits);

                RoundingResult roundingResult =
                        boundedRational.value.computeSignificantDigits(
                                boundedRational.lowerBound, boundedRational.upperBound);
                result.log("RR", roundingResult);
                //                OutputInt sigDigitsOutput = new OutputInt(sigDigits);
                //
                //                Rational rounded =
                //                        getBestRounded(boundedRational, sigDigitsOutput,
                // result.getLog());
                result.setFinal(
                        roundingResult.result(),
                        roundingResult.significantDigits() - (maximumSFDigits - minimumSFDigits),
                        roundingResult.significantDigits(),
                        boundedRational);
                result.log("TRG", result);
                break;
            } else {
                Rational floor = boundedRational.getFloorAndSubtract();
                result.log("⌊x⌋", floor);
                result.addToLeading(floor);
                result.log("rem", boundedRational);
            }
        }

        if (boundedRational.getNegative() == Sign.negative) {
            result.negate();
        }
        return result;
    }

    /**
     * Produces a rounded value and significant digits from a BoundedNumber
     *
     * @param log
     */
    private static Rational getBestRounded(
            BoundedNumber boundedRational, OutputInt sigDigitsOutput, Log log) {
        int startingSigDigits = sigDigitsOutput.value;
        if (startingSigDigits < 1) {
            throw new IllegalArgumentException("initial sig digits < 1");
        }

        // We need to adjust the bounds if they have different magnitudes

        Rational lowerBound = boundedRational.lowerBound;
        Rational value = boundedRational.value;
        Rational upperBound = boundedRational.upperBound;

        int valueDigit1 = value.firstDigitPosition();
        int upperBoundDigit1 = upperBound.firstDigitPosition();
        if (upperBoundDigit1 != valueDigit1) {
            // Set to one higher magnitude
            // and failure test to be <=
        }

        // Note: the following case catches the problem where the rounded item goes out of
        // bounds.
        // It has to be within the bounds to accurately reflect the source,
        // and to round-trip to the source.
        // We do have the guarantee that lowerBound < upperBound, so there is some room
        // between them.
        Rational best = null;
        Rational rounded = null;
        for (int attemptedSignficantDigits = startingSigDigits;
                attemptedSignficantDigits > 0;
                --attemptedSignficantDigits) {
            rounded = value.roundToSignificant(attemptedSignficantDigits, RoundingMode.HALF_EVEN);
            // There should be at least one rounded value between the lowerBound and the upperBound
            // The worst case should be when one of the deltas is zer0
            // upperBound: 12400
            // value:      12349
            // lowerDelta:     0
            //
            if (boundedRational.belowLowerBound(rounded)) {
                rounded = value.roundToSignificant(attemptedSignficantDigits, RoundingMode.CEILING);
            } else if (boundedRational.aboveUpperBound(rounded)) {
                rounded = value.roundToSignificant(attemptedSignficantDigits, RoundingMode.FLOOR);
            }
            // verify if ok
            if (!boundedRational.inBounds(rounded)) {
                break; // we failed with this attempt, so return the best so far
            }
            // record the best so far
            best = rounded;
            sigDigitsOutput.value = attemptedSignficantDigits;
            if (ONE_SHOT) {
                break;
            } else {
                int debug = 0;
            }
        }
        if (best == null) {
            boundedRational.toSignificantDigits(log);
            throw new UnitException("failed");
        }
        return best;
    }

    /**
     * produces a basic formatted mixed or unmixed unit amount, for testing.
     *
     * @internal
     */
    public String formatWithUnits(Converted converted, HackLocalizedNumberFormatter sourceNf) {
        List<String> numberStrings = formattedNumbers(converted, sourceNf);
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < numberStrings.size(); ++i) {
            String numberString = numberStrings.get(i);
            if (numberString.equals("0")) {
                if (result.length() != 0 || i != numberStrings.size() - 1) {
                    continue;
                }
            }
            if (result.length() > 0) {
                result.append(" ");
            }
            result.append(numberString);
            result.append(" ");
            result.append(targetUnitIds.get(i));
        }
        return result.toString();
    }

    /**
     * produces a list of formatted numbers (a singleton list for unmixed units, for testing.
     *
     * @internal
     */
    public List<String> formattedNumbers(
            Converted rountResult, HackLocalizedNumberFormatter sourceNf) {
        List<String> result = new ArrayList<>();
        if (!rountResult.leadingValues.isEmpty()) {
            LocalizedNumberFormatter dfInteger = sourceNf.precision(Precision.integer());
            for (int i = 0; i < rountResult.leadingValues.size(); ++i) {
                result.add(dfInteger.format(rountResult.leadingValues.get(i)).toString());
            }
        }
        HackLocalizedNumberFormatter dfFinal =
                sourceNf.precision(
                        rountResult.finalMaxSignificant, rountResult.finalMaxSignificant);
        result.add(dfFinal.formatToString(rountResult.finalRoundedValue));
        return result;
    }

    /**
     * Container for the results of a Rational conversion. It consists of zero or more integer
     * values followed by a final rational and related information about that final rational. It
     * also has a log value. If that is non-null then various information is logged during the
     * process of conversion.
     */
    public static class Converted {

        private static final int MAX_MIXED_UNITS = 4;

        private List<Rational> leadingValues = new ArrayList<>();
        private Rational finalRoundedValue = Rational.ZERO;
        private int finalMaxSignificant = Integer.MIN_VALUE;
        private int finalMinSignificant = Integer.MIN_VALUE;
        private BoundedNumber finalBoundedNumber;
        private Log log = new Log();

        public void setFinal(
                Rational finalValue, int minSig, int maxSig, BoundedNumber finalBoundedNumber) {
            this.finalRoundedValue = finalValue;
            this.finalMinSignificant = minSig < 1 ? 1 : minSig;
            this.finalMaxSignificant = maxSig < minSig ? minSig : maxSig;
            this.finalBoundedNumber = finalBoundedNumber.clone(); // for safety
        }

        public Converted clone() {
            Converted result = new Converted();
            result.leadingValues = new ArrayList<>(leadingValues);
            result.finalRoundedValue = finalRoundedValue;
            result.finalMaxSignificant = finalMaxSignificant;
            result.finalMinSignificant = finalMinSignificant;
            result.finalBoundedNumber = finalBoundedNumber;
            // don't clone the log!
            return result;
        }

        public List<Rational> getResults() {
            ArrayList<Rational> results = new ArrayList<>(leadingValues);
            results.add(finalRoundedValue);
            return results;
        }

        public List<Rational> getRawResults() {
            ArrayList<Rational> results = new ArrayList<>(leadingValues);
            results.add(finalBoundedNumber.value);
            return results;
        }

        public BoundedNumber getFinalBoundedNumber() {
            return finalBoundedNumber.clone(); // for safety
        }

        public int getFinalMaxSignificant() {
            return finalMaxSignificant;
        }

        public int getFinalMinSignificant() {
            return finalMinSignificant;
        }

        public Rational getFinalValue() {
            return finalRoundedValue;
        }

        public void log(String string, Object object) {
            log.put(string, object);
        }

        public Log getLog() {
            return log;
        }

        public void incrementSignificantDigits() {
            this.finalMinSignificant++;
            this.finalMaxSignificant++;
        }

        public void addToLeading(Rational source) {
            leadingValues.add(source);
        }

        public void negate() {
            if (!leadingValues.isEmpty()) {
                leadingValues.set(0, leadingValues.get(0).negate());
            } else if (finalRoundedValue != null) {
                finalRoundedValue = finalRoundedValue.negate();
            }
        }

        @Override
        public String toString() {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < leadingValues.size(); ++i) {
                if (sb.length() != 0) {
                    sb.append(" : ");
                }
                sb.append(leadingValues.get(i));
            }
            if (sb.length() != 0) {
                sb.append(" : ");
            }
            //            String plainString = finalRoundedValue.toString();
            //            sb.append(plainString);
            String decimalString = finalRoundedValue.toString(MathContext.DECIMAL32);
            //            if (!plainString.equals(decimalString)) {
            //                sb.append("≅");
            sb.append(decimalString);
            sb.append(' ');
            //            }
            sb.append(formatPrecision(finalMinSignificant, finalMaxSignificant));
            return sb.toString();
        }

        @Override
        public boolean equals(Object obj) {
            if (!(obj instanceof Converted)) return false;
            Converted other = (Converted) obj;
            return leadingValues.equals(other.leadingValues)
                    && Objects.equals(finalRoundedValue, other.finalRoundedValue)
                    && finalMaxSignificant == other.finalMaxSignificant
                    && finalMinSignificant == other.finalMinSignificant;
        }

        @Override
        public int hashCode() {
            return Objects.hash(
                    leadingValues, finalRoundedValue, finalMaxSignificant, finalMinSignificant);
        }

        public String logToStringWith(String separator) {
            return getLog().toString(separator);
        }
    }

    /** Utility so that we don't have just a bare boolean */
    public enum Sign {
        positive("+"),
        negative("-");
        private final String symbol;

        private Sign(String name) {
            this.symbol = name;
        }

        public static Sign from(int i) {
            return i < 0 ? Sign.negative : Sign.positive;
        }

        @Override
        public String toString() {
            return symbol;
        }
    }

    /**
     * A Rational value and its exact upper/lower bounds, with lower ≤ value ≤ upper, and lower <
     * upper. It is mutable so that it can be altered in-place, without having to create new
     * objects. A negative number is represented by setting a flag, and reversing the polarity of
     * the value.
     *
     * <p>Note
     * <li>the lower bounds may be negative.
     * <li>The upperInclusive flag is set IFF the upper bound is to be exclusive; ie, value < upper.
     */
    public static class BoundedNumber {

        private Sign negative;
        private Rational lowerBound;
        private Rational value;
        private Rational upperBound;
        private boolean upperInclusive;

        public enum PrecisionType {
            significant,
            fraction;

            public static PrecisionType fromOrdinal(Number ordinal) {
                return values()[ordinal.intValue()];
            }
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj) return true;
            BoundedNumber that = (BoundedNumber) obj;
            return negative == that.negative
                    && lowerBound.equals(that.lowerBound)
                    && value.equals(that.value)
                    && upperBound.equals(that.upperBound)
                    && upperInclusive == that.upperInclusive;
        }

        private BoundedNumber(
                Sign negative, Rational lowerBound, Rational value, Rational upperBound) {
            if (lowerBound.compareTo(value) > 0 || value.compareTo(upperBound) > 0) {
                throw new UnitException("Bad value");
            }
            this.negative = negative;
            this.lowerBound = lowerBound;
            this.value = value;
            this.upperBound = upperBound;
            upperInclusive = true;
        }

        public static BoundedNumber from(
                Sign i, Rational lowerBound, Rational value, Rational upperBound) {
            return new BoundedNumber(i, lowerBound, value, upperBound);
        }

        public BoundedNumber clone() {
            return new BoundedNumber(negative, lowerBound, value, upperBound);
        }

        /**
         * Adjust the bounds if they have different magnitudes than the value. Sets them to the This
         * is important for maintaining round-tripping.
         *
         * <p>For example, if we have:
         * <li>UB: 10234
         * <li>Value: 9876 <b> This wouldn't occur when the Bounded Number is first created, but can
         *     result from multiplications in processing. Then that can be cause problems for
         *     round-tripping, as described in the spec.
         */
        public void adjustBounds() {
            if (value.signum() == 0) {
                return; // 0 doesn't really have a magnitude
            }
            int valueOM = value.orderOfMagnitude();
            // Check the upper bound
            int upperBoundOM = upperBound.orderOfMagnitude();
            if (upperBoundOM > valueOM) {
                upperBound = Rational.pow10(valueOM + 1);
                upperInclusive = false;
            }
            // there is a special case:
            // The value and upper bound are always non-negative,
            // but the lower bound might be zero or negative.
            int lowerBoundOM = lowerBound.orderOfMagnitude();
            if (lowerBoundOM < valueOM) {
                int temp = lowerBound.signum();
                if (temp > 0) {
                    lowerBound = Rational.pow10(valueOM);
                } else if (temp < 0) {
                    lowerBound = Rational.pow10(valueOM).negate();
                }
            }
        }

        public boolean inBounds(Rational otherValue) {
            return !belowLowerBound(otherValue) && !aboveUpperBound(otherValue);
        }

        private boolean aboveUpperBound(Rational otherValue) {
            int otherValueCompareUpper = otherValue.compareTo(upperBound);
            return upperInclusive ? otherValueCompareUpper > 0 : otherValueCompareUpper >= 0;
        }

        private boolean belowLowerBound(Rational otherValue) {
            return otherValue.compareTo(lowerBound) < 0;
        }

        /**
         * Given a source, precision type, and digits, produce the upper and lower bounds. This can
         * then feed into the lower-level conversion method.
         */
        public static BoundedNumber from(
                Rational source, PrecisionType type, int maxDigits, Log log) {
            Sign sign = Sign.from(source.signum());
            if (sign == Sign.negative) {
                source = source.negate();
            }
            if (!source.isFinite()) {
                return from(sign, source, source, source);
            }

            // So for 1234, with 2 sig digits, the value is 10;
            // For 1.234 with 2 sig digits, the value is 0.01
            int firstDigitPosition =
                    type == PrecisionType.fraction ? 0 : source.firstDigitPosition();
            if (log != null && type == PrecisionType.fraction) {
                log.put("FD:" + maxDigits, "SD:" + (source.firstDigitPosition() + maxDigits));
            }
            Rational increment = Rational.getIncrement(firstDigitPosition, maxDigits);

            source = source.roundByIncrement(increment);
            Rational delta = increment.divide(Rational.TWO);

            // 			The following was for round-tripping
            //          Rational lowerBound = source.absIsPowerOfTen() ? source :
            // source.subtract(delta);
            Rational lowerBound = source.subtract(delta);
            Rational upperBound = source.add(delta);

            return from(sign, lowerBound, source, upperBound);
        }

        /**
         * Produce the reciprocal of lower/value/upper. Note that the upper and lower bounds are
         * exchanged before inverting.
         */
        public BoundedNumber invert() {
            if (value.hasZeroValue()) {
                if (value.equals(Rational.ZERO)) {
                    this.lowerBound = Rational.INFINITY;
                    this.value = Rational.INFINITY;
                    this.upperBound = Rational.INFINITY;
                    return this;
                }
                if (value.equals(Rational.NEGATIVE_ZERO)) {
                    this.lowerBound = Rational.NEGATIVE_INFINITY;
                    this.value = Rational.NEGATIVE_INFINITY;
                    this.upperBound = Rational.NEGATIVE_INFINITY;
                    return this;
                }
            }
            Rational temp = lowerBound;
            this.lowerBound = upperBound.reciprocal();
            this.value = value.reciprocal();
            this.upperBound = temp.reciprocal();
            return this;
        }

        /** Add a value to lower/value/upper bounds */
        public BoundedNumber add(Rational amount) {
            this.value = value.add(amount);
            this.lowerBound = lowerBound.add(amount);
            this.upperBound = upperBound.add(amount);
            return this;
        }

        /** Multiply lower/value/upper by a value */
        public BoundedNumber multiply(Rational conversionFactor) {
            this.value = value.multiply(conversionFactor);
            this.lowerBound = lowerBound.multiply(conversionFactor);
            this.upperBound = upperBound.multiply(conversionFactor);
            return this;
        }

        /** Divide lower/value/upper by a value */
        public BoundedNumber divideBy(Rational conversionDivisor) {
            this.value = value.divide(conversionDivisor);
            this.lowerBound = lowerBound.divide(conversionDivisor);
            this.upperBound = upperBound.divide(conversionDivisor);
            return this;
        }

        /** Do the bounds contain an integer? */
        public boolean boundsContainInteger() {
            Rational lowerBoundCeiling = lowerBound.ceil();
            return lowerBoundCeiling.compareTo(upperBound.floor()) <= 0;
        }

        /** Get the significant digits from the bounds. */
        public int toSignificantDigits(Log log) {
            // The logic is a bit complicated, but also broken out due to logging.
            // TODO: use inclusive flags
            Rational lowerDiff = value.subtract(lowerBound);
            Rational upperDiff = upperBound.subtract(value);
            boolean deltasSame = lowerDiff.equals(upperDiff);
            if (deltasSame) {
                log.put("BΔ", lowerDiff.toString(MathContext.DECIMAL32));
            } else {
                log.put("LBΔ", lowerDiff.toString(MathContext.DECIMAL32));
                log.put("UBΔ", upperDiff.toString(MathContext.DECIMAL32));
            }

            if (lowerDiff.signum() < 0 || upperDiff.signum() < 0) {
                if (!value.isFinite()) {
                    return 1;
                }
                throw new UnitException("bounds problem");
            }

            int minFirstSigDigitPlace = lowerDiff.firstDigitPosition();
            log.put("LBΔ dig1p", String.valueOf(minFirstSigDigitPlace));
            int valueFirstSigDigitPlace = value.firstDigitPosition();
            log.put("val dig1p", String.valueOf(valueFirstSigDigitPlace));
            if (!deltasSame) {
                int upperFirstSigDigitPlace = upperDiff.firstDigitPosition();
                if (lowerDiff.signum() == 0) {
                    minFirstSigDigitPlace = upperFirstSigDigitPlace;
                } else {
                    minFirstSigDigitPlace =
                            Math.min(minFirstSigDigitPlace, upperFirstSigDigitPlace);
                }
                log.put("minΔ digit1Pos", String.valueOf(minFirstSigDigitPlace));
            }

            int result = valueFirstSigDigitPlace - minFirstSigDigitPlace + 1;
            result = Math.max(result, 1);
            return result;
        }

        /**
         * Get the floor of the value (which will be the return value), then subtract it from
         * lower/value/upper values.
         */
        public Rational getFloorAndSubtract() {
            Rational floorRat = value.floor();
            this.value = value.subtract(floorRat);
            this.lowerBound = lowerBound.subtract(floorRat);
            this.upperBound = upperBound.subtract(floorRat);
            return floorRat;
        }

        public Rational getUpperBound() {
            return upperBound;
        }

        public Rational getValue() {
            return value;
        }

        public Rational getLowerBound() {
            return lowerBound;
        }

        public Sign getNegative() {
            return negative;
        }

        @Override
        public String toString() {
            return Joiners.ES.join(
                    "⟪",
                    negative,
                    " ",
                    lowerBound.toString(MathContext.DECIMAL32),
                    " ≤ ",
                    value.toString(MathContext.DECIMAL32),
                    (upperInclusive ? " ≤ " : " < "),
                    upperBound.toString(MathContext.DECIMAL32),
                    "⟫");
        }
    }

    public static class UnitException extends RuntimeException {

        private static final long serialVersionUID = 302617249795260431L;

        public UnitException(String message) {
            super(message);
        }
    }

    /** Display the significant precision, for testing and logging */
    public static String formatPrecision(
            int minimumSignificantDigits, int maximumSignificantDigits) {
        return "⟨"
                + minimumSignificantDigits
                + (minimumSignificantDigits == maximumSignificantDigits
                        ? ""
                        : "‥" + maximumSignificantDigits)
                + "⟩";
    }

    public static class Log {
        private List<Pair<String, Object>> items = new ArrayList<>();

        public void put(String label, Object info) {
            items.add(Pair.of(label, info));
        }

        public String toString(String separator) {
            return items.stream()
                    .map(x -> x.first + ": " + format(x.second))
                    .collect(Collectors.joining(separator));
        }

        public static String format(Object info) {
            if (info instanceof Rational) {
                return ((Rational) info).toString(MathContext.DECIMAL32);
            }
            return info.toString();
        }

        @Override
        public String toString() {
            return toString(", ");
        }

        public void clear() {
            items.clear();
        }
    }

    /**
     * Special class for allowing private-use units, to allow for testing. Does not handle units
     * with offsets, etc; just factors.
     */
    public static class UnitConverterPU {
        static final UnitConverter baseUnitConverter =
                SupplementalDataInfo.getInstance().getUnitConverter();

        final ConcurrentHashMap<String, Pair<String, ConversionInfo>> unitMap =
                new ConcurrentHashMap<>();

        public UnitConverterPU addPrivateUnit(
                String privateUnit, String normalizedBaseUnit, Rational conversionFactor) {
            if (!privateUnit.startsWith("xxx-")) {
                throw new UnitException("Private-use units must start with 'xxx-'");
            }
            ConversionInfo conversionInfo = new ConversionInfo(conversionFactor, Rational.ZERO);
            unitMap.put(privateUnit, Pair.of(normalizedBaseUnit, conversionInfo));
            return this;
        }

        public ConversionInfo parseUnitId(
                String sourceUnit, Output<String> baseUnitId, boolean showYourWork) {
            Pair<String, ConversionInfo> pair = unitMap.get(sourceUnit);
            if (pair != null) {
                baseUnitId.value = pair.first;
                return pair.second;
            }
            return baseUnitConverter.parseUnitId(sourceUnit, baseUnitId, showYourWork);
        }

        public String getReducedUnit(String sourceUnit) {
            if (unitMap.containsKey(sourceUnit)) {
                return sourceUnit;
            }
            return baseUnitConverter.getReducedUnit(sourceUnit);
        }

        public String reciprocalOf(String normalizedBaseUnitID) {
            return baseUnitConverter.reciprocalOf(normalizedBaseUnitID); // no change necessary
        }

        public Rational convert(
                Rational sourceValue, String sourceUnit, String targetUnit, boolean showYourWork) {
            Rational fixTarget = null;
            Pair<String, ConversionInfo> pair = unitMap.get(sourceUnit);
            if (pair != null) {
                sourceValue = sourceValue.multiply(pair.second.factor);
                sourceUnit = pair.first;
            }

            pair = unitMap.get(targetUnit);
            if (pair != null) {
                targetUnit = pair.first;
                fixTarget = pair.second.factor;
            }

            Rational targetValue =
                    baseUnitConverter.convert(sourceValue, sourceUnit, targetUnit, showYourWork);

            if (fixTarget != null) {
                targetValue = targetValue.multiply(fixTarget);
            }
            return targetValue;
        }
    }

    /**
     * Ugly hack because you can't get a locale from a LocalizedNumberFormatter, a Precision from a
     * NumberFormatter, nor can you get the various settings (like minimumSignificantDigits) from a
     * Precision, nor can you get DecimalFormatProperties from a NumberFormatter!
     */
    public static class HackLocalizedNumberFormatter {

        private final Locale locale;
        private final DecimalFormatProperties dfp;
        public final LocalizedNumberFormatter lnf;

        public int getMaximumFractionDigits() {
            return dfp.getMaximumFractionDigits();
        }

        public int getMaximumSignificantDigits() {
            return dfp.getMaximumSignificantDigits();
        }

        public int getMinimumFractionDigits() {
            return dfp.getMinimumFractionDigits();
        }

        public int getMinimumSignificantDigits() {
            return dfp.getMinimumSignificantDigits();
        }

        public Locale getLocale() {
            return locale;
        }

        public LocalizedNumberFormatter getLnf() {
            return lnf;
        }

        public HackLocalizedNumberFormatter(
                LocalizedNumberFormatter lnf,
                Locale locale,
                PrecisionType precisionType,
                int minimumSFDigits,
                int maximumSFDigits) {
            this(
                    lnf.withoutLocale()
                            .locale(locale)
                            .precision(
                                    precisionType == PrecisionType.significant
                                            ? Precision.minMaxSignificantDigits(
                                                    minimumSFDigits, maximumSFDigits)
                                            : Precision.minMaxFraction(
                                                    minimumSFDigits, maximumSFDigits)),
                    locale);
        }

        public HackLocalizedNumberFormatter(LocalizedNumberFormatter lnf, Locale locale) {
            dfp = getDecimalFormatProperties(lnf);
            this.locale = locale;
            this.lnf = lnf;
        }

        /** ugly hack */
        private DecimalFormatProperties getDecimalFormatProperties(LocalizedNumberFormatter lnf) {
            DecimalFormatProperties dfp = new DecimalFormatProperties();
            String skeleton = lnf.toSkeleton();
            PatternStringParser.parseToExistingProperties(skeleton, dfp);
            return dfp;
        }

        @Override
        public boolean equals(Object obj) {
            if (!(obj instanceof HackLocalizedNumberFormatter)) return false;
            HackLocalizedNumberFormatter that = (HackLocalizedNumberFormatter) obj;
            return getMinimumSignificantDigits() == that.getMinimumSignificantDigits()
                    && getMaximumSignificantDigits() == that.getMaximumSignificantDigits();
        }

        @Override
        public int hashCode() {
            return Objects.hash(getMinimumSignificantDigits(), getMaximumSignificantDigits());
        }

        @Override
        public String toString() {
            return formatPrecision(getMinimumSignificantDigits(), getMaximumSignificantDigits());
        }

        public LocalizedNumberFormatter precision(FractionPrecision precision) {
            return lnf.precision(precision);
        }

        public HackLocalizedNumberFormatter precision(int minSignificant, int maxSignificant) {
            return new HackLocalizedNumberFormatter(
                    lnf, locale, PrecisionType.significant, minSignificant, maxSignificant);
        }

        /** Locale-sensitive formatting */
        public String formatToString(Rational finalValue) {
            if (finalValue.denominator.signum() == 0) {
                return finalValue == Rational.INFINITY
                        ? "∞"
                        : finalValue == Rational.NEGATIVE_INFINITY ? "-∞" : "NaN";
            }
            if (finalValue.equals(Rational.NEGATIVE_ZERO)) {
                return "-0";
            }
            return lnf.format(finalValue.toBigDecimal(MathContext.DECIMAL32)).toString();
        }

        /** format all but the final value without precision, and the final with precision */
        public String formatToString(List<Rational> values) {
            Rational finalValue = values.get(values.size() - 1);
            if (finalValue.denominator.signum() == 0) {
                return finalValue.equals(Rational.INFINITY)
                        ? "∞"
                        : finalValue.equals(Rational.NEGATIVE_INFINITY) ? "-∞" : "NaN";
            }
            if (finalValue.equals(Rational.NEGATIVE_ZERO)) {
                return "-0";
            }

            String finalFormatted =
                    lnf.format(finalValue.toBigDecimal(MathContext.DECIMAL32)).toString();
            if (values.size() == 1) {
                return finalFormatted;
            }
            StringBuilder sb = new StringBuilder();
            LocalizedNumberFormatter lnf2 = lnf.precision(Precision.unlimited());
            for (int i = 0; i < values.size() - 1; ++i) {
                if (sb.length() != 0) {
                    sb.append(":");
                }
                sb.append(lnf2.format(values.get(i).toBigDecimal(MathContext.DECIMAL32)));
            }
            return sb.append(":").append(finalFormatted).toString();
        }
    }

    /** preconditions are that 0 < lb < ub, and lb ≤ value ≤ ub */
    public static Rational fewestSigDigs(
            Rational lb,
            boolean lbExclusive,
            Rational value,
            boolean ubExclusive,
            Rational ub,
            Log log) {
        log.put(
                "input",
                Joiners.ES.join(
                        Log.format(lb),
                        showComp(lbExclusive),
                        Log.format(value),
                        showComp(ubExclusive),
                        Log.format(ub)));
        int UBoom = ub.orderOfMagnitude();
        log.put("mag(UB)", UBoom);
        Rational step = Rational.pow10(UBoom);
        log.put("step", step);

        while (true) {
            Rational topLeqUB = ub.roundByIncrement(step, RoundingMode.HALF_EVEN);
            log.put("topLeqUB", topLeqUB);
            if (topLeqUB.compareTo(ub) > 0) {
                topLeqUB = topLeqUB.subtract(step);
                log.put("topLeqUB was > ub", topLeqUB);
            }
            if (geqOrGe(topLeqUB, lbExclusive, lb)) {
                log.put("break, lb >/≥ ", topLeqUB);
                break;
            }
            step = step.divide(Rational.TEN);
            log.put("step", step);
        }

        Rational candidate = value.roundByIncrement(step, RoundingMode.HALF_EVEN);
        log.put("candidate", candidate);

        if (!geqOrGe(candidate, lbExclusive, lb)) {
            log.put("!candidate >/≥ lb", candidate);
            candidate = candidate.add(step);
        } else if (!geqOrGe(ub, ubExclusive, candidate)) {
            log.put("!up >/≥ candidate", candidate);
            candidate = candidate.subtract(step);
        }

        return candidate;
    }

    private static String showComp(boolean lbExclusive) {
        return lbExclusive ? " < " : " ≤ ";
    }

    /**
     * Checks whether {@code value} satisfies a lower threshold {@code bound} ({@code value >=
     * bound}, or {@code value > bound} when {@code exclusive} is true).
     */
    private static boolean geqOrGe(Rational a, boolean exclusive, Rational b) {
        int cmp = a.compareTo(b);
        return exclusive ? cmp > 0 : cmp >= 0;
    }
}
