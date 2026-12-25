package org.unicode.cldr.unittest;

import com.google.common.base.Splitter;
import com.google.common.collect.Iterables;
import com.google.common.collect.Lists;
import com.ibm.icu.impl.Pair;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.unicode.cldr.icu.dev.test.TestFmwk;
import org.unicode.cldr.util.FullUnitConverter;
import org.unicode.cldr.util.FullUnitConverter.Converted;
import org.unicode.cldr.util.FullUnitConverter.Log;
import org.unicode.cldr.util.FullUnitConverter.SourcePrecision;
import org.unicode.cldr.util.FullUnitConverter.SourcePrecision.Type;
import org.unicode.cldr.util.FullUnitConverter.UnitConverterPU;
import org.unicode.cldr.util.Joiners;
import org.unicode.cldr.util.Rational;
import org.unicode.cldr.util.Rational.RoundingResult;
import org.unicode.cldr.util.Rational.TargetPrecision;

public class TestFullConversion extends TestFmwk {

    public static void main(String[] args) {
        new TestFullConversion().run(args);
    }

    static final UnitConverterPU ucpu =
            new UnitConverterPU().addPrivateUnit("xxx-private", "meter", Rational.of("3/5"));

    private static final boolean SHOW_TABLE = System.getProperty("SHOW_TABLE") != null;

    public void testARow() {
        System.out.println();
        String[][] tests = {
            // source value(s), unit, precision, exp. target value(s), expected error result?
            // precision is for the last listed value
            {"5:2.3", "rod-and-yard", "2", "foot-and-inch", "89:5"},
            {"5:2.3", "rod-and-yard", "3", "foot-and-inch", "89:4.8"},
            {"0:2.3", "rod-and-yard", "2", "foot-and-inch", "6.9"},
            {"1", "furlong-per-fortnight", "2", "hour-per-mile", "2700"},
            {"1", "radian", "2", "degree", "57"},
            {"1", "radian", "3", "degree", "57.3"},
            {"1", "foot-and-pound", "2", "yard", "Can’t convert from pound to foot"},
            // Mismatched units
            {"2", "bar", "5", "pound-force-per-square-inch", "29.0075"},
            {
                "1",
                "yard",
                "2",
                "foot-and-pound",
                "Mismatched baseUnitIds for yard&pound: meter≠kilogram"
            },
            //  {"0.3183098861837907", "pound-force-per-square-inch", "10", "bar"},
            //  {"10.185916357881302", "meter-per-second", "2", "minute-per-mile"},
        };
        int testCount = 0;
        for (String[] test : tests) {
            ++testCount;
            List<Rational> amountList = Rational.fromMixed(test[0]);
            String sourceUnit = test[1];
            int sigDigit = Integer.parseInt(test[2]);
            String targetUnit = test[3];
            String expected = test[4];

            String actual;
            try {
                FullUnitConverter converter =
                        FullUnitConverter.getConverter(sourceUnit, targetUnit);
                Converted result =
                        converter.convert(
                                amountList,
                                new SourcePrecision(Type.significant, sigDigit, sigDigit),
                                Rational.TargetPrecision.fine);
                actual =
                        Rational.toString(
                                result.getRawResults(),
                                new MathContext(
                                        result.getFinalMaxSignificant(), RoundingMode.HALF_EVEN));
            } catch (Exception e) {
                actual = e.getMessage();
            }
            // actual is either an error message or the formatted target value
            assertEquals(testCount + " " + Arrays.asList(test), expected, actual);
        }
    }

    public void testOddities() {
        Object[][] tests = {
            {Rational.NaN, "radian", 2, "degree", "NaN ⟨1⟩"},
            {Rational.ZERO, "radian", 2, "degree", "0 ⟨1⟩"},
            {Rational.NEGATIVE_ZERO, "radian", 2, "degree", "-0 ⟨1⟩"},
            {Rational.INFINITY, "radian", 2, "degree", "∞ ⟨1⟩"},
            {Rational.NEGATIVE_INFINITY, "radian", 2, "degree", "-∞ ⟨1⟩"},
            // inverting
            {Rational.NaN, "radian", 2, "per-radian", "NaN ⟨1⟩"},
            {Rational.ZERO, "radian", 2, "per-radian", "∞ ⟨1⟩"},
            {Rational.NEGATIVE_ZERO, "radian", 2, "per-radian", "-∞ ⟨1⟩"},
            {Rational.INFINITY, "radian", 2, "per-radian", "0 ⟨1⟩"},
            {Rational.NEGATIVE_INFINITY, "radian", 2, "per-radian", "-0 ⟨1⟩"},
        };

        int testline = 0;

        for (Object[] test : tests) {
            ++testline;
            Rational amount = (Rational) test[0];
            String sourceUnit = (String) test[1];
            int sigDigit = (int) test[2];
            String targetUnit = (String) test[3];
            String expected = (String) test[4];

            FullUnitConverter converter =
                    FullUnitConverter.getConverter(sourceUnit, targetUnit, ucpu);

            Converted converted =
                    converter.convert(
                            List.of(amount),
                            new SourcePrecision(
                                    SourcePrecision.Type.significant, sigDigit, sigDigit),
                            Rational.TargetPrecision.fine);

            assertEquals(
                    testline + " " + Joiners.COMMA_SP.join(Arrays.asList(test)),
                    expected,
                    converted.toString());
        }
    }

