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
package org.xwiki.extension.job.history.internal;

import java.io.Reader;
import java.io.StringReader;

import org.apache.commons.io.IOUtils;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * Unit tests for {@link CompositeReader}.
 *
 * @version $Id$
 * @since 7.1RC1
 */
class CompositeReaderTest
{
    @Test
    void readOK() throws Exception
    {
        assertEquals("oneTwo", IOUtils.toString(new CompositeReader(new StringReader("one"), new StringReader("Two"))));
    }

    @Test
    void closeAll() throws Exception
    {
        Reader first = mock(Reader.class, "first");
        Reader second = mock(Reader.class, "second");
        new CompositeReader(first, second).close();

        verify(first).close();
        verify(second).close();
    }
}
