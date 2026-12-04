package org.unicode.cldr.util;

import com.google.common.base.Joiner;
import com.google.common.base.Splitter;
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
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import org.unicode.cldr.util.FullUnitConverter.BoundedNumber.PrecisionType;
import org.unicode.cldr.util.UnitConverter.ConversionInfo;

/**
 * Code for converting from an unmixed unit to either an unmixed or mixed unit, and back,
 * maintaining exact Rational numbers throughout the pipeline.
 *
 * <p>TODO: extend to mixed/unmixed to mixed/unmixed
 */
public class FullUnitConverter {

    private static final Rational MAX_LONG_FROM_RATIONAL =
            Rational.of(BigInteger.valueOf(1L << 53));

    private static final UnitConverterPU UNIT_CONVERTER = new UnitConverterPU();

    // In deriving significant digits, just base it on first digit positions
    // Don't try fewer digits
    private static final boolean ONE_SHOT = true;

    private final boolean invertSource;
    private final Rational[] conversionFactors;
    private final String sourceUnitId;
    private final String[] targetUnitIds;
    private final UnitConverterPU unitConverter; // note, this is mutable; TODO add clone

    /** Create a converter from source/target units. */
    public static FullUnitConverter getConverter(final String sourceUnit, final String targetUnit) {
        return getConverter(sourceUnit, targetUnit, UNIT_CONVERTER);
    }

    /** Get a converter for converting from the target to source. */
    public FullUnitConverter getInverseConverter() {
        return getConverter(targetUnitIds[0], sourceUnitId, unitConverter); // for now, just unmixed
    }

    /**
     * Create a converter from source/target units, plus a UnitConverterPU. The UnitConverterPU is
     * an extension that allows for private-use units.
     */
    public static FullUnitConverter getConverter(
            final String sourceUnit, final String targetUnit, UnitConverterPU unitConverter) {
        List<Rational> conversions = new ArrayList<>();
        List<String> sourceSubunits = Splitter.on("-and-").splitToList(sourceUnit);
        if (sourceSubunits.size() > 1) {
            throw new UnsupportedOperationException(
                    "Mixed source units not yet supported: " + sourceUnit);
        }
        List<String> targetSubunits = Splitter.on("-and-").splitToList(targetUnit);

        Output<String> baseUnitId = new Output<>();
        ConversionInfo info = unitConverter.parseUnitId(sourceUnit, baseUnitId, false);
        if (baseUnitId.value == null) {
            throw new UnitException("Unit not recognized: " + sourceUnit);
        }
        String normalizedSourceUnitId = unitConverter.getReducedUnit(baseUnitId.value);

        Rational lastFactor = null;
        String lastUnit = null;
        boolean invertSource = false;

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
                                    sourceUnit,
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
        targetUnits.add(sourceUnit);
        targetUnits.addAll(targetSubunits);

        for (int i = 1; i < targetUnits.size(); ++i) {
            Rational conversion =
                    unitConverter.convert(
                            Rational.ONE, targetUnits.get(i - 1), targetUnits.get(i), false);
            conversions.add(conversion); // Keep conversion factor exact as Rational
        }

        return new FullUnitConverter(
                sourceUnit, invertSource, conversions, targetSubunits, unitConverter);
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
        return sourceUnitId;
    }

    public String getTargetUnitId() {
        return Joiner.on("-and-").join(targetUnitIds);
    }

    public boolean isInvertSource() {
        return invertSource;
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder();
        sb.append(getSourceUnitId());
        if (invertSource) {
            sb.append(" recip");
        }
        Rational current = Rational.ONE;
        for (int i = 0; i < conversionFactors.length; ++i) {
            if (i != 0) {
                sb.append(" rem");
            }
            Rational conversionFactor = conversionFactors[i];
            sb.append(" ÷ ").append(conversionFactor).append(" → ").append(targetUnitIds[i]);
            current = current.multiply(conversionFactor);
        }
        return sb.toString();
    }

    @Override
    public boolean equals(Object obj) {
        if (!(obj instanceof FullUnitConverter)) return false;
        FullUnitConverter that = (FullUnitConverter) obj;
        return getSourceUnitId().equals(that.getSourceUnitId())
                && invertSource == that.invertSource
                && Arrays.equals(conversionFactors, that.conversionFactors)
                && Arrays.equals(targetUnitIds, that.targetUnitIds);
    }

    @Override
    public int hashCode() {
        return getSourceUnitId().hashCode()
                + (invertSource ? 31 * 31 * 31 : 0)
                + (Arrays.hashCode(conversionFactors) * 31 + Arrays.hashCode(targetUnitIds)) * 31;
    }

