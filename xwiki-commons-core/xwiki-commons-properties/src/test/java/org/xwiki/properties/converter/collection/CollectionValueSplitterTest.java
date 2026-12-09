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

import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Unit tests for {@link CollectionValueSplitter}.
 *
 * @version $Id$
 */
class CollectionValueSplitterTest
{
    static Stream<Arguments> split()
    {
        return Stream.of(
            Arguments.of(null, List.of()),
            Arguments.of(" , ,", List.of()),
            Arguments.of("a, b ,c", List.of("a", "b", "c")),
            // A value without quotes isn't split on its whitespaces.
            Arguments.of("My Space, Other Space", List.of("My Space", "Other Space")),
            Arguments.of("\"a, b\" , 'c\\'d'", List.of("a, b", "c'd")),
            Arguments.of("\"a\\\\b\\\"c\"", List.of("a\\b\"c")),
            // A quoted value is kept as it is, its whitespaces included.
            Arguments.of("\" a \",''", List.of(" a ")),
            // A quote that isn't closed before the next comma doesn't start a quoted value.
            Arguments.of("'90s,'80s", List.of("'90s", "'80s")),
            Arguments.of("O'Brien, D'Arcy", List.of("O'Brien", "D'Arcy")),
            Arguments.of("\"a\"b, c", List.of("\"a\"b", "c")),
            Arguments.of("\"a, b", List.of("\"a", "b")),
            Arguments.of("{a, b}", List.of("a", "b")),
            Arguments.of(" {\"{a}\", 'b}'} ", List.of("{a}", "b}")),
            Arguments.of("{foo},{bar}", List.of("{foo}", "{bar}")),
            Arguments.of("{a{, b}", List.of("a{", "b")));
    }

    @ParameterizedTest
    @MethodSource
    void split(String value, List<String> expectedValues)
    {
        assertEquals(expectedValues, CollectionValueSplitter.split(value));
    }

    @Test
    void splitLongQuotedValue()
    {
        String value = "a\\\"".repeat(500000);

        assertEquals(List.of(value.replace("\\", "")), CollectionValueSplitter.split('"' + value + '"'));
    }

    static Stream<Arguments> removeWrappingBraces()
    {
        return Stream.of(
            Arguments.of(" a, b ", "a, b"),
            Arguments.of(" {a, b} ", "a, b"),
            Arguments.of("{}", ""),
            Arguments.of("{", "{"),
            Arguments.of("{a}, b", "{a}, b"),
            Arguments.of("{foo},{bar}", "{foo},{bar}"),
            Arguments.of("{{foo},{bar}}", "{foo},{bar}"),
            // The braces inside a quoted value are ignored.
            Arguments.of("{\"}\", a}", "\"}\", a"),
            Arguments.of("{'a}', \"b\\\"}\"}", "'a}', \"b\\\"}\""));
    }

    @ParameterizedTest
    @MethodSource
    void removeWrappingBraces(String value, String expectedValue)
    {
        assertEquals(expectedValue, CollectionValueSplitter.removeWrappingBraces(value));
    }
}
