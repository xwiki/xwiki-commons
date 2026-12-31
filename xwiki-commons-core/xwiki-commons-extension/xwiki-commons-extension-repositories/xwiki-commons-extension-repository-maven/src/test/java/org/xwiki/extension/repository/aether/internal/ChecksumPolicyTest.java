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
package org.xwiki.extension.repository.aether.internal;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import org.apache.commons.codec.digest.DigestUtils;
import org.apache.commons.io.IOUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.xwiki.extension.Extension;
import org.xwiki.extension.ExtensionId;
import org.xwiki.extension.repository.DefaultExtensionRepositoryDescriptor;
import org.xwiki.test.LogLevel;
import org.xwiki.test.annotation.AllComponents;
import org.xwiki.test.junit5.LogCaptureExtension;
import org.xwiki.test.junit5.XWikiTempDir;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;

import com.github.tomakehurst.wiremock.client.WireMock;
import com.github.tomakehurst.wiremock.junit5.WireMockRuntimeInfo;
import com.github.tomakehurst.wiremock.junit5.WireMockTest;

import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.ok;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlMatching;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Validate how the checksum policy of a Maven repository is applied.
 *
 * @version $Id$
 */
@AllComponents
@ComponentTest
@WireMockTest
class ChecksumPolicyTest
{
    private static final String BASE_PATH = "groupid/artifactid/1.0/artifactid-1.0";

    private static final String POM = """
        <project>
          <modelVersion>4.0.0</modelVersion>
          <groupId>groupid</groupId>
          <artifactId>artifactid</artifactId>
          <version>1.0</version>
        </project>
        """;

    private static final String CONTENT = "content";

    private static final String WARNING = "Could not validate integrity of download from ";

    @RegisterExtension
    private LogCaptureExtension logCapture = new LogCaptureExtension(LogLevel.WARN);

    @InjectMockComponents
    private AetherExtensionRepositoryFactory repositoryFactory;

    @XWikiTempDir
    private File repositoryDirectory;

    private String download(URI uri, Map<String, String> properties) throws Exception
    {
        Extension extension =
            this.repositoryFactory.createRepository(new DefaultExtensionRepositoryDescriptor("id", "maven", uri,
                properties)).resolve(new ExtensionId("groupid:artifactid", "1.0"));

        try (InputStream stream = extension.getFile().openStream()) {
            return IOUtils.toString(stream, StandardCharsets.UTF_8);
        }
    }

    private URI createFileRepository() throws IOException
    {
        Path pom = this.repositoryDirectory.toPath().resolve(BASE_PATH + ".pom");
        Files.createDirectories(pom.getParent());
        Files.writeString(pom, POM);
        Files.writeString(pom.resolveSibling("artifactid-1.0.jar"), CONTENT);

        return this.repositoryDirectory.toURI();
    }

    /**
     * Create a repository in which the checksum of the pom is right and the one of the jar is wrong.
     */
    private URI createHTTPRepository(WireMockRuntimeInfo wmRuntimeInfo)
    {
        WireMock wireMock = wmRuntimeInfo.getWireMock();
        wireMock.register(get(anyUrl()).atPriority(10).willReturn(WireMock.notFound()));
        wireMock.register(get(urlEqualTo("/" + BASE_PATH + ".pom")).willReturn(ok(POM)));
        wireMock.register(get(urlEqualTo("/" + BASE_PATH + ".pom.sha1")).willReturn(ok(DigestUtils.sha1Hex(POM))));
        wireMock.register(get(urlEqualTo("/" + BASE_PATH + ".jar")).willReturn(ok(CONTENT)));
        wireMock.register(get(urlEqualTo("/" + BASE_PATH + ".jar.sha1")).willReturn(ok(DigestUtils.sha1Hex("other"))));

        return URI.create(wmRuntimeInfo.getHttpBaseUrl());
    }

    @Test
    void fileRepositoryIgnoresChecksumsByDefault() throws Exception
    {
        // The absence of any warning is validated by the log capture
        assertEquals(CONTENT, download(createFileRepository(), Map.of()));
    }

    @Test
    void fileRepositoryWithWarnPolicy() throws Exception
    {
        assertEquals(CONTENT, download(createFileRepository(), Map.of("checksumPolicy", "warn")));

        assertEquals(2, this.logCapture.size());
        assertTrue(this.logCapture.getMessage(0).startsWith(WARNING));
        assertTrue(this.logCapture.getMessage(1).startsWith(WARNING));
    }

    @Test
    void remoteRepositoryWarnsByDefault(WireMockRuntimeInfo wmRuntimeInfo) throws Exception
    {
        assertEquals(CONTENT, download(createHTTPRepository(wmRuntimeInfo), Map.of()));

        assertEquals(1, this.logCapture.size());
        assertTrue(this.logCapture.getMessage(0).startsWith(WARNING));
    }

    @Test
    void remoteRepositoryWithIgnorePolicy(WireMockRuntimeInfo wmRuntimeInfo) throws Exception
    {
        assertEquals(CONTENT, download(createHTTPRepository(wmRuntimeInfo), Map.of("checksumPolicy", "ignore")));

        wmRuntimeInfo.getWireMock().verifyThat(0, getRequestedFor(urlMatching(".*\\.sha1")));
    }

    @Test
    void remoteRepositoryWithFailPolicy(WireMockRuntimeInfo wmRuntimeInfo)
    {
        URI uri = createHTTPRepository(wmRuntimeInfo);
        Map<String, String> properties = Map.of("checksumPolicy", "fail");

        IOException exception = assertThrows(IOException.class, () -> download(uri, properties));

        assertEquals("Failed to download file for artifact [groupid:artifactid:jar:1.0]", exception.getMessage());
    }
}
