package org.unicode.cldr.unittest;

import com.google.common.collect.Lists;
import com.ibm.icu.impl.Pair;
import com.ibm.icu.number.NumberFormatter;
import com.ibm.icu.util.OutputInt;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.unicode.cldr.icu.dev.test.TestFmwk;
import org.unicode.cldr.util.FullUnitConverter;
import org.unicode.cldr.util.FullUnitConverter.BoundedNumber;
import org.unicode.cldr.util.FullUnitConverter.BoundedNumber.PrecisionType;
import org.unicode.cldr.util.FullUnitConverter.Converted;
import org.unicode.cldr.util.FullUnitConverter.HackLocalizedNumberFormatter;
import org.unicode.cldr.util.FullUnitConverter.Log;
import org.unicode.cldr.util.FullUnitConverter.UnitConverterPU;
import org.unicode.cldr.util.Joiners;
import org.unicode.cldr.util.Rational;
import org.unicode.cldr.util.Splitters;

public class TestFullConversion extends TestFmwk {

    public static void main(String[] args) {
        new TestFullConversion().run(args);
    }

    static final UnitConverterPU ucpu =
            new UnitConverterPU().addPrivateUnit("xxx-private", "meter", Rational.of("3/5"));

    private static final boolean SHOW_TABLE = System.getProperty("SHOW_TABLE") != null;

    //    public void testARow() {
    //        System.out.println();
    //        String[][] tests = {
    //            // source value(s), unit, precision, exp. target value(s), expected error result?
    //            // precision is for the last listed value
    //            {"5:2.3", "rod-and-yard", "2", "foot-and-inch", "89:4.8"},
    //            {"0:2.3", "rod-and-yard", "2", "foot-and-inch", "6:10.8"},
    //            {"1", "furlong-per-fortnight", "2", "hour-per-mile", "2,688"},
    //            {"1", "foot-and-pound", "2", "yard", "Can’t convert from pound to foot"},
    //            {
    //                "1",
    //                "yard",
    //                "2",
    //                "foot-and-pound",
    //                "Mismatched baseUnitIds for yard&pound: meter≠kilogram"
    //            },
    //            {"2", "bar", "5", "pound-force-per-square-inch", "29.00755"},
    //            {"1", "radian", "2", "degree", "57.3"},
    //            //  {"0.3183098861837907", "pound-force-per-square-inch", "10", "bar"},
    //            //  {"10.185916357881302", "meter-per-second", "2", "minute-per-mile"},
    //        };
    //
    //        for (String[] test : tests) {
    //            List<Rational> amountList = toListOfRationals(test[0]);
    //            String sourceUnit = test[1];
    //            int sigDigit = Integer.parseInt(test[2]);
    //            String targetUnit = test[3];
    //            String expected = test[4];
    //
    //            StringBuilder sb = null;
    //            String actual = check(List.of(amountList), sourceUnit, sigDigit, targetUnit, sb);
    //            // actual is either an error message or the formatted target value
    //            assertEquals("Result", expected, actual);
    //        }
    //    }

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

        Locale locale = Locale.ENGLISH;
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
            OutputInt line = new OutputInt();

            HackLocalizedNumberFormatter hackLnf =
                    new HackLocalizedNumberFormatter(
                            NumberFormatter.with().locale(locale),
                            locale,
                            PrecisionType.significant,
                            sigDigit,
                            sigDigit);

