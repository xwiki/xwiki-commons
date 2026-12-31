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

import java.util.List;

import org.junit.jupiter.api.Test;
import org.xwiki.component.util.DefaultParameterizedType;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Unit tests for {@link DefaultComponentDependency}.
 *
 * @version $Id$
 */
class DefaultComponentDependencyTest
{
    private interface Role
    {
    }

    private interface OtherRole
    {
    }

    @Test
    void getRoleWhenNoRoleType()
    {
        assertNull(new DefaultComponentDependency<Role>().getRole());
    }

    @Test
    void setRoleWhenNoRoleType()
    {
        DefaultComponentDependency<Role> dependency = new DefaultComponentDependency<>();

        dependency.setRole(Role.class);

        assertEquals(Role.class, dependency.getRoleType());
        assertEquals(Role.class, dependency.getRole());
    }

    @Test
    void setRoleWhenSpecialRole()
    {
        DefaultComponentDependency<OtherRole> dependency = new DefaultComponentDependency<>();
        dependency.setRoleType(new DefaultParameterizedType(null, List.class, Role.class));

        dependency.setRole(OtherRole.class);

        assertEquals(new DefaultParameterizedType(null, List.class, OtherRole.class), dependency.getRoleType());
        assertEquals(OtherRole.class, dependency.getRole());
    }
}
