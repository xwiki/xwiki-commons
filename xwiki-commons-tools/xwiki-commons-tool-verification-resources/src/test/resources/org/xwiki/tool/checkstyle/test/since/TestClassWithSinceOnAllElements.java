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
package org.xwiki.tool.checkstyle.test;

/**
 * The {@code @since} tag of this class is valid.
 *
 * @since 18.1.0
 */
public class TestClassWithSinceOnAllElements
{
    /**
     * @since 18.1.0RCA
     */
    public static final String CONSTANT = "";

    /**
     * @since 18.1.0RC1
     */
    public static final String VALID_CONSTANT = "";

    /**
     * @since 18.2
     */
    public TestClassWithSinceOnAllElements()
    {
    }

    /**
     * @since 18.3
     */
    public enum TestEnum
    {
        /**
         * @since 18.4
         */
        VALUE
    }

    /**
     * @since 18.5
     */
    public record TestRecord(String name)
    {
        /**
         * @since 18.6
         */
        public TestRecord
        {
        }
    }

    /**
     * @since 18.7
     */
    public @interface TestAnnotation
    {
        /**
         * @since 18.8
         */
        String value();
    }

    /**
     * @since XWiki 18.9.0
     */
    public void notANumber()
    {
    }

    /**
     * @since
     */
    public void empty()
    {
    }

    /** @since 18.10 */
    public void singleLine()
    {
    }
}
