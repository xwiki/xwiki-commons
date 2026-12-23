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

public class TestClassWithDeprecatedSince
{
    private static final String VERSION = "17.5RC1";

    @Deprecated
    public static final String NO_VERSION = "";

    @Deprecated(since = "14.6-rc-1")
    public static final String OLD_VERSION = "";

    @Deprecated(since = "19.0.0RC1,18.10.1", forRemoval = true)
    public static final String VALID = "";

    @Deprecated(since = VERSION)
    public static final String CONSTANT_VERSION = "";

    @Deprecated(since = "17.5RC1")
    public static final String INVALID = "";

    @Deprecated(forRemoval = true, since = "19.0.0RC1, 18.10")
    public void invalidSecondVersion()
    {
    }

    @Deprecated(since = "19.0.0RC1/18.10.1")
    public void invalidSeparator()
    {
    }

    @SuppressWarnings("17.5RC1")
    public void otherAnnotation()
    {
    }
}
