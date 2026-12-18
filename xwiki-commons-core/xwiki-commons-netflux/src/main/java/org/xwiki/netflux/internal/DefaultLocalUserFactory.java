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

import jakarta.inject.Singleton;
import jakarta.websocket.Session;

import org.apache.commons.lang3.StringUtils;
import org.xwiki.component.annotation.Component;

/**
 * Default implementation of {@link LocalUserFactory}.
 * <p>
 * Use the session id as user id.
 * <p>
 * The user id is left padded to be at least {@value #MINIMUM_ID_LENGTH} characters long since the chainpad-netflux
 * client ignores shorter participant ids (they are considered to be bots).
 * 
 * @version $Id$
 * @since 17.10.1
 * @since 18.0.0RC1
 */
@Component
@Singleton
public class DefaultLocalUserFactory implements LocalUserFactory
{
    /**
     * The minimum length of a user id: the chainpad-netflux client ignores shorter participant ids.
     */
    private static final int MINIMUM_ID_LENGTH = 32;

    // Left padding keeps padded ids distinct as long as they don't start with the padding character (session ids
    // don't, and an id prefix configured by the administrator, like the remote observation id, is unlikely to).
    private static final char ID_PADDING = '_';

    @Override
    public LocalUser createLocalUser(Session session)
    {
        return new LocalUser(session, StringUtils.leftPad(getId(session), MINIMUM_ID_LENGTH, ID_PADDING));
    }

    /**
     * @param session the WebSocket session
     * @return the user id, before padding
     */
    protected String getId(Session session)
    {
        return session.getId();
    }
}
