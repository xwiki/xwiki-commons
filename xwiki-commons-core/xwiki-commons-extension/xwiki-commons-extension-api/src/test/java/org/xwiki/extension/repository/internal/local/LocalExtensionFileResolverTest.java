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
package org.xwiki.extension.repository.internal.local;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.xwiki.store.blob.Blob;
import org.xwiki.store.blob.BlobPath;
import org.xwiki.store.blob.BlobStoreException;
import org.xwiki.test.junit5.XWikiTempDir;
import org.xwiki.test.junit5.XWikiTempDirExtension;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Validate {@link LocalExtensionFileResolver}.
 *
 * @version $Id$
 */
@ExtendWith(XWikiTempDirExtension.class)
class LocalExtensionFileResolverTest
{
    private static final BlobPath PATH = BlobPath.absolute("id", "1.0", "id-1.0.jar");

    @XWikiTempDir
    private File tempDir;

    private File cacheDirectory;

    private LocalExtensionFileResolver resolver;

    private final Blob blob = mock();

    @BeforeEach
    void beforeEach()
    {
        this.cacheDirectory = new File(this.tempDir, "cache");
        this.resolver = new LocalExtensionFileResolver(this.cacheDirectory);

        when(this.blob.getPath()).thenReturn(PATH);
        when(this.blob.toURI()).thenReturn(URI.create("s3://bucket/id/1.0/id-1.0.jar"));
    }

    private void setContent(String content) throws BlobStoreException
    {
        when(this.blob.getStream()).thenAnswer(i -> new ByteArrayInputStream(content.getBytes()));
    }

    private void assertContent(String expected) throws IOException
    {
        assertEquals(expected, Files.readString(this.resolver.getFile(this.blob).toPath()));
    }

    @Test
    void getFileWhenBlobIsAFile() throws Exception
    {
        File file = new File(this.tempDir, "my file.jar");
        when(this.blob.toURI()).thenReturn(file.toURI());

        assertEquals(file, this.resolver.getFile(this.blob));
        assertFalse(this.cacheDirectory.exists());
    }

    @Test
    void getFileWhenBlobIsRemote() throws Exception
    {
        setContent("content1");
        assertContent("content1");
        // No temporary file is left behind
        assertArrayEquals(new String[] {"id-1.0.jar"}, new File(this.cacheDirectory, "id/1.0").list());

        // Downloaded only once
        setContent("content2");
        assertContent("content1");

        // Unless it was modified
        this.resolver.invalidate(PATH);
        assertContent("content2");

        // Or the temporary folder was cleaned
        Files.delete(this.resolver.getFile(this.blob).toPath());
        assertContent("content2");
    }

    @Test
    void getFileIgnoresFilesOfPreviousExecution() throws Exception
    {
        setContent("content1");
        assertContent("content1");

        this.resolver = new LocalExtensionFileResolver(this.cacheDirectory);
        setContent("content2");
        assertContent("content2");
    }

    @Test
    void getFileWhenBlobCannotBeRead() throws Exception
    {
        when(this.blob.getStream()).thenThrow(new BlobStoreException("error"));

        assertThrows(IOException.class, () -> this.resolver.getFile(this.blob));
        assertEquals(0, new File(this.cacheDirectory, "id/1.0").list().length);
    }
}
