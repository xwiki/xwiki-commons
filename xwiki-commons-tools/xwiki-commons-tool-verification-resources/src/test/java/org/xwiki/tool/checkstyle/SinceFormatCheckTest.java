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
package org.xwiki.tool.checkstyle;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.puppycrawl.tools.checkstyle.AbstractModuleTestSupport;
import com.puppycrawl.tools.checkstyle.DefaultConfiguration;

/**
 * Unit tests for {@link SinceFormatCheck}.
 *
 * @version $Id$
 * @since 8.3
 */
class SinceFormatCheckTest extends AbstractModuleTestSupport
{
    private DefaultConfiguration checkConfig;

    @BeforeEach
    void setUp()
    {
        this.checkConfig = createModuleConfig(SinceFormatCheck.class);
    }

    @Test
    void checkWithMultipleSinceSeparatedByComma() throws Exception
    {
        final String[] expected = {
            "29:1: There must be only a single version per @since tag for "
            + "[org.xwiki.tool.checkstyle.test.TestClassWithNoSinceJavadocTagAtClassLevel]. Got [8.0, 6.0]."
        };

        verify(this.checkConfig, getPath("TestClassWithMultipleSinceSeparatedByComma.java"), expected);
    }

    @Test
    void checkWithMultipleSinceSeparatedBySlash() throws Exception
    {
        final String[] expected = {
            "29:5: There must be only a single version per @since tag for "
            + "[org.xwiki.tool.checkstyle.test.TestClassWithNoSinceJavadocTagAtClassLevel.something()]. Got [6.0/8.0]."
        };

        verify(this.checkConfig, getPath("TestClassWithMultipleSinceSeparatedBySlash.java"), expected);
    }

    @Test
    void checkVersionFormat() throws Exception
    {
        // @formatter:off
        final String[] expected = {
            formatError("59:5", "TestClassWithVariousSinceVersions.invalid1()", "16.0"),
            formatError("67:5", "TestClassWithVariousSinceVersions.invalid2()", "17.0"),
            formatError("75:5", "TestClassWithVariousSinceVersions.invalid3()", "17.0.0-rc-1")};
        // @formatter:on

        verify(this.checkConfig, getPath("TestClassWithVariousSinceVersions.java"), expected);
    }

    @Test
    void checkVersionFormatOnAllElements() throws Exception
    {
        String name = "TestClassWithSinceOnAllElements.";

        // @formatter:off
        final String[] expected = {
            formatError("32:5", name + "CONSTANT", "18.1.0RCA"),
            formatError("42:5", name + "TestClassWithSinceOnAllElements()", "18.2"),
            formatError("49:5", name + "TestEnum", "18.3"),
            formatError("54:9", name + "TestEnum.VALUE", "18.4"),
            formatError("60:5", name + "TestRecord", "18.5"),
            formatError("65:9", name + "TestRecord.TestRecord()", "18.6"),
            formatError("73:5", name + "TestAnnotation", "18.7"),
            formatError("78:9", name + "TestAnnotation.value", "18.8"),
            formatError("84:5", name + "notANumber()", "XWiki 18.9.0"),
            formatError("91:5", name + "empty()", ""),
            formatError("96:5", name + "singleLine()", "18.10")
        };
        // @formatter:on

        verify(this.checkConfig, getPath("TestClassWithSinceOnAllElements.java"), expected);
    }

    @Test
    void checkVersionFormatInDeprecatedAnnotation() throws Exception
    {
        String name = "TestClassWithDeprecatedSince.";

        // @formatter:off
        final String[] expected = {
            formatError("38:5", name + "INVALID", "17.5RC1"),
            formatError("41:5", name + "invalidSecondVersion()", "18.10"),
            formatError("46:5", name + "invalidSeparator()", "19.0.0RC1/18.10.1")
        };
        // @formatter:on

        verify(this.checkConfig, getPath("TestClassWithDeprecatedSince.java"), expected);
    }

    private String formatError(String position, String elementName, String version)
    {
        return String.format("%s: The format of the version is <major>.<minor>.<bugfix>[RC<rc index>]"
            + " for [org.xwiki.tool.checkstyle.test.%s]. Got [%s].", position, elementName, version);
    }

    @Override
    public String getPackageLocation()
    {
        return "org/xwiki/tool/checkstyle/test/since";
    }
}