    static class Progress {
        int errors;
        int ok;
    }

    public void testSamples() {
        if (SHOW_TABLE) System.out.println();

        String[][] samples = {
            //            {"Deliberate errors"},
            //            {
            //                "furlong",
            //                "1",
            //                "meter-and-fortnight",
            //                "Mismatched baseUnitIds for furlong&fortnight: meter≠second"
            //            },
            //            {"meter", "1", "foot-and-yard", "Bad mixed units: foot (381/1250) <= yard
            // (1143/1250)"},
            //            {"meter", "1", "foot-and-foot", "Bad mixed units: foot (381/1250) <= foot
            // (381/1250)"},
            {"Unmixed units"},
            {"meter", "foot"},
            {"pound-force-per-square-inch", "bar"},
            {"meter", "yard"},
            {"degree", "radian"},
            {"Formatting mixed unit"},
            {"degree", "degree-and-arc-minute-and-arc-second"},
            {"Mixed units"},
            {"centimeter", "foot-and-inch"},
            {"meter", "yard-and-foot"},
            {"radian", "degree-and-arc-minute-and-arc-second"},
            {"week", "day-and-hour-and-minute"},
            {"kilometer", "mile-and-rod-and-foot-and-inch"},
            {"Inverse units"},
            {"meter-per-second", "minute-per-mile"},
            {"mile-per-gallon", "liter-per-100-kilometer"},
            {"Mixed Inverse units"},
            {"meter-per-second", "minute-per-mile-and-second-per-mile"},
            {"Units with offsets"},
            {"celsius", "fahrenheit"},
            //            {"celsius", "kelvin"},
            //            {"fahrenheit", "kelvin"},
            //            {"fahrenheit", "rankine"},
        };

        List<List<Rational>> defaultSamples2 = getDefaultSamples(10, 1, 100, Rational.TENTH);
        Progress totalErrors = new Progress();
        String x = Rational.ONE.toString(new MathContext(5, RoundingMode.HALF_EVEN), true);
        List<String> table = new ArrayList<>();

        for (String[] sample : samples) {
            String sourceUnit = sample[0];
            if (sample.length == 1) { // grouping
                table.add("");
                table.add(sourceUnit); // really a comment
                continue;
            }
            String targetUnit = sample[1];
            List<List<Rational>> defaultSamples = defaultSamples2;
            // Check uniqueness
            FullUnitConverter converter = FullUnitConverter.getConverter(sourceUnit, targetUnit);

            check(sourceUnit, targetUnit, 2, defaultSamples, converter, table);
            FullUnitConverter converter2 = FullUnitConverter.getConverter(targetUnit, sourceUnit);
            check(targetUnit, sourceUnit, 2, defaultSamples, converter2, table);

            // check(defaultSamples, sourceUnit, topPrecision, targetUnit, null);
        }
        if (SHOW_TABLE) {
            table.stream().forEach(System.out::println);
        }
        logln("Errors: " + totalErrors.errors + "\tOK: " + totalErrors.ok);
    }

    private void check(
            String sourceUnit,
            String targetUnit,
            int precision,
            List<List<Rational>> defaultSamples,
            FullUnitConverter converter,
            List<String> table) {
        MathContext STD = new MathContext(precision, RoundingMode.HALF_EVEN);
        if (SHOW_TABLE) {
            table.add("");
            table.add(converter.toString());
        }

        int andCount = Iterables.size(Splitter.on("-and-").split(sourceUnit)) - 1;

        List<Rational> prefix = Collections.nCopies(andCount, Rational.TWO);

        String lastValue = null;
        for (List<Rational> s : defaultSamples) {
            if (!prefix.isEmpty()) {
                List<Rational> newList = Lists.newArrayList(prefix);
                newList.addAll(s);
                s = newList;
            }
            String formattedSourceValue = Rational.toString(s, STD);
            Converted result =
                    converter.convert(
                            s,
                            new SourcePrecision(Type.significant, precision, precision),
                            Rational.TargetPrecision.semifine);
            int targetPrecision = result.getFinalMaxSignificant();
            List<Rational> convertedValue = result.getResults();
            String formattedTargetValue =
                    Rational.toString(
                            convertedValue,
                            new MathContext(targetPrecision, RoundingMode.HALF_EVEN));
            if (lastValue != null) {
                assertTrue(
                        sourceUnit
                                + " "
                                + formattedSourceValue
                                + " <"
                                + precision
                                + "> → "
                                + targetUnit
                                + " "
                                + result,
                        !formattedTargetValue.equals(lastValue));
            }
            lastValue = formattedTargetValue;
            if (SHOW_TABLE) {
                table.add(
                        Joiners.TAB.join(
                                precision,
                                formattedSourceValue,
                                sourceUnit,
                                result.getFinalMaxSignificant(),
                                formattedTargetValue,
                                targetUnit));
            }
        }
    }

