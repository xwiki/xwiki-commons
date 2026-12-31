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
package org.xwiki.extension.repository.xwiki.internal;

import java.io.IOException;
import java.io.InputStream;
import java.io.StringWriter;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;

import javax.xml.bind.JAXBException;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import javax.xml.transform.stream.StreamSource;

import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.exception.ExceptionUtils;
import org.apache.http.Consts;
import org.apache.http.HttpHost;
import org.apache.http.HttpStatus;
import org.apache.http.client.AuthCache;
import org.apache.http.client.methods.CloseableHttpResponse;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.client.methods.HttpPost;
import org.apache.http.client.methods.HttpUriRequest;
import org.apache.http.client.protocol.HttpClientContext;
import org.apache.http.entity.ContentType;
import org.apache.http.entity.StringEntity;
import org.apache.http.impl.auth.BasicScheme;
import org.apache.http.impl.client.BasicAuthCache;
import org.apache.http.impl.client.CloseableHttpClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.xwiki.extension.Extension;
import org.xwiki.extension.ExtensionDependency;
import org.xwiki.extension.ExtensionId;
import org.xwiki.extension.ExtensionLicenseManager;
import org.xwiki.extension.ExtensionNotFoundException;
import org.xwiki.extension.ResolveException;
import org.xwiki.extension.internal.ExtensionFactory;
import org.xwiki.extension.rating.ExtensionRating;
import org.xwiki.extension.repository.AbstractExtensionRepository;
import org.xwiki.extension.repository.DefaultExtensionRepositoryDescriptor;
import org.xwiki.extension.repository.ExtensionRepositoryDescriptor;
import org.xwiki.extension.repository.http.internal.HttpClientFactory;
import org.xwiki.extension.repository.rating.RatableExtensionRepository;
import org.xwiki.extension.repository.result.CollectionIterableResult;
import org.xwiki.extension.repository.result.IterableResult;
import org.xwiki.extension.repository.search.AdvancedSearchable;
import org.xwiki.extension.repository.search.SearchException;
import org.xwiki.extension.repository.xwiki.model.jaxb.COMPARISON;
import org.xwiki.extension.repository.xwiki.model.jaxb.ExtensionQuery;
import org.xwiki.extension.repository.xwiki.model.jaxb.ExtensionVersion;
import org.xwiki.extension.repository.xwiki.model.jaxb.ExtensionVersionSummary;
import org.xwiki.extension.repository.xwiki.model.jaxb.ExtensionVersions;
import org.xwiki.extension.repository.xwiki.model.jaxb.ExtensionsSearchResult;
import org.xwiki.extension.repository.xwiki.model.jaxb.Filter;
import org.xwiki.extension.repository.xwiki.model.jaxb.ORDER;
import org.xwiki.extension.repository.xwiki.model.jaxb.ObjectFactory;
import org.xwiki.extension.repository.xwiki.model.jaxb.Repository;
import org.xwiki.extension.repository.xwiki.model.jaxb.SortClause;
import org.xwiki.extension.version.Version;
import org.xwiki.extension.version.VersionConstraint;
import org.xwiki.extension.version.internal.DefaultVersion;
import org.xwiki.extension.version.internal.VersionUtils;
import org.xwiki.repository.Resources;
import org.xwiki.repository.UriBuilder;
import org.xwiki.xml.stax.StAXUtils;

/**
 * @version $Id$
 * @since 4.0M1
 */
