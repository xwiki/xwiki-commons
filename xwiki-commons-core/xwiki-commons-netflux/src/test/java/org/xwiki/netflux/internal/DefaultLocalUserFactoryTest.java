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
package org.xwiki.netflux.internal;

import jakarta.websocket.Session;

import org.junit.jupiter.api.Test;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link DefaultLocalUserFactory}.
 *
 * @version $Id$
 */
@ComponentTest
class DefaultLocalUserFactoryTest
{
    @InjectMockComponents
    private DefaultLocalUserFactory factory;

    private LocalUser createLocalUser(String sessionId)
    {
        Session session = mock();
        when(session.getId()).thenReturn(sessionId);

        LocalUser user = this.factory.createLocalUser(session);

        assertSame(session, user.getSession());

        return user;
    }

    @Test
    void createLocalUserWithShortId()
    {
        assertEquals("_______________________________a", createLocalUser("a").getName());
    }

    @Test
    void createLocalUserWithLongId()
    {
        String id = "0123456789abcdef0123456789abcdef0123";

        assertEquals(id, createLocalUser(id).getName());
    }
}