    private List<List<Rational>> getDefaultSamples(
            int start, int increment, int limit, Rational factor) {
        Set<List<Rational>> defaultSamples_ = new LinkedHashSet<>();
        defaultSamples_.add(List.of(Rational.NEGATIVE_INFINITY));
        defaultSamples_.add(List.of(Rational.ZERO));
        // defaultSamples_.add(List.of(Rational.NEGATIVE_ZERO)); add later

        for (int sourceAmount = start; sourceAmount < limit; sourceAmount += increment) {
            defaultSamples_.add(List.of(factor.multiply(Rational.of(sourceAmount))));
        }
        defaultSamples_.add(List.of(Rational.INFINITY));
        defaultSamples_.add(List.of(Rational.NaN));

        return List.copyOf(defaultSamples_);
    }

    public void testRounding() {
        Rational source = Rational.of(Math.PI).multiply(Rational.of(1000));

        for (int sig = 1; sig <= 15; ++sig) {
            Rational rounded = source.roundToSignificant(sig);
            String roundedValue = rounded.toString();
            if (SHOW_TABLE) {
                System.out.println(Joiners.COMMA_SP.join(sig, roundedValue));
            }
        }
    }

    //
    //    public void testBoundedRational() {
    //
    //        String[][] tests = {
    //            // value, precisionType, sig. Digits, lowerBound, value, upperBound
    //            {"1234.5", "significant", "5", "1234.45", "1234.5", "1234.55"},
    //            {"1234.5", "fraction", "1", "1234.45", "1234.5", "1234.55"},
    //            {"-1234.5", "significant", "5", "1234.45", "1234.5", "1234.55"},
    //            {"-1234.5", "fraction", "1", "1234.45", "1234.5", "1234.55"},
    //            {"10", "significant", "2", "10", "10", "10.5"},
    //            {"0", "fraction", "2", "-0.005", "0", "0.005"},
    //            {"0", "significant", "5", "-0.00005", "0", "0.00005"},
    //            {"0", "fraction", "1", "-0.05", "0", "0.05"},
    //            {"0", "fraction", "0", "-0.5", "0", "0.5"},
    //        };
    //        for (String[] test : tests) {
    //            Rational value = Rational.of(test[0]);
    //            PrecisionType type = PrecisionType.valueOf(test[1]);
    //            int digits = Integer.valueOf(test[2]);
    //            Rational expectedLower = Rational.of(test[3]);
    //            Rational expectedValue = Rational.of(test[4]);
    //            Rational expectedUpper = Rational.of(test[5]);
    //
    //            String msg = Arrays.toString(test);
    //
    //            BoundedNumber bd = BoundedNumber.from(value, type, digits, null);
    //            if (bd != null) {
    //                Sign expectedNeg = Sign.from(value.signum());
    //                assertEquals(msg + " negative", expectedNeg, bd.getNegative());
    //                assertEquals(msg + " lowerBound", expectedLower, bd.getLowerBound());
    //                assertEquals(msg + " value", expectedValue, bd.getValue());
    //                assertEquals(msg + " upperBound", expectedUpper, bd.getUpperBound());
    //            } else {
    //                assertTrue(
    //                        "Value is either 0 or not finite: " + value,
    //                        value.equals(Rational.ZERO) || !Double.isFinite(value.doubleValue()));
    //            }
    //        }
    //    }

    public void testRoundByIncrement() {
        String[][] tests = {
            // source, increment, result
            {"100/3", "100", "0"},
            {"100/3", "10", "30"},
            {"100/3", "1", "33"},
            {"100/3", "0.1", "33.3"},
            {"100/3", "0.01", "33.33"},
        };
        for (String[] test : tests) {
            Rational source = Rational.of(test[0]);
            Rational increment = Rational.of(test[1]);
            Rational expected = Rational.of(test[2]);

            Rational actual = source.roundByIncrement(increment);
            assertEquals(
                    Joiners.ES.join(
                            "src: ", source.doubleValue(), " inc: ", increment.doubleValue()),
                    expected,
                    actual);
        }
    }

    public void testFloor() {
        assertEquals("ceil 1.5", Rational.TWO, Rational.of("1.5").ceil());
        assertEquals("floor 1.5", Rational.ONE, Rational.of("1.5").floor());
        assertEquals("ceil 1", Rational.ONE, Rational.of(1).ceil());
        assertEquals("floor 1", Rational.ONE, Rational.of(1).floor());
        assertEquals("ceil 0", Rational.ZERO, Rational.of(0).ceil());
        assertEquals("floor 0", Rational.ZERO, Rational.of(0).floor());
        assertEquals("ceil -1", Rational.NEGATIVE_ONE, Rational.of(-1).ceil());
        assertEquals("floor -1", Rational.NEGATIVE_ONE, Rational.of(-1).floor());
        assertEquals("ceil -1.5", Rational.NEGATIVE_ONE, Rational.of("-1.5").ceil());
        assertEquals("floor -1.5", Rational.of(-2), Rational.of("-1.5").floor());
    }

    public void testRoundingModes() {
        String[][] tests = {
            // value, increment, mode, expectedResult
            {"1.5", "1", "HALF_UP", "2"},
            {"1.5", "1", "HALF_EVEN", "2"},
            {"1.5", "1", "HALF_DOWN", "1"},
            {"2.5", "1", "HALF_UP", "3"},
            {"2.5", "1", "HALF_EVEN", "2"},
            {"2.5", "1", "HALF_DOWN", "2"},
            {"-1.5", "1", "HALF_UP", "-2"},
            {"-1.5", "1", "HALF_EVEN", "-2"},
            {"-1.5", "1", "HALF_DOWN", "-1"},
            {"-2.5", "1", "HALF_UP", "-3"},
            {"-2.5", "1", "HALF_EVEN", "-2"},
            {"-2.5", "1", "HALF_DOWN", "-2"},
        };
        for (String[] test : tests) {
            Rational value = Rational.of(test[0]);
            int significant = Integer.parseInt(test[1]);
            RoundingMode mode = RoundingMode.valueOf(test[2]);
            Rational expected = Rational.of(test[3]);
            Rational actual = value.roundToSignificant(significant, mode);
            assertEquals(Joiners.COMMA_SP.join(test), expected, actual);
        }
    }

