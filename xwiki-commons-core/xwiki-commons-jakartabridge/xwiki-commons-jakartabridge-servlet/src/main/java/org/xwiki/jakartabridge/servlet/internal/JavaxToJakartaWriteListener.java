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
package org.xwiki.jakartabridge.servlet.internal;

import java.io.IOException;

import javax.servlet.WriteListener;

import org.xwiki.jakartabridge.internal.AbstractJavaxToJakartaWrapper;
import org.xwiki.stability.SuppressForbidden;

/**
 * @version $Id$
 * @since 17.0.0RC1
 */
// This bridge class converts between javax.servlet and jakarta.servlet types.
@SuppressForbidden
public class JavaxToJakartaWriteListener extends AbstractJavaxToJakartaWrapper<jakarta.servlet.WriteListener>
    implements WriteListener
{
    /**
     * @param jakarta the wrapped version
     */
    public JavaxToJakartaWriteListener(jakarta.servlet.WriteListener jakarta)
    {
        super(jakarta);
    }

    @Override
    public void onWritePossible() throws IOException
    {
        this.jakarta.onWritePossible();
    }

    @Override
    public void onError(Throwable t)
    {
        this.jakarta.onError(t);
    }
}