            Converted converted = converter.convert(List.of(amount), hackLnf);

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
            {"Mixed units"},
            {"meter", "yard-and-foot"},
            {"radian", "degree-and-arc-minute-and-arc-second"},
            {"week", "day-and-hour-and-minute"},
            {"kilometer", "mile-and-rod-and-foot-and-inch"},
            {"Inverse units"},
            {"meter-per-second", "minute-per-mile"},
            {"mile-per-gallon", "liter-per-100-kilometer"},
            {"Mixed Inverse units"},
            {"meter-per-second", "minute-per-mile-and-second-per-mile"},
        };

        OutputInt line = new OutputInt(1);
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

        Rational prefix = sourceUnit.contains("-and-") ? Rational.TWO : null;

        String lastValue = null;
        for (List<Rational> s : defaultSamples) {
            if (prefix != null) {
                List<Rational> newList = Lists.newArrayList(prefix);
                newList.addAll(s);
                s = newList;
            }
            String formattedSourceValue = toString(s, STD);
            Converted result =
                    converter.convert(s, PrecisionType.significant, precision, precision);
            int targetPrecision = result.getFinalMaxSignificant();
            List<Rational> convertedValue = result.getResults();
            String formattedTargetValue =
                    toString(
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
        HackLocalizedNumberFormatter hackLnf =
                new HackLocalizedNumberFormatter(
                        NumberFormatter.with().locale(Locale.ENGLISH),
                        Locale.ENGLISH,
                        PrecisionType.significant,
                        5,
                        5);

        for (int sig = 1; sig <= 15; ++sig) {
            hackLnf = hackLnf.precision(sig, sig);
            String lnfFormatted = hackLnf.formatToString(source);
            Rational rounded = source.roundToSignificant(sig);
            String roundedValue = rounded.toString();
            if (SHOW_TABLE) {
                System.out.println(Joiners.COMMA_SP.join(sig, lnfFormatted, roundedValue));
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
        HackLocalizedNumberFormatter hackLnf =
                new HackLocalizedNumberFormatter(
                        NumberFormatter.with().locale(Locale.ENGLISH),
                        Locale.ENGLISH,
                        PrecisionType.significant,
                        1,
                        1);

        System.out.println(
                "\nMeters\tSD\tS-Feet\tSD\t≠?\tM-Feet\tSD\tLog details: ⟪value sign, LB, value, UB⟫, diglp=digit 1 position, SD=sig dig.");
        for (String[] test : tests) {
            String metersString = test[0];
            Rational metersValue = Rational.of(metersString);
            String feetString = test[1];
            Rational feetValue = Rational.of(feetString);
            int meterSig = sigDigitsFromString(metersString);
            int footSig = sigDigitsFromString(feetString);
            Converted converted =
                    converter.convert(
                            List.of(metersValue),
                            BoundedNumber.PrecisionType.significant,
                            meterSig,
                            meterSig);
            hackLnf.precision(
                    converted.getFinalMinSignificant(), converted.getFinalMinSignificant());
            String feetString2 = converter.formattedNumbers(converted, hackLnf).getFirst();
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

    private String check(
            List<List<Rational>> amountList,
            String sourceUnit,
            int fractionDigits,
            String targetUnit,
            StringBuilder log) {
        FullUnitConverter converter;
        FullUnitConverter converterBack;
        try {
            converter = FullUnitConverter.getConverter(sourceUnit, targetUnit, ucpu);
            converterBack = FullUnitConverter.getConverter(targetUnit, sourceUnit, ucpu);
        } catch (Exception e) {
            return e.getMessage();
        }

        String result = null;
        for (List<Rational> sourceValue : amountList) {
            if (sourceValue.getLast().isInteger()) {
                result =
                        check(
                                sourceValue,
                                sourceUnit,
                                0,
                                targetUnit,
                                converter,
                                converterBack,
                                log);
            }
            result =
                    check(
                            sourceValue,
                            sourceUnit,
                            fractionDigits,
                            targetUnit,
                            converter,
                            converterBack,
                            log);
        }
        return result; // is the last result
    }

    private String check(
            List<Rational> sourceValue,
            String sourceUnit,
            int sourceSD,
            String targetUnit,
            FullUnitConverter converter,
            FullUnitConverter converterBack,
            StringBuilder sb) {
        Converted converted =
                converter.convert(
                        sourceValue, BoundedNumber.PrecisionType.fraction, sourceSD, sourceSD);
        //        Rational targetValue = converted.getFinalValue();
        int targetSD = converted.getFinalMaxSignificant();
        //        Rational targetRounded = targetValue.roundToSignificant(targetSD);
        List<Rational> targetValue = converted.getResults();
        Converted convertedBack =
                converterBack.convert(
                        targetValue, BoundedNumber.PrecisionType.significant, targetSD, targetSD);

        List<Rational> sourceBackValue = convertedBack.getResults();

        HackLocalizedNumberFormatter hackLnfS =
                new HackLocalizedNumberFormatter(
                        NumberFormatter.with().locale(Locale.ENGLISH),
                        Locale.ENGLISH,
                        PrecisionType.fraction,
                        sourceSD,
                        sourceSD);
        HackLocalizedNumberFormatter hackLnfT =
                new HackLocalizedNumberFormatter(
                        NumberFormatter.with().locale(Locale.ENGLISH),
                        Locale.ENGLISH,
                        PrecisionType.significant,
                        targetSD,
                        targetSD);
        String sourceValueString = hackLnfS.formatToString(sourceValue);
        String targetValueString = hackLnfT.formatToString(targetValue);
        String sourceBackValueString = hackLnfS.formatToString(sourceBackValue);

        if (SHOW_TABLE && sb != null) {
            sb.append(
                    Joiners.TAB.join(
                                    sourceSD,
                                    sourceValueString,
                                    sourceUnit,
                                    targetSD,
                                    targetValueString,
                                    targetUnit,
                                    converted.logToStringWith(" "))
                            + "\n");
        }
        if (!assertEquals(
                Joiners.ES.join(
                        converter,
                        "\n⟨",
                        sourceSD,
                        "⟩ ",
                        sourceValueString,
                        " ",
                        sourceUnit,
                        " → ",
                        "⟨",
                        sourceSD,
                        "⟩ ",
                        targetValueString,
                        " ",
                        targetUnit,
                        " → ",
                        sourceUnit),
                sourceValueString,
                sourceBackValueString)) {
            System.out.println(
                    converted.logToStringWith("\n")
                            + (converterBack == null
                                    ? ""
                                    : "\n*BACK*\n" + convertedBack.logToStringWith("\n")));
        }
        return targetValueString;
    }

    private List<List<Rational>> getSampleNumbers() {
        List<List<Rational>> result = Lists.newArrayList();
        result.add(List.of(Rational.NEGATIVE_INFINITY));
        for (int i = -99; i <= 99; ++i) {
            result.add(List.of(Rational.of(i, 10)));
        }
        result.add(List.of(Rational.INFINITY));
        return result;
    }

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
        HackLocalizedNumberFormatter hackLnf =
                new HackLocalizedNumberFormatter(
                        NumberFormatter.with().locale(Locale.ENGLISH),
                        Locale.ENGLISH,
                        PrecisionType.significant,
                        3,
                        3);

        // [1 foot] (trailing 0 inch omitted) vs [1 foot, 0 inch]
        Converted resultOmitted = converter.convert(List.of(Rational.ONE), hackLnf);
        Converted resultExplicit = converter.convert(List.of(Rational.ONE, Rational.ZERO), hackLnf);

        assertNotEquals(
                "Omitted vs Explicit trailing zero value",
                resultOmitted.getFinalValue(),
                resultExplicit.getFinalValue());
        assertNotEquals(
                "Omitted vs Explicit formatted string",
                converter.formattedNumbers(resultOmitted, hackLnf),
                converter.formattedNumbers(resultExplicit, hackLnf));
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

        Locale locale = Locale.ENGLISH;
        for (Object[] test : tests) {
            Rational amount = (Rational) test[0];
            String sourceUnit = (String) test[1];
            String targetUnit = (String) test[2];
            String expected = (String) test[3];

            FullUnitConverter converter =
                    FullUnitConverter.getConverter(sourceUnit, targetUnit, ucpu);
            HackLocalizedNumberFormatter hackLnf =
                    new HackLocalizedNumberFormatter(
                            NumberFormatter.with().locale(locale),
                            locale,
                            PrecisionType.significant,
                            1,
                            1);

            Converted converted = converter.convert(List.of(amount), hackLnf);
            assertEquals(
                    Joiners.COMMA_SP.join(Arrays.asList(test)), expected, converted.toString());
        }
    }

    public void testFindSigDigits() {
        String[][] testCases = {
            {"12345", "<", "12345", "≤", "12346", "12346"},
            {"121", "≤", "138", "≤", "143", "140"},
            {"121", "≤", "132", "≤", "143", "130"},
            {"99.9", "≤", "100.02", "≤", "100.1", "100"},
            {"0.121", "≤", "0.138", "≤", "0.143", "0.14"},
            {"123.4", "≤", "126.9", "≤", "127.8", "127"},
            {"121", "≤", "121", "≤", "143", "130"},
            {"121", "≤", "143", "≤", "143", "140"},
            {"121", "≤", "134", "≤", "135", "130"},
            {"125", "≤", "126", "≤", "143", "130"},
            {"129.9", "≤", "130.05", "≤", "130.1", "130"},
            {"10", "≤", "500", "≤", "1000", "1000"},
            {"0.0012", "≤", "0.0014", "≤", "0.0015", "0.0014"},
            {"131", "≤", "131", "≤", "143", "140"},
            {"8.5", "≤", "50", "≤", "143", "100"},
            {"8.5", "≤", "95", "≤", "143", "100"},
            {"0.08", "≤", "7.4", "≤", "12", "10"},
            {"95", "≤", "620", "≤", "1050", "1000"},
            {"126", "≤", "126", "≤", "143", "130"},
            {"121", "≤", "122", "≤", "143", "130"},
            {"131", "≤", "132", "≤", "143", "140"},
            {"121", "≤", "142", "≤", "143", "140"},
            {"121", "≤", "135", "≤", "135", "130"}
        };
        FullUnitConverter.Log log = new Log();
        boolean first = true;
        for (String[] test : testCases) {
            Rational LB = Rational.of(test[0]);
            boolean lbEx = test[1].equals("<");
            Rational value = Rational.of(test[2]);
            boolean gbEx = test[1].equals("<");
            Rational UB = Rational.of(test[4]);
            Rational expected = Rational.of(test[5]);
            Rational actual = FullUnitConverter.fewestSigDigs(LB, lbEx, value, gbEx, UB, log);
            assertEquals(Arrays.asList(test).toString(), expected, actual);
            if (SHOW_TABLE) {
                if (first) {
                    first = false;
                    System.out.println();
                }
                System.out.println(log);
                log.clear();
            }
        }
    }

    /** The format is 1:2:3 for a list of 3 numbers */
    private List<Rational> toListOfRationals(String valueString) {
        return Splitters.COLON.splitToList(valueString).stream().map(x -> Rational.of(x)).toList();
    }

    String toString(List<Rational> rationals, MathContext mathContext) {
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