    public void testShane() {
        if (!SHOW_TABLE) {
            return;
        }
        String[][] tests = {
            // meters, feet
            {"0", "0"},
            {"0.1", "0.3"},
            {"0.2", "0.7"},
            {"0.3", "1"},
            {"0.4", "1.3"},
            {"0.5", "1.6"},
            {"0.6", "2"},
            {"0.7", "2.3"},
            {"0.8", "2.6"},
            {"0.9", "3.0"},
            {"1", "3"},
            {"1.0", "3.3"},
            {"1.1", "3.6"},
            {"1.2", "4"},
            {"1.3", "4.3"},
            {"1.4", "4.6"},
            {"1.5", "5"},
            {"1.6", "5.2"},
            {"1.7", "5.6"},
            {"1.8", "6"},
            {"1.9", "6.2"},
            {"2", "7"},
            {"2.0", "6.6"},
            {"2.1", "6.9"},
            {"2.2", "7.2"},
            {"2.3", "7.5"},
            {"2.4", "8"},
            {"2.5", "8.2"},
            {"2.6", "8.5"},
            {"2.7", "9"},
            {"2.8", "9.2"},
            {"2.9", "9.5"},
            {"3", "10"},
            {"3.0", "10"},
            {"3.1", "10.2"},
        };
        FullUnitConverter converter = FullUnitConverter.getConverter("meter", "foot");

        System.out.println(
                "\nMeters\tSD\tS-Feet\tSD\t≠?\tM-Feet\tSD\tLog details: ⟪value sign, LB, value, UB⟫, diglp=digit 1 position, SD=sig dig.");
        for (String[] test : tests) {
            String metersString = test[0];
            Rational metersValue = Rational.of(metersString);
            String feetString = test[1];
            int meterSig = sigDigitsFromString(metersString);
            int footSig = sigDigitsFromString(feetString);
            Converted converted =
                    converter.convert(
                            List.of(metersValue),
                            new SourcePrecision(Type.significant, meterSig, meterSig),
                            Rational.TargetPrecision.semifine);
            String feetString2 = Rational.toString(converted.getResults(), MathContext.DECIMAL32);

            boolean feetValuesEqual = feetString.equals(feetString2);
            System.out.println(
                    Joiners.TAB.join(
                            metersString,
                            meterSig,
                            feetString,
                            footSig,
                            feetValuesEqual ? "" : "≠",
                            feetString2,
                            converted.getFinalMaxSignificant(),
                            converted.getLog()));
        }
    }

    //    public void testRoundTrip() {
    //        String[][] tests = {
    //            // meters, feet
    //            {"meter", "foot"},
    //            {"foot", "meter"},
    //            {"megameter", "inch"},
    //            {"inch", "megameter"},
    //            {"meter-per-second", "minute-per-foot"},
    //            // TODO for mixed units, need to rework the test more.
    //            // {"meter", "foot-and-inch"},
    //            // {"rod-and-yard", "foot-and-inch"},
    //        };
    //        List<List<Rational>> singleSamples = getSampleNumbers();
    //        List<List<Rational>> dualSamples =
    //                singleSamples.stream()
    //                        .map(
    //                                x -> {
    //                                    Rational y = x.get(0);
    //                                    if (!y.isFinite()) {
    //                                        return x;
    //                                    }
    //                                    Rational z = y.floor();
    //                                    Rational w = y.subtract(z).multiply(Rational.TWO);
    //                                    return List.of(z, w);
    //                                })
    //                        .toList();
    //
    //        StringBuilder sb =
    //                new StringBuilder(
    //                        "\nFD\tSValue\tSUnit\tTSD\tTValue\tTUnit\tLog details: SRC=source, FD=
    // frac. dig. SD=sig dig. BN=value with bounds: ⟪value-sign, LB, value, UB⟫, diglp=digit 1
    // position, BΔ=value-bounds delta, LBΔ=value-LB value, RAW= bounded final value, TRG=target
    // bounded value\n");
    //        for (String[] test : tests) {
    //            String sourceUnit = test[0];
    //            String targetUnit = test[1];
    //            List<List<Rational>> samples;
    //            if (sourceUnit.contains("-and-")) {
    //                samples = dualSamples;
    //            } else {
    //                samples = singleSamples;
    //            }
    //            check(samples, sourceUnit, 1, targetUnit, sb);
    //        }
    //        if (SHOW_TABLE) {
    //            System.out.println(sb);
    //        }
    //    }

    private int sigDigitsFromString(String test) {
        String temp = test.replace(".", "").replaceFirst("^0+", "");
        return temp.isEmpty() ? 1 : temp.length();
    }

