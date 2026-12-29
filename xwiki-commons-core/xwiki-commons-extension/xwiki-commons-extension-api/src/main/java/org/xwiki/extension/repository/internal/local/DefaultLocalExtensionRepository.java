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
import java.net.URI;
import java.util.Collection;
import java.util.Collections;
import java.util.Map;

import javax.inject.Inject;
import javax.inject.Singleton;

import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.xwiki.component.annotation.Component;
import org.xwiki.component.manager.ComponentLookupException;
import org.xwiki.component.manager.ComponentManager;
import org.xwiki.component.phase.Initializable;
import org.xwiki.component.phase.InitializationException;
import org.xwiki.environment.Environment;
import org.xwiki.extension.Extension;
import org.xwiki.extension.ExtensionId;
import org.xwiki.extension.LocalExtension;
import org.xwiki.extension.ResolveException;
import org.xwiki.extension.repository.DefaultExtensionRepositoryDescriptor;
import org.xwiki.extension.repository.LocalExtensionRepository;
import org.xwiki.extension.repository.LocalExtensionRepositoryException;
import org.xwiki.extension.repository.internal.AbstractCachedExtensionRepository;
import org.xwiki.store.blob.Blob;
import org.xwiki.store.blob.BlobPath;
import org.xwiki.store.blob.BlobStore;
import org.xwiki.store.blob.BlobStoreException;
import org.xwiki.store.blob.BlobStoreManager;

/**
 * Default implementation of {@link LocalExtensionRepository}.
 *
 * @version $Id$
 * @since 4.0M1
 */
