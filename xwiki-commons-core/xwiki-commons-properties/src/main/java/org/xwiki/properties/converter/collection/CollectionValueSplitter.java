/*
 * See the NOTICE file distributed with this work for additional
 * information regarding copyright ownership.
 *
 * This is free software; you can redistribute it and/or modify it
 * under the terms of the GNU Lesser General Public License as
 * published by the Free Software Foundation; either version 2.1 of
 * the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU
 * Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public
 * License along with this software; if not, write to the Free
 * Software Foundation, Inc., 51 Franklin St, Fifth Floor, Boston, MA
 * 02110-1301 USA, or see the FSF site: http://www.fsf.org.
 */
package org.xwiki.properties.converter.collection;

import java.util.ArrayList;
import java.util.List;

import org.apache.commons.lang3.StringUtils;
import org.xwiki.stability.Unstable;

/**
 * Reads the string form of a collection, written as {@link AbstractCollectionConverter} expects it, without splitting
 * the values on whitespaces.
 * <p>
 * The string is a comma-separated list of values, optionally wrapped in braces. A value can be put in double or single
 * quotes, a backslash escaping the next character inside the quotes, so that it can contain a comma, a brace or a
 * quote. Unlike {@link AbstractCollectionConverter}, a value without quotes is only delimited by the commas, so that
 * {@code My Space} stays one value, and a quote inside such a value is kept, so that {@code O'Brien} stays whole. This
 * is meant for the code that has to read values given without quotes, like the values saved before their quoting was
 * supported.
 *
 * @version $Id$
 * @since 18.10.1
 * @since 19.0.0RC1
 */
@Unstable
public final class CollectionValueSplitter
{
    private static final char OPENING_BRACE = '{';

    private static final char CLOSING_BRACE = '}';

    private static final char DELIMITER = ',';

    private static final char ESCAPE = '\\';

    private static final String QUOTES = "\"'";

    private CollectionValueSplitter()
    {
        // Utility class.
    }

    /**
     * Splits the string form of a collection into its values.
     * <ul>
     * <li>The braces wrapping the whole string are removed, see {@link #removeWrappingBraces(String)}.</li>
     * <li>The string is split on the commas that are not inside a quoted value.</li>
     * <li>A value starting with a double or a single quote is read as quoted when the same quote closes it and only
     * whitespaces follow it before the next comma. Its quotes are removed and its escaped characters are unescaped.
     * Otherwise, the value is read as not quoted, quotes and backslashes included.</li>
     * <li>A value without quotes is trimmed. A quoted value is kept as it is.</li>
     * <li>The empty values are excluded.</li>
     * </ul>
     *
     * @param value the string form of the collection
     * @return the values of the collection
     */
    public static List<String> split(String value)
    {
        List<String> values = new ArrayList<>();
        if (StringUtils.isBlank(value)) {
            return values;
        }

        String text = removeWrappingBraces(value);
        int index = 0;
        while (index < text.length()) {
            index = skipWhitespaces(text, index);
            int quotedValueEnd = getQuotedValueEnd(text, index);
            String element;
            int delimiterIndex;
            if (quotedValueEnd < 0) {
                delimiterIndex = getDelimiterIndex(text, index);
                element = text.substring(index, delimiterIndex).trim();
            } else {
                delimiterIndex = getDelimiterIndex(text, quotedValueEnd + 1);
                element = unescape(text.substring(index + 1, quotedValueEnd));
            }
            if (!element.isEmpty()) {
                values.add(element);
            }
            index = delimiterIndex + 1;
        }

        return values;
    }

    /**
     * Removes the braces wrapping the whole string form of a collection. They are removed only when the opening brace
     * at the start is still open at the end, the braces inside quoted values being ignored. As a consequence,
     * {@code {foo, bar}} gives {@code foo, bar} while {@code {foo},{bar}} is kept as it is.
     *
     * @param value the string form of the collection
     * @return the trimmed string, without the braces wrapping it
     */
    public static String removeWrappingBraces(String value)
    {
        String text = value.trim();
        if (text.length() > 1 && text.charAt(0) == OPENING_BRACE && text.charAt(text.length() - 1) == CLOSING_BRACE) {
            String content = text.substring(1, text.length() - 1);
            if (!closesOpeningBrace(content)) {
                return content;
            }
        }

        return text;
    }

    /**
     * @param content the string found between a starting opening brace and an ending closing brace
     * @return whether a closing brace outside the quoted values closes the starting opening brace
     */
    private static boolean closesOpeningBrace(String content)
    {
        int depth = 0;
        int index = 0;
        while (index < content.length()) {
            index = skipWhitespaces(content, index);
            int quotedValueEnd = getQuotedValueEnd(content, index);
            if (quotedValueEnd < 0) {
                int delimiterIndex = getDelimiterIndex(content, index);
                for (int i = index; i < delimiterIndex; i++) {
                    char character = content.charAt(i);
                    if (character == OPENING_BRACE) {
                        depth++;
                    } else if (character == CLOSING_BRACE && --depth < 0) {
                        return true;
                    }
                }
                index = delimiterIndex + 1;
            } else {
                index = getDelimiterIndex(content, quotedValueEnd + 1) + 1;
            }
        }

        return false;
    }

    /**
     * @param text the string form of a collection
     * @param start the index where a value starts, after its leading whitespaces
     * @return the index of the closing quote of the value, or -1 when the value isn't read as quoted: it doesn't start
     *     with a quote, the quote isn't closed, or something else than whitespaces follows the closing quote before the
     *     next comma
     */
    private static int getQuotedValueEnd(String text, int start)
    {
        if (start >= text.length() || QUOTES.indexOf(text.charAt(start)) < 0) {
            return -1;
        }

        char quote = text.charAt(start);
        int index = start + 1;
        while (index < text.length()) {
            char character = text.charAt(index);
            if (character == ESCAPE) {
                index += 2;
            } else if (character == quote) {
                int afterQuote = skipWhitespaces(text, index + 1);
                return afterQuote == text.length() || text.charAt(afterQuote) == DELIMITER ? index : -1;
            } else {
                index++;
            }
        }

        return -1;
    }

    private static int getDelimiterIndex(String text, int start)
    {
        int index = text.indexOf(DELIMITER, start);
        return index < 0 ? text.length() : index;
    }

    private static int skipWhitespaces(String text, int start)
    {
        int index = start;
        while (index < text.length() && Character.isWhitespace(text.charAt(index))) {
            index++;
        }

        return index;
    }

    private static String unescape(String quotedValue)
    {
        StringBuilder value = new StringBuilder(quotedValue.length());
        int index = 0;
        while (index < quotedValue.length()) {
            char character = quotedValue.charAt(index);
            if (character == ESCAPE && index + 1 < quotedValue.length()) {
                index++;
                character = quotedValue.charAt(index);
            }
            value.append(character);
            index++;
        }

        return value.toString();
    }
}
