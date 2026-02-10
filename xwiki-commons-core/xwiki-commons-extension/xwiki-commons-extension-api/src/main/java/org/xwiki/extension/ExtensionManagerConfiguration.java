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
package org.xwiki.extension;

import java.io.File;
import java.util.Collection;

import org.xwiki.component.annotation.Role;
import org.xwiki.extension.repository.ExtensionRepositoryDescriptor;
import org.xwiki.extension.repository.ExtensionRepositoryId;
import org.xwiki.extension.version.VersionConstraint;

/**
 * Provide some general extension manager configuration.
 *
 * @version $Id$
 * @since 4.0M1
 */
@Role
public interface ExtensionManagerConfiguration
{
    /**
     * The default interval between two extension indexing. The default is 1h.
     */
    int DEFAULT_INDEX_INTERVAL = 60 * 60;

    /**
     * The local folder where to store the extensions. Only taken into account when use filesystem blob stored.
     * 
     * @return the folder containing the local extensions
     * @see org.xwiki.extension.repository.LocalExtensionRepository
     */
    File getLocalRepository();

    /**
     * @return the configured repositories
     * @deprecated use {@link #getExtensionRepositoryDescriptors()} instead
     */
    @Deprecated(since = "4.3M1")
    Collection<ExtensionRepositoryId> getRepositories();

    /**
     * @return the configured repositories
     * @since 4.3M1
     */
    Collection<ExtensionRepositoryDescriptor> getExtensionRepositoryDescriptors();

    /**
     * @return the user agent to declare when communication with external services (generally repositories)
     */
    String getUserAgent();

    /**
     * @return true if XWiki should try to get more informations about the core extensions using the repositories
     * @since 8.3RC1
     */
    default boolean resolveCoreExtensions()
    {
        return true;
    }

    /**
     * @param id the identifier of the extension
     * @param defaultVersion the version of the extension
     * @return the recommended version or null if there is no specifically recommended version (including a recommended
     *         verison equals to the default one)
     * @since 9.6
     */
    default VersionConstraint getRecomendedVersionConstraint(String id, VersionConstraint defaultVersion)
    {
        return null;
    }

    /**
     * @param id the identifier of the extension
     * @return the recommended version or null if none could be found
     * @since 9.8RC1
     */
    default VersionConstraint getRecomendedVersionConstraint(String id)
    {
        return null;
    }

    /**
     * @param dependency the dependency
     * @return true if the the extension dependency should be ignored (like those which are part of the JDK or known to
     *         cause problems while not being needed)
     * @since 11.10.4
     * @since 12.2
     */
    default boolean isIgnoredDependency(ExtensionDependency dependency)
    {
        return false;
    }

    /**
     * @return the number of seconds between two extension indexing
     * @since 12.10
     */
    default int getIndexInterval()
    {
        return DEFAULT_INDEX_INTERVAL;
    }
}