    public void testAgainstDouble() {
        List<Pair<Rational, Double>> tests =
                List.of(
                        Pair.of(Rational.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY),
                        Pair.of(Rational.TWO.negate(), -2d),
                        Pair.of(Rational.NEGATIVE_ONE, -1d),
                        Pair.of(Rational.NEGATIVE_ZERO, -0d),
                        Pair.of(Rational.ZERO, 0d),
                        Pair.of(Rational.ONE, 1d),
                        Pair.of(Rational.TWO, 2d),
                        Pair.of(Rational.INFINITY, Double.POSITIVE_INFINITY),
                        Pair.of(Rational.NaN, Double.NaN));

        int testLine = 0;
        Rational lastRat = null;
        double lastDub = 3;
        for (int i = 0; i < tests.size(); ++i) {
            ++testLine;
            Rational rat = tests.get(i).first;
            Double dub = tests.get(i).second;
            if (lastRat != null) {
                int ratComp = rat.compareTo(lastRat);
                int dubComp = Double.compare(dub, lastDub);
                assertEquals(
                        testLine + ") " + dub + " comp " + lastDub + " vs " + rat + " comp "
                                + lastRat,
                        dubComp,
                        ratComp);
            }
            boolean ratEq = rat.equals(rat);
            boolean dubEq = dub.equals(dub);
            assertEquals(testLine + ") " + "Self= " + dub + " vs " + rat, dubEq, ratEq);

            Double toDub = rat.doubleValue();
            assertEquals(testLine + ") " + "toDub= " + dub + " vs " + toDub, dub, toDub);
            Rational toRat = Rational.of(toDub);
            assertEquals(testLine + ") " + "toRat= " + rat + " vs " + toRat, rat, toRat);

            Rational ratAbs = rat.abs();
            double dubAbs = Math.abs(dub);
            assertEquals(
                    testLine + ") " + "abs " + dub + " vs " + rat, dubAbs, ratAbs.doubleValue());

            for (int j = 0; j < tests.size(); ++j) {
                Rational rat2 = tests.get(j).first;
                double dub2 = tests.get(j).second;
                {
                    Rational ratMul = rat.multiply(rat2);
                    double dubMul = dub * dub2;
                    assertEquals(
                            testLine + ") " + rat + " * " + rat2, dubMul, ratMul.doubleValue());
                }
                {
                    Rational ratDiv = rat.divide(rat2);
                    double dubDiv = dub / dub2;
                    assertEquals(
                            testLine + ") " + rat + " / " + rat2, dubDiv, ratDiv.doubleValue());
                }
                {
                    Rational ratAdd = rat.add(rat2);
                    double dubAdd = dub + dub2;
                    assertEquals(
                            testLine + ") " + rat + " + " + rat2, dubAdd, ratAdd.doubleValue());
                }
                {
                    Rational ratSub = rat.subtract(rat2);
                    double dubSub = dub - dub2;
                    assertEquals(
                            testLine + ") " + rat + " + " + rat2, dubSub, ratSub.doubleValue());
                }
            }

            lastRat = rat;
            lastDub = dub;
        }
    }

    // a batch of tests suggested by AI

    public void testNegativeRoundingModes() {
        String[][] tests = {
            // value, increment, mode, expectedResult
            {"-1.5", "1", "CEILING", "-1"},
            {"-1.5", "1", "FLOOR", "-2"},
            {"-2.3", "1", "CEILING", "-2"},
            {"-2.3", "1", "FLOOR", "-3"},
            {"-0.7", "1", "CEILING", "0"},
            {"-0.7", "1", "FLOOR", "-1"},
        };

        for (String[] test : tests) {
            Rational value = Rational.of(test[0]);
            Rational increment = Rational.of(test[1]);
            RoundingMode mode = RoundingMode.valueOf(test[2]);
            Rational expected = Rational.of(test[3]);

            Rational actual = value.roundByIncrement(increment, mode);
            assertEquals(Joiners.COMMA_SP.join(test), expected, actual);
        }
    }

    public void testNegativeZeroOperations() {
        // 1. Verify roundByIncrement on -0 across modes
        for (RoundingMode mode : RoundingMode.values()) {
            Rational rounded = Rational.NEGATIVE_ZERO.roundByIncrement(Rational.ONE, mode);
            assertEquals("Rounding -0 with " + mode, Rational.NEGATIVE_ZERO, rounded);
        }

        // 2. Fundamental operations
        assertEquals("abs(-0)", Rational.ZERO, Rational.NEGATIVE_ZERO.abs());
        assertEquals("negate(-0)", Rational.ZERO, Rational.NEGATIVE_ZERO.negate());
        assertEquals(
                "reciprocal(-0)", Rational.NEGATIVE_INFINITY, Rational.NEGATIVE_ZERO.reciprocal());
        assertEquals(
                "reciprocal(-INF)",
                Rational.NEGATIVE_ZERO,
                Rational.NEGATIVE_INFINITY.reciprocal());

        // 3. Multiplication sign rules
        assertEquals(
                "-0 * 2", Rational.NEGATIVE_ZERO, Rational.NEGATIVE_ZERO.multiply(Rational.TWO));
        assertEquals(
                "-0 * -2", Rational.ZERO, Rational.NEGATIVE_ZERO.multiply(Rational.TWO.negate()));
    }

