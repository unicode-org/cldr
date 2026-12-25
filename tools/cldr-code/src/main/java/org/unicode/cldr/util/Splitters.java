package org.unicode.cldr.util;

import com.google.common.base.Splitter;

public class Splitters {
    public static final Splitter VBAR = Splitter.on('|').trimResults();
    public static final Splitter COMMA_SP = Splitter.on(", ").trimResults();
    public static final Splitter SEMI = Splitter.on(';').trimResults();
    public static final Splitter TAB = Splitter.on('\t').trimResults();
    public static final Splitter EOL = Splitter.on('\n').trimResults();
    public static final Splitter COMMA = Splitter.on(",").trimResults();
    public static final Splitter COLON = Splitter.on(":").trimResults();
}
