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
package org.xwiki.tool.spoon.injecthiding;

import javax.inject.Inject;

import org.slf4j.Logger;
import org.xwiki.tool.spoon.inject.ComponentInterface;

public abstract class AbstractInjectingComponent
{
    @Inject
    private ComponentInterface component;

    @Inject
    private Logger logger;

    // Deliberately unused and not injected: the Spoon check under test must not report the injected field of the
    // subclass that has the same name.
    @SuppressWarnings("java:S1068")
    private String name;
}
