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
package org.xwiki.store.blob;

import java.net.URI;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Validate the default methods of {@link Blob}.
 *
 * @version $Id$
 */
class BlobTest
{
    @Test
    void toURI()
    {
        BlobStore store = mock();
        when(store.getName()).thenReturn("extension/repository");
        Blob blob = mock(Blob.class, CALLS_REAL_METHODS);
        doReturn(store).when(blob).getStore();
        doReturn(BlobPath.absolute("my folder", "file.txt")).when(blob).getPath();

        assertEquals(URI.create("blob:/extension/repository/my%20folder/file.txt"), blob.toURI());
    }
}
