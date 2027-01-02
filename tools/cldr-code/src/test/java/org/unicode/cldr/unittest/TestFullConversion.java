package org.unicode.cldr.unittest;

import com.google.common.base.Splitter;
import com.google.common.collect.Iterables;
import com.google.common.collect.Lists;
import com.google.common.collect.Maps;
import com.ibm.icu.impl.Pair;
import com.ibm.icu.text.CaseMap;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.unicode.cldr.icu.dev.test.TestFmwk;
import org.unicode.cldr.util.Counter;
import org.unicode.cldr.util.FullUnitConverter;
import org.unicode.cldr.util.FullUnitConverter.BoundedNumber;
import org.unicode.cldr.util.FullUnitConverter.Converted;
import org.unicode.cldr.util.FullUnitConverter.Log;
import org.unicode.cldr.util.FullUnitConverter.SourcePrecision;
import org.unicode.cldr.util.FullUnitConverter.SourcePrecision.Type;
import org.unicode.cldr.util.FullUnitConverter.UnitConverterPU;
import org.unicode.cldr.util.Joiners;
import org.unicode.cldr.util.Rational;
import org.unicode.cldr.util.Rational.FormatStyle;
import org.unicode.cldr.util.Rational.RoundingResult;
import org.unicode.cldr.util.Rational.TargetPrecision;

public class TestFullConversion extends TestFmwk {

