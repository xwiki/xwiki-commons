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

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import javax.xml.bind.Unmarshaller;
import javax.xml.stream.XMLStreamReader;

import org.apache.http.HttpEntity;
import org.apache.http.HttpStatus;
import org.apache.http.StatusLine;
import org.apache.http.client.methods.CloseableHttpResponse;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.impl.client.CloseableHttpClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.xwiki.extension.DefaultExtensionDependency;
import org.xwiki.extension.Extension;
import org.xwiki.extension.ExtensionId;
import org.xwiki.extension.ExtensionLicenseManager;
import org.xwiki.extension.ExtensionNotFoundException;
import org.xwiki.extension.internal.ExtensionFactory;
import org.xwiki.extension.repository.ExtensionRepositoryDescriptor;
import org.xwiki.extension.repository.http.internal.HttpClientFactory;
import org.xwiki.extension.repository.result.IterableResult;
import org.xwiki.extension.repository.xwiki.model.jaxb.ExtensionVersion;
import org.xwiki.extension.repository.xwiki.model.jaxb.ExtensionVersionSummary;
import org.xwiki.extension.repository.xwiki.model.jaxb.ExtensionVersions;
import org.xwiki.extension.repository.xwiki.model.jaxb.ExtensionsSearchResult;
import org.xwiki.extension.version.Version;
import org.xwiki.extension.version.internal.DefaultVersion;
import org.xwiki.extension.version.internal.DefaultVersionConstraint;
import org.xwiki.test.LogLevel;
import org.xwiki.test.junit5.LogCaptureExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link XWikiExtensionRepository}.
 *
 * @version $Id$
 */
class XWikiExtensionRepositoryTest
{
    /**
     * The object being tested.
     */
    private XWikiExtensionRepository repository;

    private Unmarshaller unmarshaller = mock(Unmarshaller.class);

    @RegisterExtension
    private LogCaptureExtension logCapture = new LogCaptureExtension(LogLevel.WARN);

    @BeforeEach
    void setUp() throws Exception
    {
        ExtensionRepositoryDescriptor repositoryDescriptor = mock(ExtensionRepositoryDescriptor.class);
        when(repositoryDescriptor.getURI()).thenReturn(new URI("http://extensions.xwiki.org/xwiki/rest"));
        when(repositoryDescriptor.toString()).thenReturn("descriptor");

        XWikiExtensionRepositoryFactory repositoryFactory = mock(XWikiExtensionRepositoryFactory.class);
        when(repositoryFactory.createUnmarshaller()).thenReturn(this.unmarshaller);

        // Simulate a call to the remote URL through HttpClient and a valid answer
        HttpEntity httpEntity = mock(HttpEntity.class);
        when(httpEntity.getContent()).thenReturn(new ByteArrayInputStream("any content".getBytes()));
        StatusLine statusLine = mock(StatusLine.class);
        when(statusLine.getStatusCode()).thenReturn(HttpStatus.SC_OK);
        CloseableHttpResponse response = mock(CloseableHttpResponse.class);
        when(response.getStatusLine()).thenReturn(statusLine);
        when(response.getEntity()).thenReturn(httpEntity);
        CloseableHttpClient httpClient = mock(CloseableHttpClient.class);
        when(httpClient.execute(any(HttpGet.class))).thenReturn(response);
        HttpClientFactory httpClientFactory = mock(HttpClientFactory.class);
        when(httpClientFactory.createClient(null, null)).thenReturn(httpClient);
        ExtensionFactory extensionFactory = new ExtensionFactory();

        this.repository = new XWikiExtensionRepository(repositoryDescriptor, repositoryFactory,
            mock(ExtensionLicenseManager.class), httpClientFactory, extensionFactory);
    }

