# **Rounding Unit Conversions**

Ticket: [https\://unicode-org.atlassian.net/browse/CLDR-19882](https://unicode-org.atlassian.net/browse/CLDR-19882) 

Draft PR: [https\://github.com/unicode-org/cldr/pull/6257](https://github.com/unicode-org/cldr/pull/6257)

Shane's Interactive Vibe-Coded Visualizer Tool: [https\://gistpreview.github.io/?b659eeca1897795c549343d0eb6d609d](https://gistpreview.github.io/?b659eeca1897795c549343d0eb6d609d)

Draft Examples: [Rounding](https://docs.google.com/spreadsheets/d/1KrR3cs8Muc8csM4M-gboGiAGzqATsOAc0vce_xDzrPU/edit?gid=1972144149#gid=1972144149)

Older Material: [OLD Rounding Unit Conversions](https://docs.google.com/document/d/1YIzDMDyhPuBGsqMXbbhoMEK4nYAYEISO76gTWm72GKg/edit?tab=t.0)

# **Introduction** {#introduction}

Provide a mechanism in the CLDR specification that allows implementations to maintain precision across implementations. 

We need to handle the carry-over from the precision in the source value (supplied by the developer) to the precision in the target value (which may have a different unit, depending on the locale and user preferences). The following presents a draft recommended mechanism for rounding units that we could add to the specification, emphasizing that conformant applications may support a lesser degree of accuracy in favor of better performance or code simplicity. 

In the header there are links to experimental code PR investigating the issue, and a spreadsheet with a snapshot of results. 

---

**Contents**

[Introduction](#introduction)

[Draft text for the CLDR Spec](#draft-text-for-the-cldr-spec)

[Precision in Unit Conversion](#precision-in-unit-conversion)

[Notation](#notation)

[Overview](#overview)

[Raw Conversion](#raw-conversion)

[Notes](#notes)

[Bounds Conversion](#bounds-conversion)

[Notes](#notes-1)

[Special Values](#special-values)

[Target Precision Variants](#target-precision-styles)

---

# **Draft text for the CLDR Spec** {#draft-text-for-the-cldr-spec}

---

# **Precision in Unit Conversion**  {#precision-in-unit-conversion}

In UIs and messages, developers need values to be automatically presented in units that make sense for a given locale. In such cases, unit amounts that the developer supplies need to be converted to local units: bar → psi, or kPa → bar, and so on. This requires not only conversion but a specification of precision. When the developer supplies a value of when the developer supplied *2.1 bar* for tire pressure, nobody wants to read that their recommended minimum tire pressure is *30.45792492334393518239061586975074 psi.* On the other hand, converting 9 degrees (with 0 fractional digits of precision) to 0 radians (also 0 fractional digits) is also bad. Even using 1 significant digit is insufficient:  the radians should have at least 2 significant digits  to be within the 9±0.5 degrees indicated by the source.

The goal is to represent precision that reflects the precision of the source in terms of uniqueness. That is, 

Consider the *formatted* forms of two different source unit values X and Y. These are converted to the *formatted* forms in the target units P and Q, respectively. The uniqueness criterion is that 

* **if X≠Y then P≠Q.**

For example, if X and Y are “4.2” and “4.3” feet, then it would break uniqueness to have P and Q to both be “1.3” meters — to satisfy uniqueness they would need to be “1.31” and “1.34”. For comparison, here are the raw conversion values (to 6 significant digits) for both:

* 4.2±0.05 →	1.28016±0.01524  
* 4.3±0.05 →	1.31064±0.01524

There are circumstances where the uniqueness criterion doesn’t need to be maintained, so CLDR provides options for unit conversion with precision.

The mechanism for converting units can also be used for formatting a mixed unit value given the highest subunit value. For examples, see [Target Precision Styles](#target-precision-styles). 

## **Notation** {#notation}

* **SD** — significant digits  
* **subunit** — a component of a mixed unit.   
  * For example, `yard-and-foot-and-inch` has 3 subunits: `yard`, `foot`, and `inch`. The subunits can be compounds, such as `minute-per-mile-and-second-per-mile`. \[ED NOTE: Here’s an example: “In coverage of the 2026 BMW Dallas Marathon on [CBS News Texas](https://www.google.com/goto?url=CAEStwEBxCJF1_cTVNPHscmbw-H-10m3x1Egsz0N5drnSK0YBKqQqJsOHvtW0lzo8RckAn9jbpB_9OZ-Cer4xDNOk9u-_Bo0uzkTUltR1GOUR8FOun7KTRYqDLs3eEAclkGKjssw_ryxnbXj5t2z9iZgxMungyeqlCCYd1m0DC3R1zN1kSVEq5iCjrk6fdvfcrhekFeRuI3RGY7sY1-tsWdDxdobhKLBMSNEp2Lzoy0IQEZK063dvC72RqU), the men's 50K winner's pace is reported as **"6 minutes and 31 seconds per mile"**.” which would be 6:31 `minute-per-mile-and-second-per-mile`.\]  
* **mixed number** (aka *mixed radix number*) for use with mixed units, with colons separating multiple *subvalues*.   
  * A single value is just a special case of a mixed radix number, with one value.   
  * For example: 13:2:15.2 when applied to the unit `yard-and-foot-and-inch` means 13 yards 2 feet 15.2 inches (= \~14.09 yards (exactly 14 4/45 yards).   
  * There must be at most one minus sign, and only on the first (highest) value. Thus negative (3 foot 6 inch) is represented as \-3:6 `foot-and-inch`.  
  * When a mixed number and its mixed unit is formatted, the result may omit subunits where their corresponding numbers are 0\. For example, 7;0 `foot-and-inch` → “7 feet”; 0;3.2 `foot-and-inch` → “3.2 inches”; 7;0;3.2 `yard-and-foot-and-inch` → “7 yards 3.2 inches”  
* **normalized mixed number** — for a given mixed unit, a mixed number where no value exceeds an amount that would carry over to the next higher unit, all values but the last are integers, and all values have the same sign.   
  * For example 1.5;-34.5 `foot-and-inch` (“1.5 feet \-34.5 inches”) normalizes to \-1; 4.5 `foot-and-inch` (“-1 feet 4.5 inches”).  
  * Implementations can restrict input to being normalized — or at least not allowing mixed signs. The output should always be normalized.  
* **magnitude of** X — largest integer exponent *n* such that 10n\|X\|.  
  * This is equivalent to ⌊log₁₀\|X\|⌋, and differs somewhat from the order of magnitude used in physics.  
* **bounded value** — A value with its bounds may represented with the notation ⟪sign lower-bound relation2 value relation2 upper-bound⟫, where each relation could be \< or ≤.   
  * For example, ⟪- 8.15 ≤ 8.2 ≤ 8.25⟫

# **Overview** {#overview}

The raw conversion is fairly straightforward. It is stated in terms of mixed units; the algorithm also works when there is an unmixed unit — that is simply a single subunit. One example is converting 13:2:15.2 `yard-and-foot-and-inch` to `fathom-and-point` (an artificial example for illustration). The Bounds conversion builds on that to supply precision according to the desired option: *approximate* or *unique* (the default).

The data type of the values may vary by implementation: for example, they could be floats (IEEE binary32), doubles (IEEE binary64), larger IEEE formats, BigDecimals or BigRationals (in order of increasing precision); operations with lower-precision datatypes may sometimes produce different results in edge cases.

## **Raw Conversion** {#raw-conversion}

Given a converter between a source unit and a target unit, this takes a source value and results in a target value. Where one of the units is a mixed unit, the corresponding value can be a mixed number. The input source value might not be normalized, and may omit *trailing* zero subvalues; the target value will always be normalized, and will omit trailing zero subvalues (except for the first).

1. **Initial Processing.**  
   1. Handle the [Special Values](#special-values) of ∞, \-∞, NaN, 0, and \-0 directly (for details, see below).   
   2. Check that the units are well-formed and convertible; return an error otherwise.  
2. **Consolidate Source Subunits.** Convert each subunit in the mixed unit source to the highest subunit  
   1. Do this in a loop, converting each smaller subunit to the highest subunit by multiplying the smallest value by a conversion factor (smallest subunit to highest), then adding to the highest unit’s value.  
      * Thus for 2 feet 15.2 inches in feet, take 15.2 inches × 1/12 \+ 2, getting \~3.27 feet (= 3 4/15)  
      * The end result for 13:2:15.2 `yard-and-foot-and-inch` is \~14.09 yards (= 14 4/45)  
3. **Convert Source to Target.** Convert the resulting value (now in highest source subunit) in the source to the highest subunit in the target. If they are the same, skip this step and go to \#4.  
   1. In the simple case, this is a multiplication  
      * Thus for 14 4/45 `yard`, the factor is ½, and the result is \~7.04 `fathom` (= 7 2/45)  
   2. If the conversion is to a reciprocal (such as `yard` to `per-fathom`), then the resulting value is first inverted, then multiplied.  
      * Thus  14 4/45 → \~0.142 `yard` (= 45/317).  
   3. If the conversion uses other special handling, such as offsets (such as `fahrenheit` → `celsius`) or tables (`beaufort`), that is applied here as well.  
4. **Convert Fractional Parts.** Convert the fractional part of the highest target subunit (when not zero) to successively smaller subunits.  
   1. If the value is for the smallest subunit that is being processed, or the value is an integer, then add the value to the result and terminate.  
   2. Otherwise, add the floor of the value to the result, then subtract the floor and convert to the smaller subunit.  
      * Thus 7 2/45 `fathom` gets a floor of 7, with the remainder of 2/45. Multiplying the remainder by  5184 to get points, that results in 230.4 points.  
      * This results in 14:230.4 `fathom-and-point`.  
5. **Result.** The result is a mixed radix number, where all but the last subvalue are integers.

### **Notes** {#notes}

1. **Conversion Factors.** The conversion factor between two unmixed units is obtained by getting the conversion information CS from the source unit to its base unit, and conversion information CT from the target unit to its base unit. The resulting information for source → target is basically CS/CT (subject for certain units to additional changes, such as offsets).  
   1. If unit objects are used, the conversion information for converting to base units can be cached in the unit object, avoiding some calculations.  
2. **Optimizations.** The conversion algorithms can be optimized in various ways. For example:  
   1. A Converter object can be cached, where that object contains all the computed factors.   
   2. The Consolidate Source Subunits can be done by converting each subunit directly to the highest subunit, then adding to that value. In simple cases, they can be converted directly to the highest target subunit.  
   3. Conversions that are most frequently used are unmixed units with no inversion, so providing a fast-path for those can be useful. 

## **Bounds Conversion** {#bounds-conversion}

The following modifies the Raw Conversion to use upper and lower bounds for determining rounding for the result that conforms to either *uniqueness* or *approximate* options. The algorithm is augmented in the following way to account for display precision (fraction or significant).

1. **Bounded Number.** Create a “boundedNumber” using the maximum precision (fraction or significant) to get an inclusive upper and lower bound, and separating off the sign of the value.  
   * 3.1415… to 3 significant digits → 3.1415… ± 0.005 → ⟪+ 3.1365… ≤ 3.1415… ≤ 3.1465…⟫  
   * 3.1415… to 2 fractional digits → 3.1415… to 3 significant digits → *same as above*  
2. **Apply Raw Conversion.** Use the algorithm above, but apply it to the boundedNumber.  
   * multiplication and addition are applied to each of the three: lower-bound, value, upper-bound  
   * for subtracting offsets (between the highest source and target), also apply to each of the three: lower-bound, value, upper-bound   
   * for converting fractional parts, the floor and subtraction is only applied to the value, not to the bounds.  
     1. So with each smaller fractional part, the bounds *increase* relative to the value.  
   * reciprocal is applied to each of the three values, but reversing the bounds (because for positive values, x\>y → 1/x\<1/y)  
     1. lower-bound := 1/upper-bound  
     2. value := 1/value  
     3. upper-bound := 1/old-lower-bound  
        1. ⟪+ 1  ≤ 2 ≤ 3 ⟫ → ⟪+ ⅓ ≤ ½ ≤ 1⟫  
   * In Raw conversion 4a above, adjust the bounds as per \#2.  
3. **Precision.** For the smallest target subunit value, use the bounds to round the final subvalue and provide the appropriate maximum precision. There are variants of this approach, see [Target Precision Variants](#target-precision-styles) below.  
   * Calculate Deltas:  
     1. deltaLower \= value \- lowerBound  
     2. deltaUpper \= upperBound \- value  
   * Set Initial Rounding Step:  
     1. valueMag \= orderOfMagnitude(value)  
     2. minDeltaMag \= min(orderOfMagnitude(deltaLower), orderOfMagnitude(deltaUpper))  
     3. targetMagnitude \= min(valueMag, minDeltaMag) \+ 1  
     4. increment \= 10^targetMagnitude  
   * Search for Valid Rounded Candidate (this   
     1. Round value to increment using HALF\_EVEN rounding:  
        1. candidate \= value.roundByIncrement(increment, HALF\_EVEN)  
     2. Check if candidate is inside the bounds:  
        1. if (candidate \>= lowerBound && candidate \<= upperBound):  
     3. Calculate significant digits:  
        1. sigFigs \= (orderOfMagnitude(candidate) \- targetMagnitude) \+ 1  
           2. Return (sigFigs, candidate).  
        2. Otherwise, step down to finer precision:  
           1. targetMagnitude \= targetMagnitude \- 1  
           2. increment \= increment / 10  
           3. Repeat step iii (guaranteed to succeed in at most 2 iterations).

The result is a value and the minimal precision necessary to distinguish the value from others converted *from the source precision*, thus maintaining the goal.  Depending on the unit combination, this use more precision than the source value. It is useful for an API that implements this algorithm to also have a method to retrieve the unrounded final value. When there is no input source precision, or where the precision exceeds what is supported by the datatype, then the Raw Conversion algorithm is used.

### **Notes** {#notes-1}

1. **Bounds from Precision.** Precision can be represented in various ways: fractional digits, significant digits, or percentage (9.2±2%). For a given source value, these can easily be converted to bounds.  
   1. fractional digits can be converted to significant digits by adding the magnitude of the number plus 1 (with a minimum of 1\)  
      1. For example, suppose max fractional digits \= 1:  
      2. 123.456 has magnitude 2, so max significant digits \= max(2 \+ 1 \+ 1, 1\) \= 5  
      3. 0.0123 has magnitude \-2, so max significant digits \= max(-2 \+ 1 \+ 1, 1\) \= 1  
      4. Converting significant digits to fractional digits without loose requires proleptic fractional digits (allowing negative values).  
   2. percentage precision is converted to bounds by multiplying the number by the percentage to get a delta, then setting lowerBound \= value \- delta, and upperBound \= value \+ delta. (Special values never need generated bounds.  
2. **Asymmetric Bounds.** The boundedNumber starts out with the upper and lower bounds being the same distance from the value. During the processing that may change: the distances may become asymmetric.  
3. **Minimum vs Maximum precision.** The *minimum* precision for the output can be determined by taking the delta (min-max) input precision, then adding that to the output precision.

## **Special Values** {#special-values}

The following shows the handling for special input values (only present in certain datatypes):

| Source | Target(not inverted\*) | Target (inverted\*) |
| :---- | :---- | :---- |
| ∞ | ∞ | 0 |
| \-∞ | \-∞ | \-0 |
| NaN | NaN | NaN |
| 0 | 0 | ∞ |
| \-0 | \-0 | \-∞ |

\[**ED NOTE:** The input precision for all but the 0’s doesn’t make much sense to reflect in precision of the target unit, and even zeros are odd. The input precision for source values of zero could be carried over to the output precision using the bounds (eg, 0.000000 mile → 0 feet and 0.00 inches). How likely would it be that the computation of the exact precision of the target subunits is useful?\]

## **Target Precision Styles** {#target-precision-styles}

There are different styles of precision that may be desired on output. The main algorithm describes the *unique* style. With this variant, the target precision is enough to distinguish different output values. For example, in the following, the source precision is 2 significant digits, which results in a target precision of 2 or 3 significant digits.

| Source Value | Source Unit | Target Value | Target Unit |
| :---- | :---- | :---- | :---- |
| 8.7 | yard | 8.0 | meter |
| 8.8 | yard | 8.05 | meter |
| 8.9 | yard | 8.1 | meter |

Notice that the precision applies to the final value of the input, so with a precision of 2 for the hour value, the target precision varies between 2 and 4\.

| Source Value | Source Unit | Target Value | Target Unit |
| :---- | :---- | :---- | :---- |
| 2:7.9 | day-and-hour | 0.333 | week |
| 2:8.0 | day-and-hour | 0.3333 | week |
| 2:8.1 | day-and-hour | 0.334 | week |

As mentioned above, the conversion is also the way to get the right precision in a mixed unit, given a precision in the highest unit. So 2 significant digits in the source turns into 1-2 significant digits in the target in the following sample:

| Source Value | Source Unit | Target Value | Target Unit |
| :---- | :---- | :---- | :---- |
| 1.2 | degree | 1:10 | degree-and-arc-minute-and-arc-second |
| 1.3 | degree | 1:20 | degree-and-arc-minute-and-arc-second |
| 1.4 | degree | 1:24 | degree-and-arc-minute-and-arc-second |

Or vice versa:

| Source Value | Source Unit | Target Value | Target Unit |
| :---- | :---- | :---- | :---- |
| 2:2:1.6 | degree-and-arc-minute-and-arc-second | 2.03378 | degree |
| 2:2:1.7 | degree-and-arc-minute-and-arc-second | 2.0338 | degree |
| 2:2:1.8 | degree-and-arc-minute-and-arc-second | 2.03383 | degree |

\[**ED NOTE**: We have to decide which of these we want to call out is 

An implementation may produce an identical precision, but still maintain uniqueness:

| Source Value | Source Unit | Target Value | Target Unit |
| :---- | :---- | :---- | :---- |
| 2:7.9 | day-and-hour | 0.3330 | week |
| 2:8.0 | day-and-hour | 0.3333 | week |
| 2:8.1 | day-and-hour | 0.3340 | week |

An implementation may compromise on uniqueness, such as:

| Source Value | Source Unit | Target Value | Target Unit |
| :---- | :---- | :---- | :---- |
| 2:7.9 | day-and-hour | 0.333 | week |
| 2:8.0 | day-and-hour | 0.333 | week |
| 2:8.1 | day-and-hour | 0.334 | week |

\]

\[**ED NOTE**: Should we include that a value starting with 1 is one of the worst cases: 1±0.5 is equivalent to 1±50%, while 9±0.5 is equivalent to 9±6%. Values starting with digits 1 and 2 are generally recommended to have at least 2 significant digits in presentation by various authorities, such as JCGM 100:2008 (GUM), Clause 7.2.6 (or NIST TN 1297, Section 7); some authorities use the rule of 35: if the three highest-order digits of the uncertainty lie between 100 and 354, use two significant digits, otherwise 1\. It might be useful for APIs to offer the choice of increasing the precision for values starting with 1 or 2.\]