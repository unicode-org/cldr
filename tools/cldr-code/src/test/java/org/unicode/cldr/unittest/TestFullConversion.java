package org.unicode.cldr.unittest;

import com.google.common.collect.Lists;
import com.ibm.icu.impl.Pair;
import com.ibm.icu.number.NumberFormatter;
import com.ibm.icu.util.OutputInt;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.unicode.cldr.icu.dev.test.TestFmwk;
import org.unicode.cldr.util.FullUnitConverter;
import org.unicode.cldr.util.FullUnitConverter.BoundedNumber;
import org.unicode.cldr.util.FullUnitConverter.BoundedNumber.PrecisionType;
import org.unicode.cldr.util.FullUnitConverter.Converted;
import org.unicode.cldr.util.FullUnitConverter.HackLocalizedNumberFormatter;
import org.unicode.cldr.util.FullUnitConverter.Sign;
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

    public void testARow() {
        System.out.println();
        String[][] tests = {
            // source value(s), unit, precision, exp. target value(s), expected error result?
            // precision is for the last listed value
            {"5:2.3", "rod-and-yard", "2", "foot-and-inch", "89:4.8"},
            {"0:2.3", "rod-and-yard", "2", "foot-and-inch", "6:10.8"},
            {"1", "furlong-per-fortnight", "2", "hour-per-mile", "2,688"},
            {"1", "foot-and-pound", "2", "yard", "Can’t convert from pound to foot"},
            {
                "1",
                "yard",
                "2",
                "foot-and-pound",
                "Mismatched baseUnitIds for yard&pound: meter≠kilogram"
            },
            {"2", "bar", "5", "pound-force-per-square-inch", "29.00755"},
            {"1", "radian", "2", "degree", "57.3"},
            //  {"0.3183098861837907", "pound-force-per-square-inch", "10", "bar"},
            //  {"10.185916357881302", "meter-per-second", "2", "minute-per-mile"},
        };

        for (String[] test : tests) {
            List<Rational> amountList = toListOfRationals(test[0]);
            String sourceUnit = test[1];
            int sigDigit = Integer.parseInt(test[2]);
            String targetUnit = test[3];
            String expected = test[4];

            StringBuilder sb = null;
            String actual = check(List.of(amountList), sourceUnit, sigDigit, targetUnit, sb);
            // actual is either an error message or the formatted target value
            assertEquals("Result", expected, actual);
        }
    }

    /** The format is 1:2:3 for a list of 3 numbers */
    private List<Rational> toListOfRationals(String valueString) {
        return Splitters.COLON.splitToList(valueString).stream().map(x -> Rational.of(x)).toList();
    }

    public void testOddities() {
        Object[][] tests = {
            {Rational.NaN, "radian", 2, "degree", "NaN⟨1⟩"},
            {Rational.ZERO, "radian", 2, "degree", "0⟨1⟩"},
            {Rational.NEGATIVE_ZERO, "radian", 2, "degree", "-0⟨1⟩"},
            {Rational.INFINITY, "radian", 2, "degree", "∞⟨1⟩"},
            {Rational.NEGATIVE_INFINITY, "radian", 2, "degree", "-∞⟨1⟩"},
            // inverting
            {Rational.NaN, "radian", 2, "per-radian", "NaN⟨1⟩"},
            {Rational.ZERO, "radian", 2, "per-radian", "∞⟨1⟩"},
            {Rational.NEGATIVE_ZERO, "radian", 2, "per-radian", "-∞⟨1⟩"},
            {Rational.INFINITY, "radian", 2, "per-radian", "0⟨1⟩"},
            {Rational.NEGATIVE_INFINITY, "radian", 2, "per-radian", "-0⟨1⟩"},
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
            {"Individual test cases"},
            // {"xxx-private", "5", "meter", null, "0.15876"},
            {"meter", "5", "foot", null, "2.1", "0.9"},
            {"Deliberate errors"},
            {
                "furlong",
                "1",
                "meter-and-fortnight",
                "Mismatched baseUnitIds for furlong&fortnight: meter≠second"
            },
            {"meter", "1", "foot-and-yard", "Bad mixed units: foot (381/1250) <= yard (1143/1250)"},
            {"meter", "1", "foot-and-foot", "Bad mixed units: foot (381/1250) <= foot (381/1250)"},
            {"Unmixed units"},
            {"pound-force-per-square-inch", "5", "bar"},
            {"meter", "5", "yard"},
            {"degree", "6", "radian"},
            {"Mixed units"},
            {"meter", "3", "yard-and-foot"},
            {"radian", "6", "degree-and-arc-minute-and-arc-second"},
            {"week", "5", "day-and-hour-and-minute"},
            {"kilometer", "6", "mile-and-rod-and-foot-and-inch"},
            {"Inverse units"},
            {"meter-per-second", "5", "minute-per-mile"},
            {"mile-per-gallon", "5", "liter-per-100-kilometer"},
            {"meter-per-second", "5", "minute-per-mile-and-second-per-mile"},
        };

        OutputInt line = new OutputInt(1);
        List<List<Rational>> defaultSamples2 = getDefaultSamples();
        Progress totalErrors = new Progress();

        for (String[] sample : samples) {
            String sourceUnit = sample[0];
            if (sample.length == 1) {
                if (SHOW_TABLE) {
                    System.out.println("*" + sourceUnit); // header
                }
                continue;
            }
            int topPrecision = Integer.parseInt(sample[1]);
            String targetUnit = sample[2];
            String expectedError = sample.length < 4 ? null : sample[3];
            List<List<Rational>> explicitSamples = new ArrayList<>();
            for (int i = 4; i < sample.length; ++i) {
                explicitSamples.add(List.of(Rational.of(sample[i])));
            }
            List<List<Rational>> defaultSamples =
                    explicitSamples.isEmpty() ? defaultSamples2 : explicitSamples;

            if (SHOW_TABLE) {
                System.out.println("Sample: " + Arrays.asList(sample));
            }

            check(defaultSamples, sourceUnit, topPrecision, targetUnit, null);
        }
        System.out.println("Errors: " + totalErrors.errors + "\tOK: " + totalErrors.ok);
    }

    private List<List<Rational>> getDefaultSamples() {
        List<List<Rational>> defaultSamples_ = new ArrayList<>();
        {
            int start = 0;
            int increment = 1;
            int limit = start + 32 * increment;
            Rational fuzzier = Rational.ONE.divide(Rational.of("3.14159265358979323846"));
            for (int sourceAmount = start; sourceAmount <= limit; sourceAmount += increment) {
                defaultSamples_.add(List.of(Rational.of(sourceAmount).multiply(fuzzier)));
            }
        }
        List<List<Rational>> defaultSamples = List.copyOf(defaultSamples_);
        return defaultSamples;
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

    public void testBoundedRational() {

        String[][] tests = {
            // value, precisionType, sig. Digits, lowerBound, value, upperBound
            {"1234.5", "significant", "5", "1234.45", "1234.5", "1234.55"},
            {"1234.5", "fraction", "1", "1234.45", "1234.5", "1234.55"},
            {"-1234.5", "significant", "5", "1234.45", "1234.5", "1234.55"},
            {"-1234.5", "fraction", "1", "1234.45", "1234.5", "1234.55"},
            {"10", "significant", "2", "10", "10", "10.5"},
            {"0", "fraction", "2", "-0.005", "0", "0.005"},
            {"0", "significant", "5", "-0.00005", "0", "0.00005"},
            {"0", "fraction", "1", "-0.05", "0", "0.05"},
            {"0", "fraction", "0", "-0.5", "0", "0.5"},
        };
        for (String[] test : tests) {
            Rational value = Rational.of(test[0]);
            PrecisionType type = PrecisionType.valueOf(test[1]);
            int digits = Integer.valueOf(test[2]);
            Rational expectedLower = Rational.of(test[3]);
            Rational expectedValue = Rational.of(test[4]);
            Rational expectedUpper = Rational.of(test[5]);

            String msg = Arrays.toString(test);

            BoundedNumber bd = BoundedNumber.from(value, type, digits, null);
            if (bd != null) {
                Sign expectedNeg = Sign.from(value.signum());
                assertEquals(msg + " negative", expectedNeg, bd.getNegative());
                assertEquals(msg + " lowerBound", expectedLower, bd.getLowerBound());
                assertEquals(msg + " value", expectedValue, bd.getValue());
                assertEquals(msg + " upperBound", expectedUpper, bd.getUpperBound());
            } else {
                assertTrue(
                        "Value is either 0 or not finite: " + value,
                        value.equals(Rational.ZERO) || !Double.isFinite(value.doubleValue()));
            }
        }
    }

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

    public void testRoundTrip() {
        String[][] tests = {
            // meters, feet
            {"meter", "foot"},
            {"foot", "meter"},
            {"megameter", "inch"},
            {"inch", "megameter"},
            {"meter-per-second", "minute-per-foot"},
            // TODO for mixed units, need to rework the test more.
            // {"meter", "foot-and-inch"},
            // {"rod-and-yard", "foot-and-inch"},
        };
        List<List<Rational>> singleSamples = getSampleNumbers();
        List<List<Rational>> dualSamples =
                singleSamples.stream()
                        .map(
                                x -> {
                                    Rational y = x.get(0);
                                    if (!y.isFinite()) {
                                        return x;
                                    }
                                    Rational z = y.floor();
                                    Rational w = y.subtract(z).multiply(Rational.TWO);
                                    return List.of(z, w);
                                })
                        .toList();

        StringBuilder sb =
                new StringBuilder(
                        "\nFD\tSValue\tSUnit\tTSD\tTValue\tTUnit\tLog details: SRC=source, FD= frac. dig. SD=sig dig. BN=value with bounds: ⟪value-sign, LB, value, UB⟫, diglp=digit 1 position, BΔ=value-bounds delta, LBΔ=value-LB value, RAW= bounded final value, TRG=target bounded value\n");
        for (String[] test : tests) {
            String sourceUnit = test[0];
            String targetUnit = test[1];
            List<List<Rational>> samples;
            if (sourceUnit.contains("-and-")) {
                samples = dualSamples;
            } else {
                samples = singleSamples;
            }
            check(samples, sourceUnit, 1, targetUnit, sb);
        }
        if (SHOW_TABLE) {
            System.out.println(sb);
        }
    }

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

        assertEquals(
                "Omitted vs Explicit trailing zero value",
                resultOmitted.getFinalValue(),
                resultExplicit.getFinalValue());
        assertEquals(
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
            {Rational.ZERO, "mile-per-gallon", "liter-per-100-kilometer", "∞⟨1⟩"},
            {Rational.NEGATIVE_ZERO, "mile-per-gallon", "liter-per-100-kilometer", "-∞⟨1⟩"},
            {Rational.INFINITY, "mile-per-gallon", "liter-per-100-kilometer", "0⟨1⟩"},
            {Rational.NEGATIVE_INFINITY, "mile-per-gallon", "liter-per-100-kilometer", "-0⟨1⟩"},
            {Rational.NaN, "mile-per-gallon", "liter-per-100-kilometer", "NaN⟨1⟩"},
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
}