    public void testMixedUnitOmittedZeros() {
        FullUnitConverter converter = FullUnitConverter.getConverter("foot-and-inch", "meter");
        SourcePrecision sPrecision = new SourcePrecision(Type.significant, 3, 3);
        Rational.TargetPrecision tPrecision = Rational.TargetPrecision.fine;

        // [1 foot] (trailing 0 inch omitted) vs [1 foot, 0 inch]
        Converted resultOmitted = converter.convert(List.of(Rational.ONE), sPrecision, tPrecision);
        Converted resultExplicit =
                converter.convert(List.of(Rational.ONE, Rational.ZERO), sPrecision, tPrecision);

        assertNotEquals(
                "Omitted vs Explicit trailing zero value",
                resultOmitted.getFinalValue(),
                resultExplicit.getFinalValue());
        assertNotEquals("Omitted vs Explicit formatted string", resultOmitted, resultExplicit);
    }

    public void testSpecialCompareToMatrix() {
        Rational[] values = {
            Rational.NEGATIVE_INFINITY,
            Rational.of(-2),
            Rational.NEGATIVE_ONE,
            Rational.NEGATIVE_ZERO,
            Rational.ZERO,
            Rational.ONE,
            Rational.TWO,
            Rational.INFINITY,
            Rational.NaN
        };

        for (int i = 0; i < values.length; ++i) {
            for (int j = 0; j < values.length; ++j) {
                int expected = Integer.compare(i, j);
                int actual = values[i].compareTo(values[j]);
                assertEquals(values[i] + " compareTo " + values[j], expected, actual);
            }
        }
    }

    public void testReciprocalSpecialConversions() {
        Object[][] tests = {
            // input, sourceUnit, targetUnit, expectedTarget
            {Rational.ZERO, "mile-per-gallon", "liter-per-100-kilometer", "∞ ⟨1⟩"},
            {Rational.NEGATIVE_ZERO, "mile-per-gallon", "liter-per-100-kilometer", "-∞ ⟨1⟩"},
            {Rational.INFINITY, "mile-per-gallon", "liter-per-100-kilometer", "0 ⟨1⟩"},
            {Rational.NEGATIVE_INFINITY, "mile-per-gallon", "liter-per-100-kilometer", "-0 ⟨1⟩"},
            {Rational.NaN, "mile-per-gallon", "liter-per-100-kilometer", "NaN ⟨1⟩"},
        };

        SourcePrecision sPrecision = new SourcePrecision(Type.significant, 1, 1);
        Rational.TargetPrecision tPrecision = Rational.TargetPrecision.fine;

        for (Object[] test : tests) {
            Rational amount = (Rational) test[0];
            String sourceUnit = (String) test[1];
            String targetUnit = (String) test[2];
            String expected = (String) test[3];

            FullUnitConverter converter =
                    FullUnitConverter.getConverter(sourceUnit, targetUnit, ucpu);

            Converted converted = converter.convert(List.of(amount), sPrecision, tPrecision);

            assertEquals(
                    Joiners.COMMA_SP.join(Arrays.asList(test)), expected, converted.toString());
        }
    }

    public void testTargetPrecision() {
        String[][] testCases = {
            // lower	value	   upper	  fine	semifine coarse
            {"1.50876", "1.55448", "1.60020", "1.55", "1.6", "1.6"},
            {"1.60020", "1.64592", "1.69164", "1.65", "1.65", "1.6"},
            {"1.69164", "1.73736", "1.78308", "1.74", "1.7", "1.7"},
            // taken from yard ÷ 1143/1250 → meter (ie, 1 → 0.9144)
        };
        FullUnitConverter.Log log = new Log();
        int testCount = 0;
        for (String[] test : testCases) {
            testCount++;
            log.clear();
            Rational LB = Rational.of(test[0]);
            Rational value = Rational.of(test[1]);
            Rational UB = Rational.of(test[2]);
            String expected1 = test[3];
            String expected2 = test[4];
            String expected3 = test[5];

            RoundingResult actual1 =
                    value.computeSignificantDigits(LB, UB, TargetPrecision.fine, log);
            RoundingResult actual2 =
                    value.computeSignificantDigits(LB, UB, TargetPrecision.semifine, log);
            RoundingResult actual3 =
                    value.computeSignificantDigits(LB, UB, TargetPrecision.coarse, log);

            assertEquals(testCount + " " + TargetPrecision.fine, expected1, actual1.toRounded());
            assertEquals(
                    testCount + " " + TargetPrecision.semifine, expected2, actual2.toRounded());
            assertEquals(testCount + " " + TargetPrecision.coarse, expected3, actual3.toRounded());
            log.clear();
        }
    }

