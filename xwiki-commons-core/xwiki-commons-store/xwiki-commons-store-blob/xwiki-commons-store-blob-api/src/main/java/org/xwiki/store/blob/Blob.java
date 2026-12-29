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

import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.URISyntaxException;

import org.xwiki.stability.Unstable;
import org.xwiki.store.StreamProvider;

/**
 * A Blob is a piece of data stored in a BlobStore.
 *
 * @version $Id$
 * @since 17.10.0RC1
 */
public interface Blob extends StreamProvider
{
    /**
     * @return the store where this blob is stored
     */
    BlobStore getStore();

    /**
     * @return the path of this blob inside its store
     */
    BlobPath getPath();

    /**
     * Returns the URI identifying this blob, whether it exists or not. Contrary to {@link #getPath()}, which is
     * relative to the store, the URI also locates the store. When the blob is a local file, this is the {@code file:}
     * URI of that file.
     *
     * @return the URI of this blob, for example {@code file:///data/store/a/b.txt} or
     *     {@code s3://bucket/store/a/b.txt}; by default {@code blob:/<store name>/<blob path>}
     * @since 19.0.0RC1
     */
    @Unstable
    default URI toURI()
    {
        try {
            return new URI("blob", null, '/' + getStore().getName() + '/' + String.join("/", getPath().getNames()),
                null);
        } catch (URISyntaxException e) {
            throw new IllegalStateException("Failed to create the URI of the blob [%s]".formatted(getPath()), e);
        }
    }

    /**
     * @return true if the blob exists, false otherwise
     * @throws BlobStoreException when the existence of the blob cannot be determined
     */
    boolean exists() throws BlobStoreException;

    /**
     * Get the size of this blob.
     *
     * @return the size of this blob in bytes, or -1 if the blob doesn't exist
     * @throws BlobStoreException when the size cannot be determined
     */
    long getSize() throws BlobStoreException;

    /**
     * Get an OutputStream to write data to this blob. The caller must close the returned stream after use.
     *
     * @param options the options to use when writing to this blob
     * @return an OutputStream to write data to this blob
     * @throws BlobAlreadyExistsException if the blob already exists and {@link BlobWriteMode#CREATE_NEW} is among the
     *     given options
     * @throws BlobStoreException if the blob cannot be written, for example because its name is invalid. There is no
     *     guarantee that in such a case an exception will be thrown, the exception could also only be thrown when data
     *     is written to the stream, or when the stream is closed.
     */
    OutputStream getOutputStream(BlobOption... options) throws BlobStoreException;

    /**
     * Write the content of the given InputStream to this blob. The given InputStream will be closed by this method.
     *
     * <p>For some implementations, this method could be more efficient than copying the InputStream to the OutputStream
     * {@link #getOutputStream(BlobOption...)}, so this method should be preferred if possible.</p>
     *
     * @param inputStream the InputStream to read data from
     * @param options the options to use when writing to this blob
     * @throws BlobAlreadyExistsException if the blob already exists and {@link BlobWriteMode#CREATE_NEW} is among the
     *     given options
     * @throws BlobStoreException if the InputStream cannot be read or the blob cannot be written, for example because
     * its name is invalid.
     */
    void writeFromStream(InputStream inputStream, BlobOption... options) throws BlobStoreException;

    /**
     * Get an InputStream to read data from this blob. The caller must close the returned stream after use.
     *
     * @return an InputStream to read data from this blob
     * @throws BlobStoreException if the blob cannot be read
     * @throws BlobNotFoundException if the blob does not exist
     */
    @Override
    default InputStream getStream() throws BlobStoreException
    {
        return getStream(new BlobOption[0]);
    }

    /**
     * Get an InputStream to read data from this blob. The caller must close the returned stream after use.
     *
     * @param options the options to use when reading from this blob, supports {@link BlobRangeOption}.
     * @return an InputStream to read data from this blob
     * @throws BlobStoreException if the blob cannot be read
     * @throws BlobNotFoundException if the blob does not exist
     */
    InputStream getStream(BlobOption... options) throws BlobStoreException;
}
