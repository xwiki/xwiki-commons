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
package org.xwiki.properties.internal.converter;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import org.apache.commons.lang3.StringUtils;
import org.xwiki.properties.converter.collection.AbstractCollectionConverter;

/**
 * Reads the string form of a collection more leniently than {@link AbstractCollectionConverter}, for values that may
 * have been written by hand, without quotes.
 * <p>
 * The values are separated by commas and can be wrapped in braces. A value can be put in double or single quotes, a
 * backslash escaping the next character, so that it can contain a comma, a brace or a quote. It differs from
 * {@link AbstractCollectionConverter} in these ways:
 * <ul>
 * <li>a value without quotes is only delimited by the commas, so that {@code My Space} stays whole;</li>
 * <li>a quote only starts a quoted value at the start of a value, so that {@code O'Brien} stays whole;</li>
 * <li>a backslash inside quotes keeps the next character as it is, instead of reading a Java escape sequence like
 * {@code \n};</li>
 * <li>the empty values are excluded, quoted ones included.</li>
 * </ul>
 *
 * @version $Id$
 * @since 18.10.1
 * @since 19.0.0RC1
 */
public final class CollectionValueSplitter
{
    private static final char DELIMITER = ',';

    private static final char ESCAPE = '\\';

    private static final String QUOTES = "\"'";

    private static final Pattern ESCAPED_CHARACTER = Pattern.compile("\\\\(.)");

    private record Value(String text, boolean quoted)
    {
    }

    private CollectionValueSplitter()
    {
        // Utility class.
    }

    /**
     * Splits the string form of a collection on the commas outside the quoted values, after removing the braces
     * wrapping it. A value is read as quoted only when its closing quote is followed by the next comma or by the end,
     * whitespaces aside; otherwise its quotes are kept, like in {@code '90s}. The quoted values are unescaped, the
     * other values are trimmed and the empty values are excluded.
     *
     * @param value the string form of the collection
     * @return the values of the collection
     */
    public static List<String> split(String value)
    {
        if (StringUtils.isBlank(value)) {
            return List.of();
        }

        return readValues(removeWrappingBraces(value)).stream()
            .map(element -> element.quoted() ? ESCAPED_CHARACTER.matcher(element.text()).replaceAll("$1")
                : element.text().trim())
            .filter(element -> !element.isEmpty())
            .toList();
    }

    /**
     * Removes the braces wrapping the whole string form of a collection, only when the opening brace at the start is
     * still open at the end, the braces inside quoted values being ignored: {@code {foo, bar}} gives
     * {@code foo, bar} while {@code {foo},{bar}} is kept as it is.
     *
     * @param value the string form of the collection
     * @return the trimmed string, without the braces wrapping it
     */
    private static String removeWrappingBraces(String value)
    {
        String text = value.trim();
        if (!text.startsWith("{") || !text.endsWith("}")) {
            return text;
        }

        String content = text.substring(1, text.length() - 1);
        int depth = 0;
        for (Value element : readValues(content)) {
            String unquotedText = element.quoted() ? "" : element.text();
            for (char character : unquotedText.toCharArray()) {
                if (character == '{') {
                    depth++;
                } else if (character == '}' && --depth < 0) {
                    return text;
                }
            }
        }

        return content;
    }

    private static List<Value> readValues(String text)
    {
        List<Value> values = new ArrayList<>();
        int index = 0;
        while (index < text.length()) {
            int start = index;
            while (start < text.length() && Character.isWhitespace(text.charAt(start))) {
                start++;
            }
            int closingQuote = getClosingQuoteIndex(text, start);
            int delimiter = getDelimiterIndex(text, Math.max(start, closingQuote));
            values.add(closingQuote < 0 ? new Value(text.substring(start, delimiter), false)
                : new Value(text.substring(start + 1, closingQuote), true));
            index = delimiter + 1;
        }

        return values;
    }

    /**
     * @return the index of the quote closing the value starting at the given index, or -1 when the value doesn't
     *     start with a quote, the quote isn't closed, or the closing quote isn't followed by the next comma
     */
    private static int getClosingQuoteIndex(String text, int start)
    {
        if (start >= text.length() || QUOTES.indexOf(text.charAt(start)) < 0) {
            return -1;
        }

        int index = start + 1;
        while (index < text.length()) {
            char character = text.charAt(index);
            if (character == text.charAt(start)) {
                return text.substring(index + 1, getDelimiterIndex(text, index)).isBlank() ? index : -1;
            }
            index += character == ESCAPE ? 2 : 1;
        }

        return -1;
    }

    private static int getDelimiterIndex(String text, int start)
    {
        int index = text.indexOf(DELIMITER, start);
        return index < 0 ? text.length() : index;
    }
}