    public void testFindSigDigits() {
        String[][] testCases = {
            {"12344", "<", "12345", "≤", "12346", "12345"},
            {"121", "≤", "132", "≤", "143", "130"},
            {"99.9", "≤", "100.02", "≤", "100.1", "100"},
            {"0.121", "≤", "0.138", "≤", "0.143", "0.14"},
            {"123.4", "≤", "126.9", "≤", "127.8", "127"},
            {"120", "≤", "121", "≤", "143", "121"},
            {"121", "≤", "143", "≤", "144", "140"},
            {"121", "≤", "134", "≤", "135", "130"},
            {"125", "≤", "126", "≤", "143", "130"},
            {"129.9", "≤", "130.05", "≤", "130.1", "130"},
            {"0.0012", "≤", "0.0014", "≤", "0.0015", "0.0014"},
            {"8.5", "≤", "50", "≤", "143", "50"},
            {"8.5", "≤", "95", "≤", "143", "100"},
            {"0.08", "≤", "7.4", "≤", "12", "10"},
            {"95", "≤", "620", "≤", "1050", "1000"},
            {"101", "≤", "122", "≤", "125", "120"},
            {"131", "≤", "132", "≤", "143", "132"},
            {"121", "≤", "142", "≤", "143", "140"},
        };
        FullUnitConverter.Log log = new Log();
        int testCount = 0;

        boolean first = true;
        for (String[] test : testCases) {
            testCount++;
            log.clear();
            Rational LB = Rational.of(test[0]);
            boolean lbEx = test[1].equals("<");
            Rational value = Rational.of(test[2]);
            boolean gbEx = test[1].equals("<");
            Rational UB = Rational.of(test[4]);
            Rational expected = Rational.of(test[5]);
            Rational actual;
            try {
                RoundingResult ce =
                        value.computeSignificantDigits(
                                LB, lbEx, UB, gbEx, TargetPrecision.semifine, log);
                actual = ce.result();
            } catch (Exception e) {
                errln(e.getMessage());
                actual = Rational.NaN;
            }
            assertEquals(testCount + " " + Arrays.asList(test).toString(), expected, actual);
            if (SHOW_TABLE) {
                if (first) {
                    first = false;
                    System.out.println();
                }
                System.out.println(testCount + " " + log);
            }
        }
    }

