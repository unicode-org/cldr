package org.unicode.cldr.util;

import com.google.common.base.Joiner;
import com.google.common.base.Splitter;
import com.ibm.icu.impl.Pair;
import com.ibm.icu.util.Output;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import org.unicode.cldr.util.FullUnitConverter.SourcePrecision.Type;
import org.unicode.cldr.util.Rational.RoundingResult;
import org.unicode.cldr.util.Rational.TargetPrecision;
import org.unicode.cldr.util.UnitConverter.ConversionInfo;

/**
 * Code for converting from an unmixed or mixed unit to either an unmixed or mixed unit, and back,
 * maintaining exact Rational numbers throughout the pipeline.
 *
 * <p>Supports affine offsets (eg, temperature). TODO: extend to bizarre units (eg, Beaufort).
 */
public class FullUnitConverter {

    private static final UnitConverterPU UNIT_CONVERTER = new UnitConverterPU();

    private final boolean invertSource;
    private final List<Rational> toTargetFactors; // largest first
    private final Rational toTargetOffset; // applied when converting source to first target unit
    private final List<Rational> fromSourceFactors; // largest first: size = sourceUnitIds.size - 1
    private final List<String> sourceUnitIds;
    private final List<String> targetUnitIds;

    private final UnitConverterPU unitConverter; // note, this is mutable; TODO add clone

    private FullUnitConverter(
            List<String> sourceUnitIds,
            List<String> targetUnitsIds,
            List<Rational> fromSourceFactors,
            List<Rational> toTargetFactors,
            Rational toTargetOffset,
            boolean invertSource,
            UnitConverterPU unitConverter) {
        this.sourceUnitIds = sourceUnitIds;
        this.targetUnitIds = targetUnitsIds;
        this.fromSourceFactors = List.copyOf(fromSourceFactors); // copy for safety
        this.toTargetFactors = List.copyOf(toTargetFactors);
        this.toTargetOffset = toTargetOffset;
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
                && toTargetOffset.equals(that.toTargetOffset)
                && invertSource == that.invertSource;
    }