    private FullUnitConverter(
            String sourceUnit,
            boolean invertSource,
            List<Rational> conversions,
            List<String> unitsIds,
            UnitConverterPU unitConverter) {
        this.sourceUnitId = sourceUnit;
        this.invertSource = invertSource;
        this.conversionFactors = conversions.toArray(new Rational[0]);
        this.targetUnitIds = unitsIds.toArray(new String[0]);
        this.unitConverter = unitConverter;
    }

    /**
     * Convert formatted numeric strings back to the source unit as a Rational (not rounded). For
     * mixed units, may have fewer numbers than subunits.
     */
    public Rational convertBack(List<String> numbers) {
        Rational result = Rational.ZERO;
        for (int i = numbers.size() - 1; i >= 0; --i) {
            Rational parsed = Rational.of(numbers.get(i));
            Rational conversionFactor = conversionFactors[i];
            result = result.add(parsed).divide(conversionFactor);
        }
        return invertSource ? result.reciprocal() : result;
    }

    /**
     * Convert the converted value(s) back to the source unit
     *
     * @internal for testing only
     */
    public Rational convertBackRaw(Converted converted, boolean rounding) {
        Rational conversionFactor = conversionFactors[converted.leadingCount];
        Rational finalValue =
                !rounding
                        ? converted.finalValue
                        : converted.finalValue.roundToSignificant(converted.finalMaxSignificant);
        Rational result = finalValue.divide(conversionFactor);
        for (int i = converted.leadingCount - 1; i >= 0; --i) {
            conversionFactor = conversionFactors[i];
            result = result.add(Rational.of(converted.leadingValues[i])).divide(conversionFactor);
        }
        return invertSource ? result.reciprocal() : result;
    }

    /**
     * Convert a Rational value, disregarding precision.
     *
     * @internal for testing only
     */
    public Converted convertRaw(Rational source) {
        Converted result = new Converted();
        Rational converted = source;
        int last = conversionFactors.length - 1;
        for (int i = 0; i <= last; ++i) {
            converted = converted.multiply(conversionFactors[i]);
            if (i == last) {
                result.setRational(
                        converted,
                        14,
                        14,
                        BoundedNumber.from(converted, PrecisionType.significant, 1, null));
                break;
            } else {
                BigInteger floor = converted.floor();
                result.addLong(floor.longValueExact());
                converted = converted.subtract(Rational.of(floor));
            }
        }
        return result;
    }

    /**
     * Convert a rational source, using the precision from a HackLocalizedNumberFormatter. This
     * converts the input into a BoundRational, and processes from there.
     *
     * <p>The only reason for a HackLocalizedNumberFormatter is that NormalizedNumberFormatter and
     * LocalizedNormalizedNumberFormatter don't allow access to precision.
     */
    public Converted convert(final Rational source, HackLocalizedNumberFormatter rp) {
        return convert(
                source,
                BoundedNumber.PrecisionType.significant,
                rp.getMinimumSignificantDigits(),
                rp.getMaximumSignificantDigits());
    }

    /**
     * Convert a rational source, using the source precision information. This converts the input
     * into a BoundRational, and processes from there.
     */
    public Converted convert(
            final Rational source,
            PrecisionType precisionType,
            int minimumSFDigits,
            int maximumSFDigits) {
        Converted result = new Converted(); // for testing, Converted carries a log with it.
        BoundedNumber boundedRational =
                BoundedNumber.from(source, precisionType, maximumSFDigits, result.getLog());
        if (boundedRational.getValue().signum() == 0 && invertSource
                || !boundedRational
                        .getValue()
                        .isFinite()) { // handles special cases like non-finite or zero
            Rational target = !invertSource ? source : source.reciprocal();
            result.setRational(target, 1, 1, boundedRational);
            return result;
        }
        result.log("source", boundedRational);
        return convert(boundedRational, maximumSFDigits - minimumSFDigits, result);
    }

