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

import java.util.List;
import java.util.stream.Stream;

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
            Arguments.of(" , ,", List.of()),
            // A value without quotes isn't split on its whitespaces.
            Arguments.of("My Space, Other Space", List.of("My Space", "Other Space")),
            Arguments.of("\"a, b\" , 'c\\'d'", List.of("a, b", "c'd")),
            // A quoted value is kept as it is, its whitespaces included.
            Arguments.of("\" a \"", List.of(" a ")),
            // A quote that isn't closed before the next comma doesn't start a quoted value.
            Arguments.of("'90s,'80s", List.of("'90s", "'80s")),
            Arguments.of("\"a\"b, c", List.of("\"a\"b", "c")),
            Arguments.of("{a, b}", List.of("a", "b")),
            Arguments.of(" {\"{a}\", 'b}'} ", List.of("{a}", "b}")),
            Arguments.of("{{a},{b}}", List.of("{a}", "{b}")),
            Arguments.of("{foo},{bar}", List.of("{foo}", "{bar}")));
    }

    @ParameterizedTest
    @MethodSource
    void split(String value, List<String> expectedValues)
    {
        assertEquals(expectedValues, CollectionValueSplitter.split(value));
    }
}
