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
package org.xwiki.logging.internal.tail;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.xwiki.test.junit5.XWikiTempDir;
import org.xwiki.test.junit5.XWikiTempDirExtension;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Validate {@link InputStreamDataInput}.
 *
 * @version $Id$
 */
@ExtendWith(XWikiTempDirExtension.class)
class InputStreamDataInputTest
{
    private static final int SIZE = 10000;

    @XWikiTempDir
    private File tmpDir;

    /**
     * Counts the calls to {@link RandomAccessFile#read()}, each of them being a system call.
     */
    private static final class CountingRandomAccessFile extends RandomAccessFile
    {
        private int singleByteReads;

        CountingRandomAccessFile(File file) throws IOException
        {
            super(file, "r");
        }

        @Override
        public int read() throws IOException
        {
            this.singleByteReads++;

            return super.read();
        }
    }

    @Test
    void readRandomAccessFileByBlock() throws IOException
    {
        byte[] content = new byte[SIZE];
        for (int i = 0; i < content.length; i++) {
            content[i] = (byte) i;
        }
        File file = new File(this.tmpDir, "content");
        Files.write(file.toPath(), content);

        try (CountingRandomAccessFile randomAccessFile = new CountingRandomAccessFile(file)) {
            randomAccessFile.seek(100);
            InputStreamDataInput stream = new InputStreamDataInput(randomAccessFile);

            byte[] expected = new byte[SIZE - 100];
            System.arraycopy(content, 100, expected, 0, expected.length);

            byte[] result = stream.readNBytes(expected.length);

            assertArrayEquals(expected, result);
            assertEquals(0, randomAccessFile.singleByteReads);
            assertEquals(-1, stream.read(new byte[10], 0, 10));
        }
    }

    @Test
    void readOtherDataInput() throws IOException
    {
        InputStreamDataInput stream =
            new InputStreamDataInput(new DataInputStream(new ByteArrayInputStream(new byte[] { 1, 2, 3, 4 })));

        byte[] buffer = new byte[3];
        assertEquals(3, stream.read(buffer, 0, 3));
        assertArrayEquals(new byte[] { 1, 2, 3 }, buffer);
        assertEquals(4, stream.read());
    }
}