    /**
     * Convert a BoundRational source and the converter's source unit to the target value (in the
     * target unit), modifying the input 'Converted' to contain the result.
     */
    public Converted convert(BoundedNumber boundedRational, int deltaMaxToMin, Converted result) {
        //        Rational originalLowerBound = boundedRational.getLowerBound();
        //        Rational originalUpperBound = boundedRational.getUpperBound();

        if (invertSource) {
            if (boundedRational.getValue().equals(Rational.NEGATIVE_INFINITY)) {
                result.log("1/-∞", boundedRational);
                result.setRational(Rational.NaN, 1, 1, boundedRational);
                return result;
            }
            boundedRational.invert();
            result.log("1/x", boundedRational);
        }

        int last = conversionFactors.length - 1;
        for (int i = 0; i <= last; ++i) {
            Rational conversionFactor = conversionFactors[i];
            boundedRational.multiply(conversionFactor);
            String item = i + ") ";
            result.log(item + "×CF", boundedRational);

            if (i == last
                    || boundedRational.getValue().compareTo(MAX_LONG_FROM_RATIONAL) > 0
                    || boundedRational.boundsContainInteger()) {
                BoundedNumber old = boundedRational.clone(); // just for debugging
                boundedRational.adjustBounds();
                if (!old.equals(boundedRational)) {
                    result.log("adj", boundedRational);
                }
                int sigDigits = boundedRational.toSignificantDigits(result.getLog());
                result.log("SD", sigDigits);

                OutputInt sigDigitsOutput = new OutputInt(sigDigits);
                Rational rounded =
                        getBestRounded(boundedRational, sigDigitsOutput, result.getLog());
                result.setRational(
                        rounded, sigDigits - deltaMaxToMin, sigDigitsOutput.value, boundedRational);
                break;
            } else {
                long floor = boundedRational.getFloorAndSubtract();
                result.log(item + "⌊x⌋", floor);
                result.addLong(floor);
                result.log(item + "rem", boundedRational);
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
            BoundedNumber boundedRational, OutputInt sigDigitsOutput, Map<String, String> log) {
        int startingSigDigits = sigDigitsOutput.value;
        if (startingSigDigits < 1) {
            throw new IllegalArgumentException("initial sig digits < 1");
        }

        // We need to adjust the bounds if they have different magnitudes

        Rational lowerBound = boundedRational.lowerBound;
        Rational value = boundedRational.value;
        Rational upperBound = boundedRational.upperBound;

        int lowerBoundDigit1 = lowerBound.firstDigitPosition();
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
            if (rounded.compareTo(lowerBound) < 0) {
                rounded = value.roundToSignificant(attemptedSignficantDigits, RoundingMode.CEILING);
            } else if (rounded.compareTo(upperBound) > 0) {
                rounded = value.roundToSignificant(attemptedSignficantDigits, RoundingMode.FLOOR);
            }
            // verify if ok
            if (rounded.compareTo(lowerBound) < 0 || rounded.compareTo(upperBound) > 0) {
                break; // we failed with this attempt, so return the best so far
            }
            // record the best so far
            best = rounded;
            sigDigitsOutput.value = attemptedSignficantDigits;
            if (ONE_SHOT) {
                break;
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
            result.append(targetUnitIds[i]);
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
        if (rountResult.leadingCount != 0) {
            LocalizedNumberFormatter dfInteger = sourceNf.precision(Precision.integer());
            for (int i = 0; i < rountResult.leadingCount; ++i) {
                result.add(dfInteger.format(rountResult.leadingValues[i]).toString());
            }
        }
        HackLocalizedNumberFormatter dfFinal =
                sourceNf.precision(
                        rountResult.finalMaxSignificant, rountResult.finalMaxSignificant);
        result.add(dfFinal.formatToString(rountResult.finalValue));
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

        private long[] leadingValues = null;
        private int leadingCount = 0;
        private Rational finalValue = Rational.ZERO;
        private int finalMaxSignificant = Integer.MIN_VALUE;
        private int finalMinSignificant = Integer.MIN_VALUE;
        private BoundedNumber finalBoundedNumber;
        private Map<String, String> log = new LinkedHashMap<>();

        public void setRational(
                Rational finalValue, int minSig, int maxSig, BoundedNumber finalBoundedNumber) {
            this.finalValue = finalValue;
            this.finalMinSignificant = minSig < 1 ? 1 : minSig;
            this.finalMaxSignificant = maxSig < minSig ? minSig : maxSig;
            this.finalBoundedNumber = finalBoundedNumber.clone(); // for safety
        }

        public Converted clone() {
            Converted result = new Converted();
            result.leadingValues = leadingValues.clone();
            result.leadingCount = leadingCount;
            result.finalValue = finalValue;
            result.finalMaxSignificant = finalMaxSignificant;
            result.finalMinSignificant = finalMinSignificant;
            result.finalBoundedNumber = finalBoundedNumber;
            // don't clone the log!
            return result;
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
            return finalValue;
        }

        public void log(String string, Object object) {
            log.put(string, object.toString());
        }

        public Map<String, String> getLog() {
            return log;
        }

        public void incrementSignificantDigits() {
            this.finalMinSignificant++;
            this.finalMaxSignificant++;
        }

        public void addLong(long source) {
            if (leadingValues == null) {
                leadingValues = new long[MAX_MIXED_UNITS];
            }
            leadingValues[leadingCount++] = source;
        }

        public void negate() {
            if (leadingValues != null) {
                leadingValues[0] = -leadingValues[0];
            } else if (finalValue != null) {
                finalValue = finalValue.negate();
            }
        }

        @Override
        public String toString() {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < leadingCount; ++i) {
                if (sb.length() != 0) {
                    sb.append(" : ");
                }
                sb.append(leadingValues[i]);
            }
            if (sb.length() != 0) {
                sb.append(" : ");
            }
            String plainString = finalValue.toString();
            sb.append(plainString);
            String decimalString = finalValue.toString(MathContext.DECIMAL32);
            if (!plainString.equals(decimalString)) {
                sb.append("≅");
                sb.append(decimalString);
            }
            sb.append(formatPrecision(finalMinSignificant, finalMaxSignificant));
            return sb.toString();
        }

        @Override
        public boolean equals(Object obj) {
            if (!(obj instanceof Converted)) return false;
            Converted other = (Converted) obj;
            return leadingCount == other.leadingCount
                    && Arrays.equals(leadingValues, other.leadingValues)
                    && Objects.equals(finalValue, other.finalValue)
                    && finalMaxSignificant == other.finalMaxSignificant
                    && finalMinSignificant == other.finalMinSignificant;
        }

        @Override
        public int hashCode() {
            return Objects.hash(
                    leadingCount,
                    leadingValues,
                    finalValue,
                    finalMaxSignificant,
                    finalMinSignificant);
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
     * the value. Note, however, that the lower bounds may be negative. The upperInclusive flag is
     * set IFF the upper bound is to be exclusive, that is, that value < upper.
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
         * <li>Value: 9876
         *
         *     <p>Then that can be cause problems for round-tripping, as described in the spec.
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
            if (otherValue.compareTo(lowerBound) <= 0) return false;
            int otherValueCompareUpper = otherValue.compareTo(upperBound);
            return upperInclusive ? otherValueCompareUpper <= 0 : otherValueCompareUpper < 0;
        }

        /**
         * Given a source, precision type, and digits, produce the upper and lower bounds. This can
         * then feed into the lower-level conversion method.
         */
        public static BoundedNumber from(
                Rational source, PrecisionType type, int maxDigits, Map<String, String> log) {
            if (!source.isFinite()) {
                return from(Sign.from(source.signum()), source, source, source);
            }

            Sign negative;
            if (source.signum() < 0) {
                negative = Sign.negative;
                source = source.abs();
            } else {
                negative = Sign.positive;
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

            Rational lowerBound = source.absIsPowerOfTen() ? source : source.subtract(delta);
            Rational upperBound = source.add(delta);

            return from(negative, lowerBound, source, upperBound);
        }

        /**
         * Produce the reciprocal of lower/value/upper. Note that the upper and lower bounds are
         * exchanged before inverting.
         */
        public BoundedNumber invert() {
            if (value.signum() == 0) {
                this.lowerBound = Rational.INFINITY;
                this.value = Rational.INFINITY;
                this.upperBound = Rational.INFINITY;
                return this;
            }
            Rational temp = lowerBound;
            this.lowerBound = upperBound.reciprocal();
            this.value = value.reciprocal();
            this.upperBound = temp.reciprocal();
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
            BigInteger lowerBoundCeiling = lowerBound.ceil();
            return lowerBoundCeiling.compareTo(upperBound.floor()) <= 0;
        }

        /** Get the significant digits from the bounds. */
        public int toSignificantDigits(Map<String, String> log) {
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
        public long getFloorAndSubtract() {
            BigInteger floor = value.floor();
            Rational floorRat = Rational.of(floor);
            this.value = value.subtract(floorRat);
            this.lowerBound = lowerBound.subtract(floorRat);
            this.upperBound = upperBound.subtract(floorRat);
            return floor.longValueExact();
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
                    ", ",
                    lowerBound.toString(MathContext.DECIMAL32),
                    ", ",
                    value.toString(MathContext.DECIMAL32),
                    ", ",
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
                baseUnitId.value = pair.getFirst();
                return pair.getSecond();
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
                sourceValue = sourceValue.multiply(pair.getSecond().factor);
                sourceUnit = pair.getFirst();
            }

            pair = unitMap.get(targetUnit);
            if (pair != null) {
                targetUnit = pair.getFirst();
                fixTarget = pair.getSecond().factor;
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
            if (finalValue.denominator == BigInteger.ZERO) {
                return finalValue == Rational.INFINITY
                        ? "∞"
                        : finalValue == Rational.NEGATIVE_INFINITY ? "-∞" : "NaN";
            }
            return lnf.format(finalValue.toBigDecimal(MathContext.DECIMAL32)).toString();
        }
    }
}
