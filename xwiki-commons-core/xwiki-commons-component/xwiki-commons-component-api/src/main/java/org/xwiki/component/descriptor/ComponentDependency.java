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
package org.xwiki.component.descriptor;

import java.lang.reflect.Field;

import org.xwiki.stability.Unstable;

/**
 * Represents a component dependency.
 *
 * @param <T> the type of the component role
 * @version $Id$
 * @since 1.7M1
 */
public interface ComponentDependency<T> extends ComponentRole<T>
{
    /**
     * @return the name of the injection point (can be the name of the field for field injection or the name of the
     *     method for method injection
     */
    String getName();

    /**
     * @return an array of hints used when the mapping type is a collection or map so that only component
     *     implementations matching passed hints are injected
     */
    String[] getHints();

    /**
     * The field to inject. A field hidden by a field with the same name in a subclass is still injected, so the name
     * alone doesn't always identify the field.
     *
     * @return the field to inject, or {@code null} when the dependency isn't bound to a field, in which case the
     *     first field named {@link #getName()} in the class hierarchy of the component is injected
     * @since 19.0.0RC1
     * @since 18.10.1
     */
    @Unstable
    default Field getField()
    {
        return null;
    }

    // deprecated

    /**
     * @return the class of the type for the injection (java.lang.String, java.util.List, etc)
     * @deprecated since 4.0M1 use {@link #getRoleType()} instead
     */
    @Deprecated(since = "4.0M1")
    Class<?> getMappingType();
}