    //    public void testTemperatureConversions() {
    //        Object[][] tests = {
    //            // value, sourceUnit, precisionType, sigDigits, targetUnit, expected
    //            {Rational.ZERO, "celsius", PrecisionType.significant, 1, "fahrenheit", "32 ⟨2⟩"},
    //            {
    //                Rational.NEGATIVE_ZERO,
    //                "celsius",
    //                PrecisionType.significant,
    //                1,
    //                "fahrenheit",
    //                "32 ⟨2⟩"
    //            },
    //            {Rational.of(32), "fahrenheit", PrecisionType.significant, 2, "celsius", "0 ⟨1⟩"},
    //            {Rational.of(100), "celsius", PrecisionType.significant, 3, "fahrenheit", "212
    // ⟨3⟩"},
    //            {Rational.of(212), "fahrenheit", PrecisionType.significant, 3, "celsius", "100
    // ⟨3⟩"},
    //            {Rational.of(-40), "fahrenheit", PrecisionType.significant, 2, "celsius", "-40
    // ⟨2⟩"},
    //            {Rational.of(-40), "celsius", PrecisionType.significant, 2, "fahrenheit", "-40
    // ⟨2⟩"},
    //            {Rational.of(-10), "celsius", PrecisionType.significant, 2, "fahrenheit", "14
    // ⟨2⟩"},
    //            {Rational.of(10), "fahrenheit", PrecisionType.significant, 2, "celsius", "-12
    // ⟨2⟩"},
    //            {Rational.ZERO, "celsius", PrecisionType.significant, 1, "kelvin", "273 ⟨3⟩"},
    //            {Rational.of(273), "kelvin", PrecisionType.significant, 3, "celsius", "0 ⟨1⟩"},
    //            {Rational.of(30), "fahrenheit", PrecisionType.significant, 1, "celsius", "0 ⟨1⟩"},
    //            {Rational.of(20), "fahrenheit", PrecisionType.significant, 1, "celsius", "-7
    // ⟨1⟩"},
    //            {Rational.of(40), "fahrenheit", PrecisionType.significant, 1, "celsius", "4 ⟨1⟩"},
    //            {Rational.of(0), "fahrenheit", PrecisionType.significant, 1, "rankine", "460
    // ⟨3⟩"},
    //            {Rational.of("0.0"), "celsius", PrecisionType.fraction, 1, "fahrenheit", "32
    // ⟨3⟩"},
    //            // Special non-finite values with offsets
    //            {Rational.NaN, "celsius", PrecisionType.significant, 2, "fahrenheit", "NaN ⟨1⟩"},
    //            {Rational.INFINITY, "celsius", PrecisionType.significant, 2, "fahrenheit", "∞
    // ⟨1⟩"},
    //            {
    //                Rational.NEGATIVE_INFINITY,
    //                "celsius",
    //                PrecisionType.significant,
    //                2,
    //                "fahrenheit",
    //                "-∞ ⟨1⟩"
    //            },
    //            // Compound temperature unit (no offset)
    //            {
    //                Rational.of(10),
    //                "celsius-per-hour",
    //                PrecisionType.significant,
    //                2,
    //                "fahrenheit-per-hour",
    //                "18 ⟨2⟩"
    //            },
    //        };
    //
    //        for (Object[] test : tests) {
    //            Rational amount = (Rational) test[0];
    //            String sourceUnit = (String) test[1];
    //            PrecisionType precisionType = (PrecisionType) test[2];
    //            int digits = (int) test[3];
    //            String targetUnit = (String) test[4];
    //            String expected = (String) test[5];
    //
    //            FullUnitConverter converter = FullUnitConverter.getConverter(sourceUnit,
    // targetUnit);
    //            Converted converted = converter.convert(List.of(amount), precisionType, digits,
    // digits);
    //            assertEquals(
    //                    Joiners.COMMA_SP.join(Arrays.asList(test)), expected,
    // converted.toString());
    //        }
    //
    //        // Negative-range uniqueness sweep for celsius <-> fahrenheit and celsius <-> kelvin
    //        String[] pairs = {
    //            "celsius",
    //            "fahrenheit",
    //            "fahrenheit",
    //            "celsius",
    //            "celsius",
    //            "kelvin",
    //            "kelvin",
    //            "celsius"
    //        };
    //        for (int p = 0; p < pairs.length; p += 2) {
    //            FullUnitConverter converter = FullUnitConverter.getConverter(pairs[p], pairs[p +
    // 1]);
    //            String last = null;
    //            for (int v = -40; v <= 40; ++v) {
    //                Converted result =
    //                        converter.convert(List.of(Rational.of(v)), PrecisionType.significant,
    // 2, 2);
    //                String formatted =
    //                        toString(
    //                                result.getResults(),
    //                                new MathContext(
    //                                        result.getFinalMaxSignificant(),
    // RoundingMode.HALF_EVEN));
    //                if (last != null) {
    //                    assertTrue(
    //                            pairs[p] + " " + v + " → " + pairs[p + 1] + " " + result,
    //                            !formatted.equals(last));
    //                }
    //                last = formatted;
    //            }
    //        }
    //
    //        // Verify unsupported mixed/reciprocal combinations with offsets fail clearly
    //        assertUnitException(
    //                "Mixed offset units",
    //                () -> FullUnitConverter.getConverter("celsius-and-kelvin", "kelvin"));
    //        assertUnitException(
    //                "Mixed target offset unit",
    //                () -> FullUnitConverter.getConverter("kelvin", "celsius-and-rankine"));
    //        assertUnitException(
    //                "Inverted offset unit",
    //                () -> FullUnitConverter.getConverter("celsius", "per-kelvin"));
    //
    //        // Private-use offset unit via UnitConverterPU
    //        UnitConverterPU offsetPu =
    //                new UnitConverterPU()
    //                        .addPrivateUnit("xxx-mytemp", "kelvin", Rational.ONE,
    // Rational.of(100));
    //        FullUnitConverter puConv = FullUnitConverter.getConverter("xxx-mytemp", "kelvin",
    // offsetPu);
    //        assertEquals(
    //                "private offset unit 0 → 100 K",
    //                "100 ⟨3⟩",
    //                puConv.convert(List.of(Rational.ZERO), PrecisionType.significant, 1,
    // 1).toString());
    //        assertEquals(
    //                "private offset unit -100 → 0 K",
    //                "0 ⟨1⟩",
    //                puConv.convert(List.of(Rational.of(-100)), PrecisionType.significant, 3, 3)
    //                        .toString());
    //
    //        // equals/hashCode distinguishes converters with different offsets
    //        FullUnitConverter cToK = FullUnitConverter.getConverter("celsius", "kelvin");
    //        FullUnitConverter kToC = FullUnitConverter.getConverter("kelvin", "celsius");
    //        assertNotEquals("celsius→kelvin vs kelvin→celsius", cToK, kToC);
    //        assertEquals("inverse converter", kToC, cToK.getInverseConverter());
    //    }
    //
    //    public void testNegativeMixedAndReciprocal() {
    //        FullUnitConverter ftToFtIn = FullUnitConverter.getConverter("foot", "foot-and-inch");
    //        assertEquals(
    //                "-3.5 ft → -3:6",
    //                "-3 : 6 ⟨2⟩",
    //                ftToFtIn.convert(List.of(Rational.of("-3.5")), PrecisionType.significant, 3,
    // 3)
    //                        .toString());
    //        assertEquals(
    //                "-0.5 ft → 0:-6",
    //                "0 : -6 ⟨2⟩",
    //                ftToFtIn.convert(List.of(Rational.of("-0.5")), PrecisionType.significant, 2,
    // 2)
    //                        .toString());
    //        assertEquals(
    //                "-3.0 ft → -3",
    //                "-3 ⟨3⟩",
    //                ftToFtIn.convert(List.of(Rational.of("-3.0")), PrecisionType.significant, 3,
    // 3)
    //                        .toString());
    //
    //        FullUnitConverter ydToYdFtIn =
    //                FullUnitConverter.getConverter("yard", "yard-and-foot-and-inch");
    //        assertEquals(
    //                "-1.25 yd → -1:0:9",
    //                "-1 : 0 : 9 ⟨2⟩",
    //                ydToYdFtIn
    //                        .convert(List.of(Rational.of("-1.25")), PrecisionType.significant, 4,
    // 4)
    //                        .toString());
    //
    //        // Negative reciprocal (bounds stay ordered: -1 <= -0.5 <= -1/3)
    //        FullUnitConverter inv = FullUnitConverter.getConverter("radian", "per-radian");
    //        assertEquals(
    //                "-2 radian → -0.5 per-radian",
    //                "-0.5 ⟨1⟩",
    //                inv.convert(List.of(Rational.of(-2)), PrecisionType.significant, 1,
    // 1).toString());
    //    }

    private void assertUnitException(String label, Runnable action) {
        try {
            action.run();
            errln(label + ": expected UnitException");
        } catch (FullUnitConverter.UnitException expected) {
            // ok
        }
    }
}
