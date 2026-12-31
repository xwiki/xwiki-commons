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
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import jakarta.inject.Provider;

import org.apache.commons.lang3.builder.HashCodeBuilder;
import org.xwiki.component.util.DefaultParameterizedType;
import org.xwiki.component.util.ReflectionUtils;
import org.xwiki.stability.Unstable;

/**
 * Default implementation of {@link ComponentDependency}.
 *
 * @param <T> the type of the component role
 * @version $Id$
 * @since 1.7M1
 */
public class DefaultComponentDependency<T> extends DefaultComponentRole<T> implements ComponentDependency<T>
{
    private static final Set<Class<?>> SPECIAL_ROLES =
        Set.of(List.class, Collection.class, Map.class, javax.inject.Provider.class, Provider.class);

    /**
     * @see #getName()
     */
    private String name;

    /**
     * @see #getHints()
     */
    private String[] hints;

    /**
     * @see #getField()
     */
    private Field field;

    /**
     * Default constructor.
     */
    public DefaultComponentDependency()
    {
    }

    /**
     * Create a new DefaultComponentDependency by cloning the provided {@link ComponentDependency}.
     *
     * @param dependency the component dependency to clone
     * @since 3.4M1
     */
    public DefaultComponentDependency(ComponentDependency<T> dependency)
    {
        super(dependency);

        setName(dependency.getName());
        setField(dependency.getField());
        if (dependency.getHints() != null) {
            setHints(dependency.getHints().clone());
        }
    }

    @Override
    public String getName()
    {
        return this.name;
    }

    @Override
    public String[] getHints()
    {
        return this.hints;
    }

    @Override
    public Field getField()
    {
        return this.field;
    }

    /**
     * @param field the field to inject, see {@link #getField()}
     * @since 19.0.0RC1
     * @since 18.10.1
     */
    @Unstable
    public void setField(Field field)
    {
        this.field = field;
    }

    /**
     * @param name the name of the injection point (can be the name of the field for field injection or the name of
     *     the method for method injection
     */
    public void setName(String name)
    {
        this.name = name;
    }

    /**
     * @param hints a list of hints used when the mapping type is a collection or map so that only component
     *     implementations matching passed hints are injected
     */
    public void setHints(String[] hints)
    {
        this.hints = hints;
    }

    /**
     * {@inheritDoc}
     *
     * @since 3.3M1
     */
    @Override
    public boolean equals(Object object)
    {
        boolean result;

        // See http://www.technofundo.com/tech/java/equalhash.html for the detail of
        // this algorithm.
        if (this == object) {
            result = true;
        } else {
            if (object == null || object.getClass() != getClass()) {
                result = false;
            } else {
                // object must be ComponentDependency at this point
                result = equals((ComponentDependency) object);
            }
        }
        return result;
    }

    /**
     * @param dependency the dependency to compare to
     * @return true if the passed dependency is equals to the current instance or false otherwise
     */
    private boolean equals(ComponentDependency<?> dependency)
    {
        return super.equals(dependency) && Objects.equals(getName(), dependency.getName())
            && Arrays.equals(getHints(), dependency.getHints()) && Objects.equals(getField(), dependency.getField());
    }

    /**
     * {@inheritDoc}
     *
     * @since 3.3M1
     */
    @Override
    public int hashCode()
    {
        HashCodeBuilder builder = new HashCodeBuilder();

        builder.appendSuper(super.hashCode());

        builder.append(getRoleType());
        builder.append(getName());
        builder.append(getHints());
        builder.append(getField());

        return builder.toHashCode();
    }

    // deprecated

    /**
     * @deprecated use {@link #getRoleType()} instead
     */
    @Override
    @Deprecated(since = "4.0M1")
    public Class<?> getMappingType()
    {
        return ReflectionUtils.getTypeClass(getRoleType());
    }

    /**
     * @param mappingType the class of the type for the injection (java.lang.String, java.util.List, etc)
     * @deprecated since 4.0M1 use {@link #setRoleType(java.lang.reflect.Type)} instead
     */
    @Deprecated(since = "4.0M1")
    public void setMappingType(Class<?> mappingType)
    {
        if (getRoleType() instanceof ParameterizedType parameterizedType) {
            setRoleType(new DefaultParameterizedType(parameterizedType.getOwnerType(), mappingType,
                parameterizedType.getActualTypeArguments()));
        } else {
            setRoleType(mappingType);
        }
    }

    @Override
    public Class<T> getRole()
    {
        Class mapping = getMappingType();

        if (isSpecialRole(mapping)) {
            return ReflectionUtils.getTypeClass(ReflectionUtils.getLastTypeGenericArgument(getRoleType()));
        } else {
            return mapping;
        }
    }

    @Override
    public void setRole(Class<T> role)
    {
        Class mapping = getMappingType();

        if (isSpecialRole(mapping)) {
            Type ownerType;
            Class<?> rawType;
            if (getRoleType() instanceof ParameterizedType parameterizedType) {
                ownerType = parameterizedType.getOwnerType();
                rawType = (Class<?>) parameterizedType.getRawType();
            } else {
                ownerType = null;
                rawType = mapping;
            }

            setRoleType(new DefaultParameterizedType(ownerType, rawType, role));
        } else {
            super.setRoleType(role);
        }
    }

    private boolean isSpecialRole(Class<?> mapping)
    {
        // The mapping is null when the role type is not set yet, which immutable sets do not accept
        return mapping != null && SPECIAL_ROLES.contains(mapping);
    }
}