    @Override
    public int hashCode() {
        return Objects.hash(
                sourceUnitIds,
                targetUnitIds,
                fromSourceFactors,
                toTargetFactors,
                toTargetOffset,
                invertSource);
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

        boolean isMixed = sourceSubunits.size() > 1 || targetSubunits.size() > 1;

        // Compute conversion factors between adjacent source subunits (from smallest to largest)
        List<Rational> fromSourceConversions = new ArrayList<>();
        Output<String> baseUnitId = new Output<>();
        for (int i = sourceSubunits.size() - 1; i > 0; --i) {
            ConversionInfo subInfo =
                    unitConverter.parseUnitId(sourceSubunits.get(i), baseUnitId, false);
            if (subInfo == null || baseUnitId.value == null) {
                throw new UnitException("Unit not recognized: " + sourceSubunits.get(i));
            }
            if (!subInfo.offset.hasZeroValue()) {
                throw new UnitException(
                        "Mixed units with offsets are not supported: " + sourceUnit_);
            }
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

        ConversionInfo sourceInfo =
                unitConverter.parseUnitId(sourceSubunits.get(0), baseUnitId, false);
        if (sourceInfo == null || baseUnitId.value == null) {
            throw new UnitException("Unit not recognized: " + sourceUnit_);
        }
        if (isMixed && !sourceInfo.offset.hasZeroValue()) {
            throw new UnitException("Mixed units with offsets are not supported: " + sourceUnit_);
        }
        String normalizedSourceUnitId = unitConverter.getReducedUnit(baseUnitId.value);

        Rational lastFactor = null;
        String lastUnit = null;
        ConversionInfo firstTargetInfo = null;
        boolean invertSource = false;

        // Compute conversion factors from largest source to largest target,
        // then from largest target to next-largest target, and so on to the smallest target subunit
        for (String unit : targetSubunits) {
            ConversionInfo info = unitConverter.parseUnitId(unit, baseUnitId, false);
            if (info == null || baseUnitId.value == null) {
                throw new UnitException("Unit not recognized: " + unit);
            }
            if (isMixed && !info.offset.hasZeroValue()) {
                throw new UnitException("Mixed units with offsets are not supported: " + unit);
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
                firstTargetInfo = info;
            } else if (info.factor.compareTo(lastFactor) >= 0) {
                throw new UnitException(badMixed(info, lastFactor, lastUnit, unit));
            }
        }

        boolean hasOffset =
                !sourceInfo.offset.hasZeroValue() || !firstTargetInfo.offset.hasZeroValue();
        if (invertSource && hasOffset) {
            throw new UnitException(
                    "Can’t invert units with offsets: " + sourceUnit_ + " → " + targetUnit);
        }

        Rational toTargetOffset = Rational.ZERO;
        if (hasOffset && sourceInfo.special == null && firstTargetInfo.special == null) {
            // b = s * sFactor + sOffset, t = (b - tOffset) / tFactor
            Rational factor = sourceInfo.factor.divide(firstTargetInfo.factor);
            toTargetOffset =
                    sourceInfo
                            .offset
                            .subtract(firstTargetInfo.offset)
                            .divide(firstTargetInfo.factor);
            toTargetConversions.add(factor);
        } else {
            List<String> targetUnits = new ArrayList<>();
            targetUnits.add(sourceSubunits.get(0));
            targetUnits.addAll(targetSubunits);

            for (int i = 1; i < targetUnits.size(); ++i) {
                Rational conversion =
                        unitConverter.convert(
                                Rational.ONE, targetUnits.get(i - 1), targetUnits.get(i), false);
                toTargetConversions.add(conversion); // Keep conversion factor exact as Rational
            }
        }

        return new FullUnitConverter(
                sourceSubunits,
                targetSubunits,
                fromSourceConversions,
                toTargetConversions,
                toTargetOffset,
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
        Rational current = Rational.TEN;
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
            sb.append(" ÷ ").append(conversionFactor);
            current = current.multiply(conversionFactor);
            if (i == 0 && !toTargetOffset.hasZeroValue()) {
                if (toTargetOffset.compareTo(Rational.ZERO) < 0) {
                    sb.append(" - ").append(toTargetOffset.abs());
                } else {
                    sb.append(" + ").append(toTargetOffset);
                }
                current = current.add(toTargetOffset);
            }
            sb.append(" → ").append(targetUnitIds.get(i));
            example.append(" → ").append(current.toString(MathContext.DECIMAL32));
        }
        return sb.toString() + " (ie, " + example + ")";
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
            SourcePrecision sourcePrecision,
            TargetPrecision targetPrecision) {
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
                BoundedNumber.from(smallestSource, sourcePrecision, result.getLog());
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

        if (!boundedRational.getValue().isFinite()) {
            if (invertSource) {
                boundedRational.invert();
                result.log("1/x", boundedRational.clone());
            }
            result.setFinal(boundedRational.getValue(), 1, 1, boundedRational);
            return result;
        }
        if (invertSource) {
            boundedRational.invert();
            result.log("1/x", boundedRational.clone());
            if (!boundedRational.getValue().isFinite()) {
                result.setFinal(boundedRational.getValue(), 1, 1, boundedRational);
                return result;
            }
        } else if (boundedRational.getValue().hasZeroValue() && toTargetOffset.hasZeroValue()) {
            result.setFinal(boundedRational.getValue(), 1, 1, boundedRational);
            return result;
        }

        int last = toTargetFactors.size() - 1;
        for (int i = 0; i <= last; ++i) {
            Rational conversionFactor = toTargetFactors.get(i);
            result.log("×", conversionFactor);
            boundedRational.multiply(conversionFactor);
            if (i == 0 && !toTargetOffset.hasZeroValue()) {
                result.log("+", toTargetOffset);
                boundedRational.add(toTargetOffset);
            }
            result.log("BN", boundedRational.clone());

            if (i != last && !boundedRational.boundsContainInteger()) {
                Rational leading = boundedRational.getLeadingAndSubtract();
                result.log("⌊x⌋", leading);
                result.addToLeading(leading);
                result.log("rem", boundedRational);
            } else {
                RoundingResult roundingResult =
                        boundedRational.value.computeSignificantDigits(
                                boundedRational.lowerBound,
                                boundedRational.lowerInclusive,
                                boundedRational.upperBound,
                                boundedRational.upperInclusive,
                                targetPrecision,
                                result.log);
                result.setFinal(
                        roundingResult.result(),
                        roundingResult.significantDigits() - sourcePrecision.getMinDelta(),
                        roundingResult.significantDigits(),
                        boundedRational);
                result.log("TRG", result);
                break;
            }
        }

        return result;
    }

    //    /**
    //     * produces a list of formatted numbers (a singleton list for unmixed units, for testing.
    //     *
    //     * @internal
    //     */
    //    public List<String> formattedNumbers(
    //            Converted rountResult, HackLocalizedNumberFormatter sourceNf) {
    //        List<String> result = new ArrayList<>();
    //        if (!rountResult.leadingValues.isEmpty()) {
    //            LocalizedNumberFormatter dfInteger = sourceNf.precision(Precision.integer());
    //            for (int i = 0; i < rountResult.leadingValues.size(); ++i) {
    //                result.add(dfInteger.format(rountResult.leadingValues.get(i)).toString());
    //            }
    //        }
    //        HackLocalizedNumberFormatter dfFinal =
    //                sourceNf.precision(
    //                        rountResult.finalMaxSignificant, rountResult.finalMaxSignificant);
    //        result.add(dfFinal.formatToString(rountResult.finalRoundedValue));
    //        return result;
    //    }

    /**
     * Container for the results of a Rational conversion. It consists of zero or more integer
     * values followed by a final rational and related information about that final rational. It
     * also has a log value. If that is non-null then various information is logged during the
     * process of conversion.
     */
    public static class Converted {

        private List<Rational> leadingValues = new ArrayList<>();
        private Rational finalRoundedValue = Rational.ZERO;
        private int finalMaxSignificant = Integer.MIN_VALUE;
        private int finalMinSignificant = Integer.MIN_VALUE;
        private BoundedNumber finalBoundedNumber;
        private String formattedValue;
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

        public String getFormattedValue() {
            return Rational.toString(
                    getResults(), new MathContext(finalMaxSignificant, RoundingMode.HALF_EVEN));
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

    /** Immutable class with source precision information */
    public static class SourcePrecision {
        public enum Type {
            significant,
            fraction,
            percentage;
        }

        public final Type type;
        public final int minDelta;
        public final int maxDigits;
        public final Rational percentage;

        public SourcePrecision(Type type, int minSignificant, int maxSignificant) {
            if (type == Type.percentage
                    || minSignificant > maxSignificant
                    || type == Type.significant && minSignificant < 1) {
                // allows proleptic fractional digits
                throw new IllegalArgumentException();
            }
            this.type = type;
            this.minDelta = maxSignificant - minSignificant;
            this.maxDigits = maxSignificant;
            percentage = null;
        }

        public SourcePrecision(Rational percentage) {
            this.type = Type.percentage;
            this.percentage = percentage;
            this.minDelta = 0;
            this.maxDigits = 0;
        }

        public int getMinDelta() {
            return minDelta;
        }
    }

    /**
     * A signed Rational value and its exact upper/lower bounds, with lower ≤ value ≤ upper, and
     * lower < upper. It is mutable so that it can be altered in-place, without having to create new
     * objects.
     *
     * <p>Note
     * <li>The {@code lowerInclusive} / {@code upperInclusive} flags indicate whether each endpoint
     *     is included in the interval.
     */
    public static class BoundedNumber {

        private Rational lowerBound;
        private Rational value;
        private Rational upperBound;
        private boolean lowerInclusive;
        private boolean upperInclusive;

        @Override
        public boolean equals(Object obj) {
            if (this == obj) return true;
            BoundedNumber that = (BoundedNumber) obj;
            return lowerBound.equals(that.lowerBound)
                    && value.equals(that.value)
                    && upperBound.equals(that.upperBound)
                    && lowerInclusive == that.lowerInclusive
                    && upperInclusive == that.upperInclusive;
        }

        private BoundedNumber(
                Rational lowerBound,
                boolean lowerInclusive,
                Rational value,
                boolean upperInclusive,
                Rational upperBound) {
            if (lowerBound.compareTo(value) > 0 || value.compareTo(upperBound) > 0) {
                throw new UnitException("Bad value");
            }
            this.lowerBound = lowerBound;
            this.value = value;
            this.upperBound = upperBound;
            this.lowerInclusive = lowerInclusive;
            this.upperInclusive = upperInclusive;
        }

        public static BoundedNumber from(Rational lowerBound, Rational value, Rational upperBound) {
            return new BoundedNumber(lowerBound, true, value, true, upperBound);
        }

        public static BoundedNumber from(
                Rational lowerBound,
                boolean lowerInclusive,
                Rational value,
                boolean upperInclusive,
                Rational upperBound) {
            return new BoundedNumber(lowerBound, lowerInclusive, value, upperInclusive, upperBound);
        }

        public BoundedNumber clone() {
            return new BoundedNumber(lowerBound, lowerInclusive, value, upperInclusive, upperBound);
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
            int otherValueCompareLower = otherValue.compareTo(lowerBound);
            return lowerInclusive ? otherValueCompareLower < 0 : otherValueCompareLower <= 0;
        }

        /**
         * Given a source, precision type, and digits, produce the signed upper and lower bounds.
         * This can then feed into the lower-level conversion method.
         */
        public static BoundedNumber from(
                Rational source, SourcePrecision sourcePrecision, Log log) {
            if (!source.isFinite()) {
                return from(source, source, source);
            }

            // So for 1234, with 2 sig digits, the value is 10;
            // For 1.234 with 2 sig digits, the value is 0.01
            int firstDigitPosition =
                    sourcePrecision.type == Type.fraction ? 0 : source.orderOfMagnitude() + 1;
            if (log != null && sourcePrecision.type == Type.fraction) {
                log.put(
                        "FD:" + sourcePrecision.maxDigits,
                        "SD:" + (source.orderOfMagnitude() + 1 + sourcePrecision.maxDigits));
            }
            Rational increment =
                    Rational.getIncrement(firstDigitPosition, sourcePrecision.maxDigits);

            source = source.roundByIncrement(increment);
            Rational delta = increment.divide(Rational.TWO);

            // Under HALF_EVEN rounding, even multiples of increment own their halfway boundaries
            // (closed interval), while odd multiples do not (open interval). This keeps adjacent
            // source intervals disjoint under exact affine offsets (e.g., celsius ↔ kelvin).
            boolean inclusive = !source.divide(increment).numerator.testBit(0);

            Rational lowerBound = source.subtract(delta);
            Rational upperBound = source.add(delta);

            return from(lowerBound, inclusive, source, inclusive, upperBound);
        }

        /**
         * Produce the reciprocal of lower/value/upper. Note that the upper and lower bounds are
         * exchanged before inverting.
         */
        public BoundedNumber invert() {
            if (value.hasZeroValue()) {
                Rational inf =
                        value.equals(Rational.NEGATIVE_ZERO)
                                ? Rational.NEGATIVE_INFINITY
                                : Rational.INFINITY;
                this.lowerBound = inf;
                this.value = inf;
                this.upperBound = inf;
                return this;
            }
            Rational newLower = upperBound.reciprocal();
            this.value = value.reciprocal();
            this.upperBound = lowerBound.reciprocal();
            this.lowerBound = newLower;
            boolean tempInc = lowerInclusive;
            lowerInclusive = upperInclusive;
            upperInclusive = tempInc;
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
            if (conversionFactor.compareTo(Rational.ZERO) < 0) {
                swapBounds();
            }
            return this;
        }

        private void swapBounds() {
            Rational temp = lowerBound;
            lowerBound = upperBound;
            upperBound = temp;
            boolean tempInc = lowerInclusive;
            lowerInclusive = upperInclusive;
            upperInclusive = tempInc;
        }

        private void negateInPlace() {
            Rational newLower = upperBound.negate();
            Rational newUpper = lowerBound.negate();
            lowerBound = newLower;
            value = value.negate();
            upperBound = newUpper;
            boolean tempInc = lowerInclusive;
            lowerInclusive = upperInclusive;
            upperInclusive = tempInc;
        }

        /** Divide lower/value/upper by a value */
        public BoundedNumber divideBy(Rational conversionDivisor) {
            this.value = value.divide(conversionDivisor);
            this.lowerBound = lowerBound.divide(conversionDivisor);
            this.upperBound = upperBound.divide(conversionDivisor);
            if (conversionDivisor.compareTo(Rational.ZERO) < 0) {
                swapBounds();
            }
            return this;
        }

        /** Do the bounds contain an integer? */
        public boolean boundsContainInteger() {
            Rational lowerBoundCeiling = lowerBound.ceil();
            return lowerBoundCeiling.compareTo(upperBound.floor()) <= 0;
        }

        /**
         * Extract the leading integer subunit (truncating toward zero) and subtract it from
         * lower/value/upper. If the value is negative and the extracted integer is non-zero, the
         * remainder is negated so subsequent mixed-unit subunits stay positive (e.g., -3.5 ft →
         * -3:6 ft-and-in). If the extracted integer is 0, the remainder keeps its negative sign
         * (e.g., -0.5 ft → 0:-6 ft-and-in).
         */
        public Rational getLeadingAndSubtract() {
            boolean isNegative = value.compareTo(Rational.ZERO) < 0;
            Rational leading = isNegative ? value.ceil() : value.floor();
            this.value = value.subtract(leading);
            this.lowerBound = lowerBound.subtract(leading);
            this.upperBound = upperBound.subtract(leading);
            if (isNegative && !leading.hasZeroValue()) {
                negateInPlace();
            }
            return leading;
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

        @Override
        public String toString() {
            return Joiners.ES.join(
                    "⟪",
                    lowerBound.toString(MathContext.DECIMAL32),
                    (lowerInclusive ? " ≤ " : " < "),
                    value.toString(MathContext.DECIMAL32),
                    (upperInclusive ? " ≤ " : " < "),
                    upperBound.toString(MathContext.DECIMAL32),
                    "⟫");
        }

        public Rational getDelta() {
            Rational deltaLB = value.subtract(lowerBound);
            Rational deltaUB = upperBound.subtract(value);
            return deltaLB.min(deltaUB);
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

        public Object get(String label) {
            Optional<Pair<String, Object>> temp =
                    items.stream().filter(x -> x.first.equals(label)).findFirst();
            return temp.isEmpty() ? null : temp.get().second;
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

    /** Special class for allowing private-use units, to allow for testing. */
    public static class UnitConverterPU {
        static final UnitConverter baseUnitConverter =
                SupplementalDataInfo.getInstance().getUnitConverter();

        final ConcurrentHashMap<String, Pair<String, ConversionInfo>> unitMap =
                new ConcurrentHashMap<>();

        public UnitConverterPU addPrivateUnit(
                String privateUnit, String normalizedBaseUnit, Rational conversionFactor) {
            return addPrivateUnit(privateUnit, normalizedBaseUnit, conversionFactor, Rational.ZERO);
        }

        public UnitConverterPU addPrivateUnit(
                String privateUnit,
                String normalizedBaseUnit,
                Rational conversionFactor,
                Rational offset) {
            if (!privateUnit.startsWith("xxx-")) {
                throw new UnitException("Private-use units must start with 'xxx-'");
            }
            ConversionInfo conversionInfo = new ConversionInfo(conversionFactor, offset);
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
            ConversionInfo fixTarget = null;
            Pair<String, ConversionInfo> pair = unitMap.get(sourceUnit);
            if (pair != null) {
                sourceValue = pair.second.convert(sourceValue);
                sourceUnit = pair.first;
            }

            pair = unitMap.get(targetUnit);
            if (pair != null) {
                targetUnit = pair.first;
                fixTarget = pair.second;
            }

            Rational targetValue =
                    baseUnitConverter.convert(sourceValue, sourceUnit, targetUnit, showYourWork);

            if (fixTarget != null) {
                targetValue = fixTarget.convertBackwards(targetValue);
            }
            return targetValue;
        }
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
