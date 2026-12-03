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
package org.xwiki.component.embed;

import jakarta.inject.Inject;
import jakarta.inject.Named;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.xwiki.component.TestRole;
import org.xwiki.component.annotation.ComponentDescriptorFactory;
import org.xwiki.component.descriptor.ComponentDescriptor;
import org.xwiki.component.descriptor.DefaultComponentDescriptor;
import org.xwiki.component.manager.ComponentLookupException;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Validate the injection of fields hidden by a field with the same name in a subclass.
 *
 * @version $Id$
 */
class HiddenFieldInjectionTest
{
    private final TestRole defaultRole = new TestRole()
    {
    };

    private final TestRole otherRole = new TestRole()
    {
    };

    private EmbeddableComponentManager componentManager;

    public abstract static class AbstractComponent
    {
        @Inject
        private TestRole role;

        @Inject
        private TestRole caseRole;

        TestRole getSuperRole()
        {
            return this.role;
        }

        TestRole getSuperCaseRole()
        {
            return this.caseRole;
        }
    }

    public static class HidingComponent extends AbstractComponent
    {
        @Inject
        @Named("other")
        private TestRole role;

        @Inject
        @Named("other")
        private TestRole caserole;

        TestRole getRole()
        {
            return this.role;
        }

        TestRole getCaseRole()
        {
            return this.caserole;
        }
    }

    public abstract static class AbstractMissingComponent
    {
        @Inject
        @Named("missing")
        private TestRole role;
    }

    public static class HidingMissingComponent extends AbstractMissingComponent
    {
        @Inject
        private TestRole role;
    }

    @BeforeEach
    void beforeEach() throws Exception
    {
        this.componentManager = new EmbeddableComponentManager();
        registerRole("default", this.defaultRole);
        registerRole("other", this.otherRole);
    }

    @Test
    void injectHiddenFields() throws Exception
    {
        register(HidingComponent.class);

        HidingComponent component = this.componentManager.getInstance(HidingComponent.class);

        assertSame(this.otherRole, component.getRole());
        assertSame(this.defaultRole, component.getSuperRole());
    }

    @Test
    void injectFieldsWithNamesDifferingInCase() throws Exception
    {
        register(HidingComponent.class);

        HidingComponent component = this.componentManager.getInstance(HidingComponent.class);

        assertSame(this.otherRole, component.getCaseRole());
        assertSame(this.defaultRole, component.getSuperCaseRole());
    }

    @Test
    void failWhenHiddenDependencyIsMissing() throws Exception
    {
        register(HidingMissingComponent.class);

        assertThrows(ComponentLookupException.class,
            () -> this.componentManager.getInstance(HidingMissingComponent.class));
    }

    private <T> void register(Class<T> componentClass) throws Exception
    {
        for (ComponentDescriptor<T> descriptor : new ComponentDescriptorFactory()
            .createComponentDescriptors(componentClass, componentClass)) {
            this.componentManager.registerComponent(descriptor);
        }
    }

    private void registerRole(String hint, TestRole instance) throws Exception
    {
        DefaultComponentDescriptor<TestRole> descriptor = new DefaultComponentDescriptor<>();
        descriptor.setRoleType(TestRole.class);
        descriptor.setRoleHint(hint);
        this.componentManager.registerComponent(descriptor, instance);
    }
}