@Component
@Singleton
// TODO: make it threadsafe bulletproofs
@SuppressWarnings("checkstyle:ClassFanOutComplexity")
public class DefaultLocalExtensionRepository extends AbstractCachedExtensionRepository<DefaultLocalExtension>
    implements LocalExtensionRepository, Initializable
{
    /**
     * The name of the blob store used to store local extensions.
     */
    public static final String STORE_NAME = "extension/repository";

    private static final String ID = "local";

    /**
     * Used to manipulate filesystem repository storage.
     */
    protected transient LocalExtensionStorage storage;

    /**
     * The logger to log.
     */
    @Inject
    private transient Logger logger;

    /**
     * The component manager.
     */
    @Inject
    private transient ComponentManager componentManager;

    @Inject
    private transient BlobStoreManager blobStoreManager;

    @Inject
    private transient Environment environment;

    private transient LocalExtensionFileResolver fileResolver;

    /**
     * Make the repository ignore features.
     */
    public DefaultLocalExtensionRepository()
    {
        super(true);
    }

    @Override
    public void initialize() throws InitializationException
    {
        this.fileResolver =
            new LocalExtensionFileResolver(new File(this.environment.getTemporaryDirectory(), STORE_NAME));

        try {
            BlobStore blobStore = this.blobStoreManager.getBlobStore(STORE_NAME);

            this.storage = new LocalExtensionStorage(this, blobStore, this.fileResolver, this.componentManager);

            URI storeURI = blobStore.getBlob(BlobPath.root()).toURI();
            setDescriptor(new DefaultExtensionRepositoryDescriptor(ID, ID, storeURI));
        } catch (ComponentLookupException | BlobStoreException e) {
            throw new InitializationException("Failed to initialize local extension storage", e);
        }

        try {
            this.storage.loadExtensions();
        } catch (IOException e) {
            throw new InitializationException("Failed to load extensions", e);
        }
    }

    /**
     * Register a new local extension.
     *
     * @param localExtension the new local extension
     */
    protected void addLocalExtension(DefaultLocalExtension localExtension)
    {
        addCachedExtension(localExtension);
    }

    // LocalRepository

    @Override
    public LocalExtension getLocalExtension(ExtensionId extensionId)
    {
        return this.extensions.get(extensionId);
    }

    @Override
    public Collection<LocalExtension> getLocalExtensions()
    {
        return Collections.<LocalExtension>unmodifiableCollection(this.extensions.values());
    }

    @Override
    public Collection<LocalExtension> getLocalExtensionVersions(String id)
    {
        Collection<DefaultLocalExtension> versions = this.extensionsVersions.get(id);

        return versions != null ? Collections.<LocalExtension>unmodifiableCollection(versions)
            : Collections.<LocalExtension>emptyList();
    }

    /**
     * Create a new local extension from a remote extension.
     *
     * @param extension the extension to copy
     * @return the new local extension
     * @throws BlobStoreException if any error occurs while creating the local extension blob
     */
    private DefaultLocalExtension createExtension(Extension extension) throws BlobStoreException
    {
        DefaultLocalExtension localExtension = new DefaultLocalExtension(this, extension);

        if (StringUtils.isNotEmpty(localExtension.getType())) {
            Blob blob = this.storage.getNewExtensionBlob(localExtension.getId(), localExtension.getType());
            localExtension.setBlob(blob, this.fileResolver);
            // Another version of that file might have been stored previously (removed extension, SNAPSHOT)
            this.fileResolver.invalidate(blob.getPath());
        }

        return localExtension;
    }

    @Override
    public int countExtensions()
    {
        return this.extensions.size();
    }

    @Override
    public LocalExtension storeExtension(Extension extension) throws LocalExtensionRepositoryException
    {
        DefaultLocalExtension localExtension = this.extensions.get(extension.getId());

        if (localExtension == null) {
            try {
                localExtension = createExtension(extension);

                // Store the extension file if any
                DefaultLocalExtensionFile extensionFile = localExtension.getFile();
                if (extensionFile != null) {
                    extensionFile.getBlob().writeFromStream(extension.getFile().openStream());
                }

                // Store the extension descriptor
                this.storage.saveDescriptor(localExtension);

                // Cache extension
                addLocalExtension(localExtension);
            } catch (Exception e) {
                // TODO: clean

                throw new LocalExtensionRepositoryException("Failed to save extension [" + extension + "] descriptor",
                    e);
            }
        } else {
            throw new LocalExtensionRepositoryException(
                "Extension [" + extension + "] already exists in local repository");
        }

        return localExtension;
    }

    // Synchronized to make sure that the last written descriptor is the most recent one
    @Override
    public synchronized void setProperties(LocalExtension localExtension, Map<String, Object> properties)
        throws LocalExtensionRepositoryException
    {
        DefaultLocalExtension extension = this.extensions.get(localExtension.getId());

        if (extension != null) {
            extension.setProperties(properties);
            try {
                this.storage.saveDescriptor(extension);
            } catch (Exception e) {
                throw new LocalExtensionRepositoryException(
                    "Failed to save descriptor for extension [" + localExtension + "]", e);
            }
        }
    }

    /**
     * Update the memory with the current state of an extension in the storage, which might have been modified by
     * another member of the cluster. Nothing is written in the storage.
     *
     * @param extensionId the identifier of the extension to reload
     * @return the up to date extension, or null if it does not exist (anymore) in the storage
     * @throws LocalExtensionRepositoryException when failing to read the extension
     * @since 19.0.0RC1
     */
    public synchronized LocalExtension reloadExtension(ExtensionId extensionId) throws LocalExtensionRepositoryException
    {
        DefaultLocalExtension currentExtension = this.extensions.get(extensionId);

        DefaultLocalExtension storedExtension;
        try {
            storedExtension = this.storage.loadExtension(extensionId,
                currentExtension != null ? currentExtension.getDescriptorBlob() : null);
        } catch (Exception e) {
            throw new LocalExtensionRepositoryException("Failed to reload extension [" + extensionId + "]", e);
        }

        if (storedExtension == null) {
            if (currentExtension != null) {
                removeFromMemory(currentExtension);
            }

            return null;
        }

        if (currentExtension == null) {
            addLocalExtension(storedExtension);

            return storedExtension;
        }

        // Only the properties of a stored extension can change. Keep the same instance since it might be referenced (by
        // the corresponding installed extension for example).
        currentExtension.setProperties(storedExtension.getProperties());

        return currentExtension;
    }

    private void removeFromMemory(DefaultLocalExtension localExtension)
    {
        removeCachedExtension(localExtension);

        if (localExtension.getFile() != null) {
            this.fileResolver.invalidate(localExtension.getFile().getBlob().getPath());
        }
    }

    @Override
    public void removeExtension(LocalExtension extension) throws ResolveException
    {
        DefaultLocalExtension localExtension = resolve(extension.getId());

        try {
            this.storage.removeExtension(localExtension);
        } catch (IOException e) {
            // Should not happen if the local extension exists

            this.logger.error("Failed to remove extension [{}]", extension, e);
        }

        // Remove the extension from the caches
        removeFromMemory(localExtension);
    }
}