@SuppressWarnings("checkstyle:ClassFanOutComplexity")
public class XWikiExtensionRepository extends AbstractExtensionRepository
    implements AdvancedSearchable, RatableExtensionRepository
{
    /**
     * The version {@code 1.0} of the repository REST protocol.
     */
    public static final Version VERSION10 = new DefaultVersion(Resources.VERSION10);

    /**
     * The version {@code 1.1} of the repository REST protocol.
     */
    public static final Version VERSION11 = new DefaultVersion(Resources.VERSION11);

    private static final Logger LOGGER = LoggerFactory.getLogger(XWikiExtensionRepository.class);

    private static final ObjectFactory EXTENSION_OBJECT_FACTORY = new ObjectFactory();

    private static final String PROPERTY_AUTH_USER = "auth.user";

    private static final String HEADER_ACCEPT = "Accept";

    private static final String MEDIA_TYPE_XML = "application/xml";

    private static final String ERROR_BUILD_REST_URL = "Failed to build REST URL";

    private static final String ERROR_INVALID_ANSWER = "Invalid answer [%s] from the server when requesting [%s]";

    private static final String ERROR_SEARCH_PATTERN = "Failed to search extensions based on pattern [%s]";

    private final transient XWikiExtensionRepositoryFactory repositoryFactory;

    private final transient ExtensionLicenseManager licenseManager;

    private final transient HttpClientFactory httpClientFactory;

    private final transient ExtensionFactory factory;

    private final transient UriBuilder rootUriBuider;

    private final transient UriBuilder extensionVersionUriBuider;

    private final transient UriBuilder extensionVersionFileUriBuider;

    private final transient UriBuilder extensionVersionsUriBuider;

    private final transient UriBuilder searchUriBuider;

    private HttpClientContext localContext;

    private Version repositoryVersion;

    private boolean filterable;

    private boolean sortable;

    /**
     * @param repositoryDescriptor the description of the repository to connect to
     * @param repositoryFactory the factory used to create the JAXB marshaller and unmarshaller for the REST protocol
     * @param licenseManager the manager used to resolve the licenses of the resolved extensions
     * @param httpClientFactory the factory used to create the HTTP client talking to the remote repository
     * @param factory the factory used to create the various extension related objects
     * @throws Exception if the repository descriptor URI is invalid
     */
    public XWikiExtensionRepository(ExtensionRepositoryDescriptor repositoryDescriptor,
        XWikiExtensionRepositoryFactory repositoryFactory, ExtensionLicenseManager licenseManager,
        HttpClientFactory httpClientFactory, ExtensionFactory factory) throws Exception
    {
        super(repositoryDescriptor.getURI().getPath().endsWith("/")
            ? new DefaultExtensionRepositoryDescriptor(repositoryDescriptor.getId(), repositoryDescriptor.getType(),
                new URI(StringUtils.chop(repositoryDescriptor.getURI().toString())),
                repositoryDescriptor.getProperties())
            : repositoryDescriptor);

        this.repositoryFactory = repositoryFactory;
        this.licenseManager = licenseManager;
        this.httpClientFactory = httpClientFactory;
        this.factory = factory;

        // Uri builders
        this.rootUriBuider = createUriBuilder(Resources.ENTRYPOINT);
        this.extensionVersionUriBuider = createUriBuilder(Resources.EXTENSION_VERSION);
        this.extensionVersionFileUriBuider = createUriBuilder(Resources.EXTENSION_VERSION_FILE);
        this.extensionVersionsUriBuider = createUriBuilder(Resources.EXTENSION_VERSIONS);
        this.searchUriBuider = createUriBuilder(Resources.SEARCH);

        // Setup preemptive authentication
        if (getDescriptor().getProperty(PROPERTY_AUTH_USER) != null) {
            // Create AuthCache instance
            AuthCache authCache = new BasicAuthCache();
            // Generate BASIC scheme object and add it to the local
            // auth cache
            BasicScheme basicAuth = new BasicScheme();
            authCache.put(new HttpHost(getDescriptor().getURI().getHost(), getDescriptor().getURI().getPort(),
                getDescriptor().getURI().getScheme()), basicAuth);

            // Add AuthCache to the execution context
            this.localContext = HttpClientContext.create();
            this.localContext.setAuthCache(authCache);
        }
    }

    /**
     * Check what is supported by the remote repository.
     */
    private void initRepositoryFeatures()
    {
        if (this.repositoryVersion == null) {
            // Default features

            this.repositoryVersion = new DefaultVersion(Resources.VERSION10);
            this.filterable = false;
            this.sortable = false;

            // Get remote features

            CloseableHttpResponse response;
            try {
                response = getRESTResource(this.rootUriBuider);
            } catch (IOException e) {
                // Assume it's a 1.0 repository
                return;
            }

            try {
                Repository repository = getRESTObject(response);

                this.repositoryVersion = new DefaultVersion(repository.getVersion());
                this.filterable = repository.isFilterable() == Boolean.TRUE;
                this.sortable = repository.isSortable() == Boolean.TRUE;
            } catch (Exception e) {
                LOGGER.error("Failed to get repository features", e);
            }
        }
    }

    /**
     * @return the version of the protocol supported by the repository
     */
    public Version getRepositoryVersion()
    {
        initRepositoryFeatures();

        return this.repositoryVersion;
    }

    @Override
    public boolean isFilterable()
    {
        initRepositoryFeatures();

        return this.filterable;
    }

    @Override
    public boolean isSortable()
    {
        initRepositoryFeatures();

        return this.sortable;
    }

    protected UriBuilder getExtensionFileUriBuider()
    {
        return this.extensionVersionFileUriBuider;
    }

    private void closeBadResponse(CloseableHttpResponse response)
    {
        // We only log the failed close to not swallow the failed request
        IOUtils.closeQuietly(response,
            e -> LOGGER.warn("Failed to close the response: [{}]", ExceptionUtils.getRootCauseMessage(e)));
    }

    protected CloseableHttpResponse getRESTResource(UriBuilder builder, Object... values) throws IOException
    {
        String url;
        try {
            url = builder.build(values).toString();
        } catch (Exception e) {
            throw new IOException(ERROR_BUILD_REST_URL, e);
        }

        HttpGet getMethod = new HttpGet(url);
        getMethod.addHeader(HEADER_ACCEPT, MEDIA_TYPE_XML);

        CloseableHttpResponse response = getResponse(getMethod);

        if (response.getStatusLine().getStatusCode() != HttpStatus.SC_OK) {
            if (response.getStatusLine().getStatusCode() == HttpStatus.SC_NOT_FOUND) {
                // Close the response since it's not going to be returned
                closeBadResponse(response);

                throw new ResourceNotFoundException(
                    String.format("Resource with URI [%s] does not exist", getMethod.getURI()));
            } else {
                // Close the response since it's not going to be returned
                closeBadResponse(response);

                throw new IOException(String.format(ERROR_INVALID_ANSWER,
                    response.getStatusLine().getStatusCode(), getMethod.getURI()));
            }
        }

        return response;
    }

    protected CloseableHttpResponse postRESTResource(UriBuilder builder, String content, Object... values)
        throws IOException
    {
        String url;
        try {
            url = builder.build(values).toString();
        } catch (Exception e) {
            throw new IOException(ERROR_BUILD_REST_URL, e);
        }

        HttpPost postMethod = new HttpPost(url);
        postMethod.addHeader(HEADER_ACCEPT, MEDIA_TYPE_XML);

        StringEntity entity =
            new StringEntity(content, ContentType.create(ContentType.APPLICATION_XML.getMimeType(), Consts.UTF_8));
        postMethod.setEntity(entity);

        CloseableHttpResponse response = getResponse(postMethod);

        if (response.getStatusLine().getStatusCode() != HttpStatus.SC_OK) {
            // Close the response since it's not going to be returned
            closeBadResponse(response);

            throw new IOException(String.format(ERROR_INVALID_ANSWER,
                response.getStatusLine().getStatusCode(), postMethod.getURI()));
        }

        return response;
    }

    private CloseableHttpResponse getResponse(HttpUriRequest method) throws IOException
    {
        CloseableHttpResponse response;
        try {
            CloseableHttpClient httpClient = this.httpClientFactory
                .createClient(getDescriptor().getProperty(PROPERTY_AUTH_USER),
                    getDescriptor().getProperty("auth.password"));
            if (this.localContext != null) {
                response = httpClient.execute(method, this.localContext);
            } else {
                response = httpClient.execute(method);
            }
        } catch (Exception e) {
            throw new IOException(String.format("Failed to request [%s]", method.getURI()), e);
        }
        return response;
    }

    protected Object getRESTObject(UriBuilder builder, Object... values)
        throws IllegalStateException, IOException, JAXBException, XMLStreamException
    {
        return getRESTObject(getRESTResource(builder, values));
    }

    protected Object postRESTObject(UriBuilder builder, Object restObject, Object... values)
        throws IllegalStateException, IOException, JAXBException, XMLStreamException
    {
        StringWriter writer = new StringWriter();
        this.repositoryFactory.createMarshaller().marshal(restObject, writer);

        return getRESTObject(postRESTResource(builder, writer.toString(), values));
    }

    @SuppressWarnings("checkstyle:NestedTryDepth")
    protected <T> T getRESTObject(CloseableHttpResponse response)
        throws IllegalStateException, IOException, JAXBException, XMLStreamException
    {
        try (response) {
            try (InputStream inputStream = response.getEntity().getContent()) {
                // Get a safe XML reader
                XMLStreamReader xmlReader = StAXUtils.getXMLStreamReader(new StreamSource(inputStream));

                try {
                    return (T) this.repositoryFactory.createUnmarshaller().unmarshal(xmlReader);
                } finally {
                    xmlReader.close();
                }
            }
        }
    }

    private UriBuilder createUriBuilder(String path)
    {
        return new UriBuilder(getDescriptor().getURI(), path);
    }

    // ExtensionRepository

    @Override
    public Extension resolve(ExtensionId extensionId) throws ResolveException
    {
        try {
            return resolve(extensionId.getId(), extensionId.getVersion());
        } catch (ResourceNotFoundException e) {
            throw new ExtensionNotFoundException("Could not find extension [%s]".formatted(extensionId), e);
        } catch (Exception e) {
            throw new ResolveException(
                "Failed to create extension object for extension [%s]".formatted(extensionId), e);
        }
    }

    private Extension resolve(String id, Version version)
        throws IllegalStateException, IOException, JAXBException, XMLStreamException
    {
        return new XWikiExtension(this, getRESTExtensionVersion(id, version != null ? version.getValue() : null),
            this.licenseManager, this.factory);
    }

    private ExtensionVersion getRESTExtensionVersion(String id, String version)
        throws IllegalStateException, IOException, JAXBException, XMLStreamException
    {
        // A blank id or version leads to the URL of another resource (e.g. the list of versions when the version is
        // empty), and no extension can match it anyway
        if (StringUtils.isBlank(id) || StringUtils.isBlank(version)) {
            throw new ResourceNotFoundException(
                "An extension must have an id and a version but got id [%s] and version [%s]".formatted(id, version));
        }

        return (ExtensionVersion) getRESTObject(this.extensionVersionUriBuider, id, version);
    }

    @Override
    public Extension resolve(ExtensionDependency extensionDependency) throws ResolveException
    {
        try {
            Version version =
                resolveVersionConstraint(extensionDependency.getId(), extensionDependency.getVersionConstraint());

            return resolve(extensionDependency.getId(), version);
        } catch (ResourceNotFoundException e) {
            throw new ExtensionNotFoundException(
                "Could not find any extension to match dependency [%s]".formatted(extensionDependency), e);
        } catch (Exception e) {
            throw new ResolveException(
                "Failed to create extension object for extension dependency [%s]".formatted(extensionDependency), e);
        }
    }

    private Version resolveVersionConstraint(String id, VersionConstraint versionConstraint) throws ResolveException
    {
        // Single version
        if (versionConstraint.getVersion() != null) {
            return versionConstraint.getVersion();
        }

        // Strict version
        Version strictVersion = VersionUtils.getStrictVersion(versionConstraint.getRanges());
        if (strictVersion != null) {
            return strictVersion;
        }

        // Ranges
        ExtensionVersions versions = resolveExtensionVersions(id, versionConstraint, 0, -1, false);
        if (versions.getExtensionVersionSummaries().isEmpty()) {
            throw new ExtensionNotFoundException(
                "Can't find any version with id [%s] matching version constraint [%s]".formatted(id,
                    versionConstraint));
        }

        return new DefaultVersion(versions.getExtensionVersionSummaries()
            .get(versions.getExtensionVersionSummaries().size() - 1).getVersion());
    }

    private ExtensionVersions resolveExtensionVersions(String id, VersionConstraint constraint, int offset, int nb,
        boolean requireTotalHits) throws ResolveException
    {
        UriBuilder builder = this.extensionVersionsUriBuider.clone();

        builder.queryParam(Resources.QPARAM_LIST_REQUIRETOTALHITS, requireTotalHits);
        builder.queryParam(Resources.QPARAM_LIST_START, offset);
        builder.queryParam(Resources.QPARAM_LIST_NUMBER, nb);
        if (constraint != null) {
            builder.queryParam(Resources.QPARAM_VERSIONS_RANGES, constraint.getValue());
        }

        try {
            return (ExtensionVersions) getRESTObject(builder, id);
        } catch (ResourceNotFoundException e) {
            throw new ExtensionNotFoundException("Could not find extension with id [%s]".formatted(id), e);
        } catch (Exception e) {
            throw new ResolveException("Failed to find version for extension id [%s]".formatted(id), e);
        }
    }

    @Override
    public IterableResult<Version> resolveVersions(String id, int offset, int nb) throws ResolveException
    {
        ExtensionVersions restExtensions = resolveExtensionVersions(id, null, offset, nb, true);

        List<Version> versions = new ArrayList<>(restExtensions.getExtensionVersionSummaries().size());
        for (ExtensionVersionSummary restExtension : restExtensions.getExtensionVersionSummaries()) {
            versions.add(new DefaultVersion(restExtension.getVersion()));
        }

        return new CollectionIterableResult<>(restExtensions.getTotalHits(), restExtensions.getOffset(), versions);
    }

    // Searchable

    @Override
    public IterableResult<Extension> search(String pattern, int offset, int nb) throws SearchException
    {
        UriBuilder builder = this.searchUriBuider.clone();

        builder.queryParam(Resources.QPARAM_LIST_START, offset);
        builder.queryParam(Resources.QPARAM_LIST_NUMBER, nb);
        if (pattern != null) {
            builder.queryParam(Resources.QPARAM_SEARCH_QUERY, pattern);
        }

        ExtensionsSearchResult restExtensions;
        try {
            restExtensions = (ExtensionsSearchResult) getRESTObject(builder);
        } catch (Exception e) {
            throw new SearchException(ERROR_SEARCH_PATTERN.formatted(pattern), e);
        }

        return toSearchResult(restExtensions);
    }

    @Override
    public IterableResult<Extension> search(org.xwiki.extension.repository.search.ExtensionQuery query)
        throws SearchException
    {
        if (getRepositoryVersion().equals(VERSION10)) {
            return search(query.getQuery(), query.getOffset(), query.getLimit());
        }

        UriBuilder builder = this.searchUriBuider.clone();

        ExtensionQuery restQuery = EXTENSION_OBJECT_FACTORY.createExtensionQuery();

        restQuery.setQuery(query.getQuery());
        restQuery.setOffset(query.getOffset());
        restQuery.setLimit(query.getLimit());
        for (org.xwiki.extension.repository.search.ExtensionQuery.Filter filter : query.getFilters()) {
            Filter restFilter = EXTENSION_OBJECT_FACTORY.createFilter();
            restFilter.setField(filter.getField());
            restFilter.setValueString(filter.getValue().toString());
            restFilter.setComparison(COMPARISON.fromValue(filter.getComparison().name()));
            restQuery.getFilters().add(restFilter);
        }
        for (org.xwiki.extension.repository.search.ExtensionQuery.SortClause sortClause : query.getSortClauses()) {
            SortClause restSortClause = EXTENSION_OBJECT_FACTORY.createSortClause();
            restSortClause.setField(sortClause.getField());
            restSortClause.setOrder(ORDER.fromValue(sortClause.getOrder().name()));
            restQuery.getSortClauses().add(restSortClause);
        }

        ExtensionsSearchResult restExtensions;
        try {
            restExtensions = (ExtensionsSearchResult) postRESTObject(builder, restQuery);
        } catch (Exception e) {
            throw new SearchException(ERROR_SEARCH_PATTERN.formatted(query.getQuery()), e);
        }

        return toSearchResult(restExtensions);
    }

    private IterableResult<Extension> toSearchResult(ExtensionsSearchResult restExtensions)
    {
        List<Extension> extensions = new ArrayList<>(restExtensions.getExtensions().size());
        for (ExtensionVersion restExtension : restExtensions.getExtensions()) {
            // The search index of the remote repository can be out of sync with the actual extensions and return an
            // incomplete extension: skip it instead of failing the whole search
            if (StringUtils.isBlank(restExtension.getId()) || StringUtils.isBlank(restExtension.getVersion())) {
                LOGGER.warn("Skipping the extension with id [{}] and version [{}] returned by the search in repository"
                    + " [{}]: an extension must have an id and a version", restExtension.getId(),
                    restExtension.getVersion(), getDescriptor());
            } else {
                extensions.add(new XWikiExtension(this, restExtension, this.licenseManager, this.factory));
            }
        }

        return new CollectionIterableResult<>(restExtensions.getTotalHits(), restExtensions.getOffset(), extensions);
    }

    // Ratable

    @Override
    public ExtensionRating getRating(ExtensionId extensionId) throws ResolveException
    {
        return getRating(extensionId.getId(), extensionId.getVersion());
    }

    @Override
    public ExtensionRating getRating(String extensionId, Version extensionVersion) throws ResolveException
    {
        return getRating(extensionId, extensionVersion.getValue());
    }

    @Override
    public ExtensionRating getRating(String extensionId, String extensionVersion) throws ResolveException
    {
        try {
            return new XWikiExtension(this, getRESTExtensionVersion(extensionId, extensionVersion),
                this.licenseManager, this.factory).getRating();
        } catch (ResourceNotFoundException e) {
            throw new ExtensionNotFoundException(
                "Could not find extension with id [%s] and version [%s]".formatted(extensionId, extensionVersion), e);
        } catch (Exception e) {
            throw new ResolveException(
                "Failed to create extension object for extension [%s:%s]".formatted(extensionId, extensionVersion), e);
        }
    }
}