    @Test
    void resolveVersions() throws Exception
    {
        ExtensionVersionSummary v1 = mock(ExtensionVersionSummary.class);
        when(v1.getVersion()).thenReturn("1.3");

        ExtensionVersionSummary v2 = mock(ExtensionVersionSummary.class);
        when(v2.getVersion()).thenReturn("2.4.1");

        List<ExtensionVersionSummary> versionSummaries = Arrays.asList(v1, v2);
        ExtensionVersions restVersions = mock(ExtensionVersions.class);
        when(this.unmarshaller.unmarshal(any(XMLStreamReader.class))).thenReturn(restVersions);
        when(restVersions.getExtensionVersionSummaries()).thenReturn(versionSummaries);
        when(restVersions.getOffset()).thenReturn(5);
        when(restVersions.getTotalHits()).thenReturn(7);

        IterableResult<Version> result = this.repository.resolveVersions("foo", 0, -1);
        // The result must take the offset and total hits number from the REST response.
        assertEquals(5, result.getOffset());
        assertEquals(7, result.getTotalHits());
        List<Version> versions = new ArrayList<>();
        result.forEach(versions::add);
        assertEquals(Arrays.asList(new DefaultVersion("1.3"), new DefaultVersion("2.4.1")), versions);
    }

    @Test
    void searchSkipsExtensionsWithoutIdOrVersion() throws Exception
    {
        ExtensionsSearchResult restResult = new ExtensionsSearchResult();
        restResult.setOffset(0);
        restResult.setTotalHits(4);
        restResult.getExtensions().add(createRestExtension("valid1", "1.0"));
        restResult.getExtensions().add(createRestExtension("noversion", null));
        restResult.getExtensions().add(createRestExtension(null, "2.0"));
        restResult.getExtensions().add(createRestExtension("valid2", "3.0"));
        when(this.unmarshaller.unmarshal(any(XMLStreamReader.class))).thenReturn(restResult);

        IterableResult<Extension> result = this.repository.search("", 0, 4);

        assertEquals(0, result.getOffset());
        assertEquals(4, result.getTotalHits());
        List<ExtensionId> ids = new ArrayList<>();
        result.forEach(extension -> ids.add(extension.getId()));
        assertEquals(List.of(new ExtensionId("valid1", "1.0"), new ExtensionId("valid2", "3.0")), ids);

        assertEquals(2, this.logCapture.size());
        assertEquals("Skipping the extension with id [noversion] and version [null] returned by the search in"
            + " repository [descriptor]: an extension must have an id and a version", this.logCapture.getMessage(0));
        assertEquals("Skipping the extension with id [null] and version [2.0] returned by the search in"
            + " repository [descriptor]: an extension must have an id and a version", this.logCapture.getMessage(1));
    }

    @Test
    void resolve() throws Exception
    {
        when(this.unmarshaller.unmarshal(any(XMLStreamReader.class))).thenReturn(createRestExtension("foo", "1.0"));

        ExtensionId extensionId = new ExtensionId("foo", "1.0");
        assertEquals(extensionId, this.repository.resolve(extensionId).getId());
    }

    @ParameterizedTest
    @CsvSource({
        "foo, ''",
        "foo, ' '",
        "'', 1.0",
        "' ', 1.0"
    })
    void resolveWithBlankIdOrVersion(String id, String version) throws Exception
    {
        // The remote repository answers with the list of versions when the version is empty.
        when(this.unmarshaller.unmarshal(any(XMLStreamReader.class))).thenReturn(new ExtensionVersions());

        ExtensionId extensionId = new ExtensionId(id, version);
        assertThrows(ExtensionNotFoundException.class, () -> this.repository.resolve(extensionId));
        DefaultExtensionDependency dependency =
            new DefaultExtensionDependency(id, new DefaultVersionConstraint(version));
        assertThrows(ExtensionNotFoundException.class, () -> this.repository.resolve(dependency));
        assertThrows(ExtensionNotFoundException.class, () -> this.repository.getRating(id, version));
    }

    @Test
    void resolveWithNullVersion()
    {
        ExtensionId extensionId = new ExtensionId("foo", (Version) null);
        assertThrows(ExtensionNotFoundException.class, () -> this.repository.resolve(extensionId));
    }

    private ExtensionVersion createRestExtension(String id, String version)
    {
        ExtensionVersion restExtension = new ExtensionVersion();
        restExtension.setId(id);
        restExtension.setVersion(version);
        restExtension.setType("jar");

        return restExtension;
    }
}
