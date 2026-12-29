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

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.xwiki.store.blob.Blob;
import org.xwiki.store.blob.BlobPath;
import org.xwiki.store.blob.BlobStoreException;

/**
 * Gives access to the blobs of the local extension repository as files, which is required by what cannot work with a
 * stream (class loaders, random access to a ZIP, etc.).
 * <p>
 * The blobs which are already files are used directly. The others are copied in a local folder the first time they are
 * needed. That copy is never trusted from one execution of XWiki to the next, since the content of the store might have
 * been modified by another instance in the meantime.
 *
 * @version $Id$
 * @since 19.0.0RC1
 */
public class LocalExtensionFileResolver
{
    private static final String FILE_SCHEME = "file";

    private final Path cacheDirectory;

    private final Map<BlobPath, File> cache = new ConcurrentHashMap<>();

    /**
     * @param cacheDirectory the folder where to copy the blobs which are not files; it's created when needed
     */
    public LocalExtensionFileResolver(File cacheDirectory)
    {
        this.cacheDirectory = cacheDirectory.toPath();
    }

    /**
     * Returns a file with the content of the passed blob.
     *
     * @param blob the blob to access as a file
     * @return the file containing the blob; it must not be modified
     * @throws IOException if the content of the blob could not be copied to the local filesystem
     */
    public File getFile(Blob blob) throws IOException
    {
        URI uri = blob.toURI();

        if (FILE_SCHEME.equals(uri.getScheme())) {
            return Path.of(uri).toFile();
        }

        File file = this.cache.get(blob.getPath());

        // The folder is a temporary one, so nothing guarantees that the file is still there
        if (file == null || !file.exists()) {
            file = download(blob);
        }

        return file;
    }

    /**
     * Forget the local copy of a blob, because it was modified or deleted.
     *
     * @param path the path of the blob
     */
    public void invalidate(BlobPath path)
    {
        // The file itself is not deleted since it might still be used by a class loader
        this.cache.remove(path);
    }

    private synchronized File download(Blob blob) throws IOException
    {
        // Another thread might have downloaded it in the meantime
        File file = this.cache.get(blob.getPath());
        if (file != null && file.exists()) {
            return file;
        }

        Path target = this.cacheDirectory;
        for (String name : blob.getPath().getNames()) {
            target = target.resolve(name);
        }

        Files.createDirectories(target.getParent());

        // Replace the file atomically: the previous one might still be open in a class loader
        Path temporaryFile = Files.createTempFile(target.getParent(), "download", null);
        try {
            try (InputStream stream = blob.getStream()) {
                Files.copy(stream, temporaryFile, StandardCopyOption.REPLACE_EXISTING);
            } catch (BlobStoreException e) {
                throw new IOException("Failed to read the extension blob [%s]".formatted(blob.getPath()), e);
            }

            Files.move(temporaryFile, target, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporaryFile);
        }

        file = target.toFile();
        this.cache.put(blob.getPath(), file);

        return file;
    }
}