    private static final boolean TEST_SPECIALS = false;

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
                                Rational.TargetPrecision.alwaysFine);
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
                            Rational.TargetPrecision.alwaysFine);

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
            {"quart", "pint"},
            {"yard", "foot"},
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

        List<List<Rational>> samplesToConvert = getDefaultSamples(-10, 1, 100, Rational.TENTH);
        if (TEST_SPECIALS) {
            List<List<Rational>> debuggingList =
                    List.of(List.of(Rational.of(11, 10)), List.of(Rational.of(12, 10)));
            samplesToConvert =
                    Lists.newArrayList(Iterables.concat(debuggingList, samplesToConvert));
        }
        Progress totalErrors = new Progress();
        List<String> table = new ArrayList<>();
        Counter<TargetPrecision> totalFailures = new Counter<>();

        for (String[] sample : samples) {
            String sourceUnit = sample[0];
            if (sample.length == 1) { // grouping
                table.add("");
                table.add(sourceUnit); // really a comment
                continue;
            }
            String targetUnit = sample[1];
            // Check uniqueness
            FullUnitConverter converter = FullUnitConverter.getConverter(sourceUnit, targetUnit);
            check(sourceUnit, targetUnit, 2, samplesToConvert, converter, table, totalFailures);
        }
        if (SHOW_TABLE) {
            table.add("");
            String failureString =
                    "Total Fails\t\t\t\t"
                            // + "\t\t\t"
                            + TargetPrecision.TO_SHOW.stream()
                                    .map(y -> String.valueOf(totalFailures.getCount(y)))
                                    .collect(Collectors.joining("\t"));
            table.add(failureString);

            table.stream().forEach(System.out::println);
        }
        logln("Errors: " + totalErrors.errors + "\tOK: " + totalErrors.ok);
    }

    static final CaseMap.Title TITLE = CaseMap.toTitle().noLowercase().wholeString();

    static final String HEADER =
            "S. SD\tSource\tRaw\tΔ\t"
                    + TargetPrecision.TO_SHOW.stream()
                            .map(
                                    (Function<Object, String>)
                                            x -> TITLE.apply(Locale.ENGLISH, null, x.toString()))
                            .collect(Collectors.joining("\t"))
                    + "\tMF→\tBH→\tMC→";

    record CheckData(
            Counter<TargetPrecision> failures,
            Map<TargetPrecision, String> lastValues,
            Map<TargetPrecision, TableInfo> tableInfo) {
        public CheckData() {
            this(
                    new Counter<>(),
                    Maps.newEnumMap(TargetPrecision.class),
                    Maps.newEnumMap(TargetPrecision.class));
        }
    }

    private void check(
            String sourceUnit,
            String targetUnit,
            int precision,
            List<List<Rational>> samplesToConvert,
            FullUnitConverter converter,
            List<String> table,
            Counter<TargetPrecision> totalFailures) {
        MathContext STD = new MathContext(precision, RoundingMode.HALF_EVEN);
        if (SHOW_TABLE) {
            table.add("");
            table.add(converter.toString());
            table.add(HEADER);
        }

        int andCount = Iterables.size(Splitter.on("-and-").split(sourceUnit)) - 1;

        List<Rational> prefix = Collections.nCopies(andCount, Rational.TWO);
        CheckData checkData = new CheckData();

        SourcePrecision sourcePrecision =
                new SourcePrecision(Type.significant, precision, precision);

        for (List<Rational> s : samplesToConvert) {
            if (!prefix.isEmpty()) {
                List<Rational> newList = Lists.newArrayList(prefix);
                newList.addAll(s);
                s = newList;
            }

            String formattedSourceValue = Rational.toString(s, STD);
            TargetPrecision toTest = TargetPrecision.fineAsNeeded;
            convertAndTest(sourcePrecision, toTest, s, converter, checkData);
            TableInfo toTestInfo = checkData.tableInfo.get(toTest);

            if (toTestInfo.failure) {
                errln(
                        sourceUnit
                                + " "
                                + formattedSourceValue
                                + " <"
                                + precision
                                + "> → "
                                + targetUnit
                                + " "
                                + toTestInfo.converted);
            }
            if (SHOW_TABLE) {
                for (TargetPrecision option : TargetPrecision.TO_SHOW) {
                    if (option == toTest) {
                        continue;
                    }
                    convertAndTest(sourcePrecision, option, s, converter, checkData);
                }

                BoundedNumber bounded = toTestInfo.converted.getFinalBoundedNumber();
                String targetValueString = bounded.getValue().toString(FormatStyle.decimalApprox);
                String targetDeltaString = bounded.getDelta().toString(FormatStyle.decimalApprox);

                String allValuesString =
                        checkData.lastValues.values().stream().collect(Collectors.joining("\t"));
                String allRedirectsString =
                        checkData.tableInfo.entrySet().stream()
                                .filter(x -> TargetPrecision.REDIRECTING.contains(x.getKey()))
                                .map(
                                        x -> {
                                            Object item =
                                                    x.getValue().converted.getLog().get("MTP");
                                            return item == null
                                                    ? ""
                                                    : ((TargetPrecision) item).abbr;
                                        })
                                .collect(Collectors.joining("\t"));
                table.add(
                        Joiners.TAB.join(
                                precision,
                                formattedSourceValue,
                                targetValueString,
                                targetDeltaString,
                                allValuesString,
                                allRedirectsString));
            }
        }
        for (TargetPrecision key : checkData.failures.keySet()) {
            totalFailures.add(key, checkData.failures.getCount(key));
        }
        if (SHOW_TABLE) {
            table.add(converter.toString());
            table.add(HEADER);
            String failureString =
                    "Fails\t\t\t\t"
                            // + "\t\t\t"
                            + TargetPrecision.TO_SHOW.stream()
                                    .map(x -> String.valueOf(checkData.failures.getCount(x)))
                                    .collect(Collectors.joining("\t"));
            table.add(failureString);
        }
    }

    private record TableInfo(Converted converted, Boolean failure) {}

    private void convertAndTest(
            SourcePrecision sourcePrecision,
            TargetPrecision targetPrecision,
            List<Rational> values,
            FullUnitConverter converter,
            CheckData checkData) {
        Converted result = converter.convert(values, sourcePrecision, targetPrecision);
        String formattedValue = result.getFormattedValue();
        // Fail if the lastValue is the same as the current
        boolean failure1 =
                checkData.lastValues.get(targetPrecision) != null
                        && checkData.lastValues.get(targetPrecision).equals(formattedValue);
        if (failure1) {
            checkData.failures.add(targetPrecision, 1);
        }
        checkData.lastValues.put(targetPrecision, formattedValue);
        TableInfo tableInfo = new TableInfo(result, failure1);
        checkData.tableInfo.put(targetPrecision, tableInfo);
    }

    private List<List<Rational>> getDefaultSamples(
            int start, int increment, int limit, Rational factor) {
        Set<List<Rational>> defaultSamples_ = new LinkedHashSet<>();
        defaultSamples_.add(List.of(Rational.NEGATIVE_INFINITY));

        for (int sourceAmount = start; sourceAmount < limit; sourceAmount += increment) {
            //            if (sourceAmount == 0) { // add first
            //                defaultSamples_.add(List.of(Rational.NEGATIVE_ZERO));
            //            }

            defaultSamples_.add(List.of(factor.multiply(Rational.of(sourceAmount))));
            if (sourceAmount == 0) { // add first
                defaultSamples_.add(List.of(Rational.of(0.0010)));
                defaultSamples_.add(List.of(Rational.of(0.0011)));
                defaultSamples_.add(List.of(Rational.of(0.0012)));
                defaultSamples_.add(List.of(Rational.of(0.0097)));
                defaultSamples_.add(List.of(Rational.of(0.0098)));
                defaultSamples_.add(List.of(Rational.of(0.0098)));
            }
        }
        defaultSamples_.add(List.of(Rational.of(1000)));
        defaultSamples_.add(List.of(Rational.of(1100)));
        defaultSamples_.add(List.of(Rational.of(1200)));
        defaultSamples_.add(List.of(Rational.of(9700)));
        defaultSamples_.add(List.of(Rational.of(9800)));
        defaultSamples_.add(List.of(Rational.of(9800)));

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
        Rational.TargetPrecision tPrecision = Rational.TargetPrecision.alwaysFine;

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
        Rational.TargetPrecision tPrecision = Rational.TargetPrecision.alwaysFine;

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
                    value.computeSignificantDigits(LB, UB, TargetPrecision.alwaysFine, log);
            RoundingResult actual2 =
                    value.computeSignificantDigits(LB, UB, TargetPrecision.fineAsNeeded, log);
            RoundingResult actual3 =
                    value.computeSignificantDigits(LB, UB, TargetPrecision.coarse, log);

            assertEquals(
                    testCount + " " + TargetPrecision.alwaysFine, expected1, actual1.toRounded());
            assertEquals(
                    testCount + " " + TargetPrecision.fineAsNeeded, expected2, actual2.toRounded());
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
                                LB, lbEx, UB, gbEx, TargetPrecision.fineAsNeeded, log);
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
}
