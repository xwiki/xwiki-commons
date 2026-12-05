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

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import javax.inject.Inject;

import jakarta.inject.Provider;

import org.apache.commons.lang3.exception.ExceptionUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.mockito.InOrder;
import org.slf4j.Logger;
import org.xwiki.component.RoleImpl;
import org.xwiki.component.TestRole;
import org.xwiki.component.annotation.DisposePriority;
import org.xwiki.component.descriptor.ComponentDependency;
import org.xwiki.component.descriptor.ComponentDescriptor;
import org.xwiki.component.descriptor.ComponentInstantiationStrategy;
import org.xwiki.component.descriptor.DefaultComponentDependency;
import org.xwiki.component.descriptor.DefaultComponentDescriptor;
import org.xwiki.component.manager.ComponentEventManager;
import org.xwiki.component.manager.ComponentLookupException;
import org.xwiki.component.manager.ComponentManager;
import org.xwiki.component.manager.ComponentRepositoryException;
import org.xwiki.component.phase.Disposable;
import org.xwiki.component.phase.Initializable;
import org.xwiki.component.phase.InitializationException;
import org.xwiki.component.util.DefaultParameterizedType;
import org.xwiki.test.LogLevel;
import org.xwiki.test.junit5.LogCaptureExtension;

import ch.qos.logback.classic.Level;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

/**
 * Unit tests for {@link EmbeddableComponentManager}.
 *
 * @version $Id$
 * @since 2.0M1
 */
class EmbeddableComponentManagerTest
{
    @RegisterExtension
    private LogCaptureExtension logCapture = new LogCaptureExtension(LogLevel.INFO);

    public static class CycleRoleImpl implements TestRole
    {
        @Inject
        private TestRole recursion;
    }

    public static class OtherRoleImpl implements TestRole
    {
    }

    public static class FailingRoleImpl implements TestRole, Initializable
    {
        @Override
        public void initialize() throws InitializationException
        {
            throw new InitializationException("fail");
        }
    }

    private static String lastDisposedComponent;

    public static class InitializableRoleImpl implements TestRole, Initializable
    {
        private boolean initialized = false;

        @Override
        public void initialize()
        {
            this.initialized = true;
        }

        public boolean isInitialized()
        {
            return this.initialized;
        }
    }

    public static class DisposableRoleImpl implements TestRole, Disposable
    {
        private boolean finalized = false;

        @Override
        public void dispose()
        {
            this.finalized = true;
            lastDisposedComponent = "DisposableRoleImpl";
        }

        public boolean isFinalized()
        {
            return this.finalized;
        }
    }

    @DisposePriority(2000)
    public static class DisposableWithPriorityRoleImpl implements TestRole, Disposable
    {
        private boolean finalized = false;

        @Override
        public void dispose()
        {
            this.finalized = true;
            lastDisposedComponent = "DisposableWithPriorityRoleImpl";
        }

        public boolean isFinalized()
        {
            return this.finalized;
        }
    }

    public static class LoggingRoleImpl implements TestRole
    {
        private Logger logger;

        public Logger getLogger()
        {
            return this.logger;
        }
    }

    @Test
    void lookupThisComponentManager() throws ComponentLookupException
    {
        EmbeddableComponentManager ecm = new EmbeddableComponentManager();

        assertSame(ecm.getInstance(ComponentManager.class), ecm);
    }

    @Test
    void getComponentDescriptorList() throws Exception
    {
        EmbeddableComponentManager ecm = new EmbeddableComponentManager();

        DefaultComponentDescriptor<TestRole> d1 = new DefaultComponentDescriptor<>();
        d1.setRoleType(TestRole.class);
        d1.setRoleHint("hint1");
        ecm.registerComponent(d1);

        DefaultComponentDescriptor<TestRole> d2 = new DefaultComponentDescriptor<>();
        d2.setRoleType(TestRole.class);
        d2.setRoleHint("hint2");
        ecm.registerComponent(d2);

        List<ComponentDescriptor<TestRole>> cds = ecm.getComponentDescriptorList(TestRole.class);
        assertEquals(2, cds.size());
        assertTrue(cds.contains(d1));
        assertTrue(cds.contains(d2));
    }

    @Test
    void getComponentDescriptorListInParent() throws Exception
    {
        EmbeddableComponentManager ecm = new EmbeddableComponentManager();
        ecm.setParent(createParentComponentManager());

        List<ComponentDescriptor<TestRole>> cds = ecm.getComponentDescriptorList((Type) TestRole.class);
        assertEquals(1, cds.size());
    }

    @Test
    void getComponentDescriptorInParent() throws Exception
    {
        EmbeddableComponentManager ecm = new EmbeddableComponentManager();
        ecm.setParent(createParentComponentManager("somehint"));

        ComponentDescriptor<TestRole> cd = ecm.getComponentDescriptor(TestRole.class, "somehint");
        assertNotNull(cd);
        assertEquals(RoleImpl.class, cd.getImplementation());
    }

    @Test
    void getComponentDescriptorWhenSomeComponentsInParent() throws Exception
    {
        EmbeddableComponentManager ecm = new EmbeddableComponentManager();
        ecm.setParent(createParentComponentManager());

        // Register a component with the same Role and Hint as in the parent
        DefaultComponentDescriptor<TestRole> cd1 = new DefaultComponentDescriptor<>();
        cd1.setRoleType(TestRole.class);
        cd1.setImplementation(RoleImpl.class);
        TestRole roleImpl = new RoleImpl();
        ecm.registerComponent(cd1, roleImpl);

        // Register a component with the same Role as in the parent but with a different hint
        DefaultComponentDescriptor<TestRole> cd2 = new DefaultComponentDescriptor<>();
        cd2.setRoleType(TestRole.class);
        cd2.setRoleHint("hint");
        cd2.setImplementation(RoleImpl.class);
        ecm.registerComponent(cd2);

        // Verify that the components are found
        // Note: We find only 2 components since 2 components are registered with the same Role and Hint.

        List<ComponentDescriptor<TestRole>> descriptors = ecm.getComponentDescriptorList(TestRole.class);
        assertEquals(2, descriptors.size());
    }

    @Test
    void registerComponentOverExistingOne() throws Exception
    {
        EmbeddableComponentManager ecm = new EmbeddableComponentManager();

        DefaultComponentDescriptor<TestRole> d1 = new DefaultComponentDescriptor<>();
        d1.setRoleType(TestRole.class);
        d1.setImplementation(RoleImpl.class);
        ecm.registerComponent(d1);

        Object instance = ecm.getInstance(TestRole.class);
        assertSame(RoleImpl.class, instance.getClass());

        DefaultComponentDescriptor<TestRole> d2 = new DefaultComponentDescriptor<>();
        d2.setRoleType(TestRole.class);
        d2.setImplementation(OtherRoleImpl.class);
        ecm.registerComponent(d2);

        instance = ecm.getInstance(TestRole.class);
        assertSame(OtherRoleImpl.class, instance.getClass());
    }

    @Test
    void registerComponentInstance() throws Exception
    {
        EmbeddableComponentManager ecm = new EmbeddableComponentManager();

        DefaultComponentDescriptor<TestRole> d1 = new DefaultComponentDescriptor<>();
        d1.setRoleType(TestRole.class);
        d1.setImplementation(RoleImpl.class);
        TestRole instance = new RoleImpl();
        ecm.registerComponent(d1, instance);

        assertSame(instance, ecm.getInstance(TestRole.class));
    }

    @Test
    void unregisterComponent() throws Exception
    {
        EmbeddableComponentManager ecm = new EmbeddableComponentManager();

        DefaultComponentDescriptor<TestRole> d1 = new DefaultComponentDescriptor<>();
        d1.setRoleType(TestRole.class);
        d1.setImplementation(RoleImpl.class);
        ecm.registerComponent(d1);

        // Verify that the component is properly registered
        assertSame(RoleImpl.class, ecm.getInstance(TestRole.class).getClass());

        ecm.unregisterComponent(d1.getRoleType(), d1.getRoleHint());

        // Verify that the component is not registered anymore
        assertThrows(ComponentLookupException.class, () -> {
            ecm.getInstance(d1.getRoleType());
        });
        // The exception message doesn't matter. All we need to know is that the component descriptor
        // doesn't exist anymore.
    }

    @Test
    void getInstanceWhenComponentInParent() throws Exception
    {
        EmbeddableComponentManager ecm = new EmbeddableComponentManager();
        ecm.setParent(createParentComponentManager());

        TestRole instance = ecm.getInstance(TestRole.class);
        assertNotNull(instance);
    }

    @Test
    void getInstanceListAndMapWhenSameTypeAndHintAndHintPriorityThanParent() throws Exception
    {
        EmbeddableComponentManager ecm = new EmbeddableComponentManager();
        ecm.setParent(createParentComponentManager());

        // Register a component with the same type, hint and hint priority as in the parent
        DefaultComponentDescriptor<TestRole> cd1 = new DefaultComponentDescriptor<>();
        cd1.setRoleType(TestRole.class);
        cd1.setImplementation(RoleImpl.class);
        TestRole roleInstance = new RoleImpl();
        ecm.registerComponent(cd1, roleInstance);

        List<TestRole> instanceList = ecm.getInstanceList(TestRole.class);
        assertEquals(List.of(roleInstance), instanceList);

        Map<String, TestRole> instances = ecm.getInstanceMap(TestRole.class);
        assertEquals(1, instances.size());
        assertSame(roleInstance, instances.get("default"));
    }

    @Test
    void getInstanceListAndMapWhenSameTypeAndHintAndLowerHintPriorityThanParent() throws Exception
    {
        ComponentManager parentcm = createParentComponentManager();
        TestRole parentInstance = parentcm.getInstance(TestRole.class);

        EmbeddableComponentManager ecm = new EmbeddableComponentManager();
        ecm.setParent(parentcm);

        // Register a component with the same type, hint as in the parent but lower hint priority
        DefaultComponentDescriptor<TestRole> cd1 = new DefaultComponentDescriptor<>();
        cd1.setRoleType(TestRole.class);
        cd1.setImplementation(RoleImpl.class);
        cd1.setRoleHintPriority(ComponentDescriptor.DEFAULT_PRIORITY + 1);
        TestRole roleInstance = new RoleImpl();
        ecm.registerComponent(cd1, roleInstance);

        List<TestRole> instanceList = ecm.getInstanceList(TestRole.class);
        assertEquals(List.of(parentInstance), instanceList);

        Map<String, TestRole> instances = ecm.getInstanceMap(TestRole.class);
        assertEquals(1, instances.size());
        assertSame(parentInstance, instances.get("default"));
    }

    @Test
    void getInstanceListAndMapWhenSameTypeAndHintPriorityThanParent() throws Exception
    {
        ComponentManager parentcm = createParentComponentManager();
        TestRole parentInstance = parentcm.getInstance(TestRole.class);

        EmbeddableComponentManager ecm = new EmbeddableComponentManager();
        ecm.setParent(parentcm);

        // Register a component with the same type, hint as in the parent but lower hint priority
        DefaultComponentDescriptor<TestRole> cd1 = new DefaultComponentDescriptor<>();
        cd1.setRoleType(TestRole.class);
        cd1.setRoleHint("hint1");
        cd1.setImplementation(RoleImpl.class);
        TestRole roleInstance = new RoleImpl();
        ecm.registerComponent(cd1, roleInstance);

        List<TestRole> instanceList = ecm.getInstanceList(TestRole.class);
        assertEquals(List.of(roleInstance, parentInstance), instanceList);

        Map<String, TestRole> instances = ecm.getInstanceMap(TestRole.class);
        assertEquals(2, instances.size());
        assertSame(roleInstance, instances.get("hint1"));
        assertSame(parentInstance, instances.get("default"));
    }

    @Test
    void getInstanceListAndMapWhenSameTypeAndLowerHintPriorityThanParent() throws Exception
    {
        ComponentManager parentcm = createParentComponentManager();
        TestRole parentInstance = parentcm.getInstance(TestRole.class);

        EmbeddableComponentManager ecm = new EmbeddableComponentManager();
        ecm.setParent(parentcm);

        // Register a component with the same type, hint as in the parent but lower hint priority
        DefaultComponentDescriptor<TestRole> cd1 = new DefaultComponentDescriptor<>();
        cd1.setRoleType(TestRole.class);
        cd1.setRoleHint("hint1");
        cd1.setImplementation(RoleImpl.class);
        cd1.setRoleTypePriority(ComponentDescriptor.DEFAULT_PRIORITY + 1);
        TestRole roleInstance = new RoleImpl();
        ecm.registerComponent(cd1, roleInstance);

        List<TestRole> instanceList = ecm.getInstanceList(TestRole.class);
        assertEquals(List.of(parentInstance, roleInstance), instanceList);

        Map<String, TestRole> instances = ecm.getInstanceMap(TestRole.class);
        assertEquals(2, instances.size());
        assertSame(roleInstance, instances.get("hint1"));
        assertSame(parentInstance, instances.get("default"));
    }

    @Test
    void getInstanceListAndMapWithoutTypePriorities() throws Exception
    {
        EmbeddableComponentManager ecm = new EmbeddableComponentManager();

        DefaultComponentDescriptor<TestRole> cd1 = new DefaultComponentDescriptor<>();
        cd1.setRoleType(TestRole.class);
        cd1.setRoleHint("hint1");
        cd1.setImplementation(RoleImpl.class);
        TestRole roleImpl1 = new RoleImpl();
        ecm.registerComponent(cd1, roleImpl1);

        DefaultComponentDescriptor<TestRole> cd2 = new DefaultComponentDescriptor<>();
        cd2.setRoleType(TestRole.class);
        cd2.setRoleHint("hint2");
        cd2.setImplementation(RoleImpl.class);
        ecm.registerComponent(cd2);
        TestRole roleImpl2 = new RoleImpl();
        ecm.registerComponent(cd2, roleImpl2);

        DefaultComponentDescriptor<TestRole> cd3 = new DefaultComponentDescriptor<>();
        cd3.setRoleType(TestRole.class);
        cd3.setRoleHint("hint3");
        cd3.setImplementation(RoleImpl.class);
        ecm.registerComponent(cd3);
        TestRole roleImpl3 = new RoleImpl();
        ecm.registerComponent(cd3, roleImpl3);

        List<TestRole> instanceList = ecm.getInstanceList(TestRole.class);
        assertEquals(List.of(roleImpl1, roleImpl2, roleImpl3), instanceList);

        Map<String, TestRole> instances = ecm.getInstanceMap(TestRole.class);
        assertEquals(3, instances.size());
        assertSame(roleImpl1, instances.get("hint1"));
        assertSame(roleImpl2, instances.get("hint2"));
        assertSame(roleImpl3, instances.get("hint3"));
    }

    @Test
    void getInstanceListAndMapWithTypePriorities() throws Exception
    {
        EmbeddableComponentManager ecm = new EmbeddableComponentManager();

        DefaultComponentDescriptor<TestRole> cd1 = new DefaultComponentDescriptor<>();
        cd1.setRoleType(TestRole.class);
        cd1.setRoleHint("hint1");
        cd1.setRoleTypePriority(3);
        cd1.setImplementation(RoleImpl.class);
        TestRole roleImpl1 = new RoleImpl();
        ecm.registerComponent(cd1, roleImpl1);

        DefaultComponentDescriptor<TestRole> cd2 = new DefaultComponentDescriptor<>();
        cd2.setRoleType(TestRole.class);
        cd2.setRoleHint("hint2");
        cd2.setRoleTypePriority(1);
        cd2.setImplementation(RoleImpl.class);
        ecm.registerComponent(cd2);
        TestRole roleImpl2 = new RoleImpl();
        ecm.registerComponent(cd2, roleImpl2);

        DefaultComponentDescriptor<TestRole> cd3 = new DefaultComponentDescriptor<>();
        cd3.setRoleType(TestRole.class);
        cd3.setRoleHint("hint3");
        cd3.setRoleTypePriority(2);
        cd3.setImplementation(RoleImpl.class);
        ecm.registerComponent(cd3);
        TestRole roleImpl3 = new RoleImpl();
        ecm.registerComponent(cd3, roleImpl3);

        List<TestRole> instanceList = ecm.getInstanceList(TestRole.class);
        assertEquals(List.of(roleImpl2, roleImpl3, roleImpl1), instanceList);

        Map<String, TestRole> instances = ecm.getInstanceMap(TestRole.class);
        assertEquals(3, instances.size());
        assertSame(roleImpl2, instances.get("hint2"));
        assertSame(roleImpl3, instances.get("hint3"));
        assertSame(roleImpl1, instances.get("hint1"));
    }

    @Test
    void getInstanceListAndMapWhenFailingComponent() throws Exception
    {
        EmbeddableComponentManager ecm = new EmbeddableComponentManager();

        DefaultComponentDescriptor<TestRole> cd1 = new DefaultComponentDescriptor<>();
        cd1.setRoleType(TestRole.class);
        cd1.setRoleHint("hint1");
        cd1.setImplementation(RoleImpl.class);
        ecm.registerComponent(cd1);

        List<TestRole> instanceList = ecm.getInstanceList(TestRole.class);
        assertEquals(1, instanceList.size());
        assertSame(RoleImpl.class, instanceList.get(0).getClass());

        Map<String, TestRole> instanceMap = ecm.getInstanceMap(TestRole.class);
        assertEquals(1, instanceMap.size());
        assertSame(RoleImpl.class, instanceMap.get("hint1").getClass());

        // Register a component which fail to initialize but is not mandatory
        DefaultComponentDescriptor<TestRole> cd2 = new DefaultComponentDescriptor<>();
        cd2.setRoleType(TestRole.class);
        cd2.setRoleHint("hint2");
        cd2.setImplementation(FailingRoleImpl.class);
        ecm.registerComponent(cd2);

        ComponentLookupException exception =
            assertThrows(ComponentLookupException.class, () -> ecm.getInstance(TestRole.class, "hint2"));
        assertEquals("fail", exception.getCause().getMessage());

        instanceList = ecm.getInstanceList(TestRole.class);
        assertEquals(1, instanceList.size());
        assertSame(RoleImpl.class, instanceList.get(0).getClass());

        assertEquals("Failed to lookup component with type [interface org.xwiki.component.TestRole] and hint [hint2]",
            this.logCapture.getMessage(0));

        instanceMap = ecm.getInstanceMap(TestRole.class);
        assertEquals(1, instanceMap.size());
        assertSame(RoleImpl.class, instanceMap.get("hint1").getClass());

        assertEquals("Failed to lookup component with type [interface org.xwiki.component.TestRole] and hint [hint2]",
            this.logCapture.getMessage(1));

        // Register a component which fail to initialize and is mandatory
        DefaultComponentDescriptor<TestRole> cd3 = new DefaultComponentDescriptor<>();
        cd3.setRoleType(TestRole.class);
        cd3.setRoleHint("hint3");
        cd3.setMandatory(true);
        cd3.setImplementation(FailingRoleImpl.class);
        ecm.registerComponent(cd3);

        exception = assertThrows(ComponentLookupException.class, () -> ecm.getInstanceList(TestRole.class));
        assertEquals("fail", exception.getCause().getMessage());

        assertEquals("Failed to lookup component with type [interface org.xwiki.component.TestRole] and hint [hint2]",
            this.logCapture.getMessage(2));

        exception = assertThrows(ComponentLookupException.class, () -> ecm.getInstanceMap(TestRole.class));
        assertEquals("fail", exception.getCause().getMessage());

        assertEquals("Failed to lookup component with type [interface org.xwiki.component.TestRole] and hint [hint2]",
            this.logCapture.getMessage(3));
    }

    @Test
    void hasComponent() throws Exception
    {
        EmbeddableComponentManager ecm = new EmbeddableComponentManager();

        DefaultComponentDescriptor<TestRole> d1 = new DefaultComponentDescriptor<>();
        d1.setRoleType(TestRole.class);
        d1.setRoleHint("default");
        ecm.registerComponent(d1);

        assertTrue(ecm.hasComponent(TestRole.class));
        assertTrue(ecm.hasComponent(TestRole.class, "default"));
    }

    @Test
    void hasComponentWhenComponentInParent() throws Exception
    {
        EmbeddableComponentManager ecm = new EmbeddableComponentManager();
        ecm.setParent(createParentComponentManager());

        assertTrue(ecm.hasComponent(TestRole.class));
        assertTrue(ecm.hasComponent(TestRole.class, "default"));
    }

    @Test
    void loggingInjection() throws Exception
    {
        EmbeddableComponentManager ecm = new EmbeddableComponentManager();

        DefaultComponentDescriptor<TestRole> d = new DefaultComponentDescriptor<>();
        d.setRoleType(TestRole.class);
        d.setImplementation(LoggingRoleImpl.class);

        DefaultComponentDependency dependencyDescriptor = new DefaultComponentDependency();
        dependencyDescriptor.setMappingType(Logger.class);
        dependencyDescriptor.setName("logger");

        d.addComponentDependency(dependencyDescriptor);
        ecm.registerComponent(d);

        LoggingRoleImpl impl = ecm.getInstance(TestRole.class);
        assertNotNull(impl.getLogger());
    }

    @Test
    void getInstanceListAndMapWhenParentComponentUnregisteredDuringLookup() throws Exception
    {
        EmbeddableComponentManager parent = new EmbeddableComponentManager()
        {
            @Override
            public <T> T getInstance(Type roleType, String roleHint) throws ComponentLookupException
            {
                // Simulate another thread unregistering the component after its descriptor was listed.
                unregisterComponent(roleType, roleHint);

                return super.getInstance(roleType, roleHint);
            }
        };
        DefaultComponentDescriptor<TestRole> parentDescriptor = new DefaultComponentDescriptor<>();
        parentDescriptor.setRoleType(TestRole.class);
        parentDescriptor.setRoleHint("parent");
        parentDescriptor.setImplementation(RoleImpl.class);

        EmbeddableComponentManager ecm = new EmbeddableComponentManager();
        ecm.setParent(parent);
        DefaultComponentDescriptor<TestRole> localDescriptor = new DefaultComponentDescriptor<>();
        localDescriptor.setRoleType(TestRole.class);
        localDescriptor.setRoleHint("local");
        localDescriptor.setImplementation(RoleImpl.class);
        TestRole localInstance = new RoleImpl();
        ecm.registerComponent(localDescriptor, localInstance);

        parent.registerComponent(parentDescriptor);
        assertEquals(List.of(localInstance), ecm.getInstanceList(TestRole.class));
        assertEquals(Level.INFO, this.logCapture.getLogEvent(0).getLevel());
        assertEquals("Skipped the component with type [interface org.xwiki.component.TestRole] and hint [parent] since"
            + " it was unregistered from the parent Component Manager while looking up the components of this type",
            this.logCapture.getMessage(0));

        parent.registerComponent(parentDescriptor);
        assertEquals(Map.of("local", localInstance), ecm.getInstanceMap(TestRole.class));
        assertEquals("Skipped the component with type [interface org.xwiki.component.TestRole] and hint [parent] since"
            + " it was unregistered from the parent Component Manager while looking up the components of this type",
            this.logCapture.getMessage(1));
    }

    @Test
    void getInstanceListAndMapWhenParentComponentFails() throws Exception
    {
        EmbeddableComponentManager parent = new EmbeddableComponentManager();
        DefaultComponentDescriptor<TestRole> failingDescriptor = new DefaultComponentDescriptor<>();
        failingDescriptor.setRoleType(TestRole.class);
        failingDescriptor.setRoleHint("failing");
        failingDescriptor.setImplementation(FailingRoleImpl.class);
        parent.registerComponent(failingDescriptor);

        EmbeddableComponentManager ecm = new EmbeddableComponentManager();
        ecm.setParent(parent);
        DefaultComponentDescriptor<TestRole> localDescriptor = new DefaultComponentDescriptor<>();
        localDescriptor.setRoleType(TestRole.class);
        localDescriptor.setRoleHint("local");
        localDescriptor.setImplementation(RoleImpl.class);
        TestRole localInstance = new RoleImpl();
        ecm.registerComponent(localDescriptor, localInstance);

        // A parent component failing to initialize is skipped when it's not mandatory...
        assertEquals(List.of(localInstance), ecm.getInstanceList(TestRole.class));
        assertEquals(Level.ERROR, this.logCapture.getLogEvent(0).getLevel());
        assertEquals("Failed to lookup component with type [interface org.xwiki.component.TestRole] and hint [failing]",
            this.logCapture.getMessage(0));

        // ... and fails the lookup when it's mandatory.
        DefaultComponentDescriptor<TestRole> mandatoryDescriptor = new DefaultComponentDescriptor<>();
        mandatoryDescriptor.setRoleType(TestRole.class);
        mandatoryDescriptor.setRoleHint("mandatory");
        mandatoryDescriptor.setImplementation(FailingRoleImpl.class);
        mandatoryDescriptor.setMandatory(true);
        parent.registerComponent(mandatoryDescriptor);
        ComponentLookupException exception =
            assertThrows(ComponentLookupException.class, () -> ecm.getInstanceMap(TestRole.class));
        assertEquals(
            "Failed to lookup component with type [interface org.xwiki.component.TestRole] and hint [mandatory]",
            exception.getMessage());
        assertEquals("fail", ExceptionUtils.getRootCause(exception).getMessage());
        assertEquals("Failed to lookup component with type [interface org.xwiki.component.TestRole] and hint [failing]",
            this.logCapture.getMessage(1));
    }

    private ComponentManager createParentComponentManager() throws Exception
    {
        return createParentComponentManager(null);
    }

    private ComponentManager createParentComponentManager(String hint) throws Exception
    {
        EmbeddableComponentManager parent = new EmbeddableComponentManager();
        DefaultComponentDescriptor<TestRole> cd = new DefaultComponentDescriptor<>();
        cd.setRoleType(TestRole.class);
        cd.setImplementation(RoleImpl.class);
        if (hint != null) {
            cd.setRoleHint(hint);
        }
        parent.registerComponent(cd);
        return parent;
    }

    @Test
    void registerInitializableComponent() throws Exception
    {
        EmbeddableComponentManager ecm = new EmbeddableComponentManager();

        DefaultComponentDescriptor<TestRole> cd = new DefaultComponentDescriptor<>();
        cd.setRoleType(TestRole.class);
        cd.setImplementation(InitializableRoleImpl.class);
        ecm.registerComponent(cd);
        InitializableRoleImpl instance = ecm.getInstance(TestRole.class);

        assertTrue(instance.isInitialized());
    }

    @Test
    void detectCycle() throws Exception
    {
        EmbeddableComponentManager ecm = new EmbeddableComponentManager();

        DefaultComponentDescriptor<TestRole> cd = new DefaultComponentDescriptor<>();
        cd.setRoleType(TestRole.class);
        cd.setImplementation(CycleRoleImpl.class);

        DefaultComponentDependency<TestRole> dependency = new DefaultComponentDependency<>();
        dependency.setRoleType(TestRole.class);
        dependency.setName("recursion");
        cd.addComponentDependency(dependency);

        ecm.registerComponent(cd);

        ComponentLookupException exception =
            assertThrows(ComponentLookupException.class, () -> ecm.getInstance(TestRole.class));
        assertEquals("Detected component construction cycle for component [interface org.xwiki.component.TestRole] of "
            + "hint [default].", exception.getCause().getCause().getMessage());
    }

    @Test
    void unregisterDisposableSingletonComponent() throws Exception
    {
        EmbeddableComponentManager ecm = new EmbeddableComponentManager();

        DefaultComponentDescriptor<TestRole> cd = new DefaultComponentDescriptor<>();
        cd.setRoleType(TestRole.class);
        cd.setImplementation(DisposableRoleImpl.class);
        cd.setInstantiationStrategy(ComponentInstantiationStrategy.SINGLETON);

        ecm.registerComponent(cd);
        DisposableRoleImpl instance = ecm.getInstance(TestRole.class);

        assertFalse(instance.isFinalized());

        ecm.unregisterComponent(cd.getRoleType(), cd.getRoleHint());

        assertTrue(instance.isFinalized());
    }

    @Test
    void unregisterDisposableSingletonComponentWithInstance()
    {
        EmbeddableComponentManager ecm = new EmbeddableComponentManager();

        DefaultComponentDescriptor<TestRole> cd = new DefaultComponentDescriptor<>();
        cd.setRoleType(TestRole.class);
        cd.setInstantiationStrategy(ComponentInstantiationStrategy.SINGLETON);

        DisposableRoleImpl instance = new DisposableRoleImpl();
        ecm.registerComponent(cd, instance);

        assertFalse(instance.isFinalized());

        ecm.unregisterComponent(cd.getRoleType(), cd.getRoleHint());

        assertTrue(instance.isFinalized());
    }

    @Test
    void release() throws Exception
    {
        final EmbeddableComponentManager ecm = new EmbeddableComponentManager();

        final DefaultComponentDescriptor<TestRole> cd = new DefaultComponentDescriptor<>();
        cd.setRoleType(TestRole.class);
        cd.setImplementation(RoleImpl.class);
        TestRole roleImpl = new RoleImpl();
        ecm.registerComponent(cd, roleImpl);

        final ComponentEventManager cem = mock(ComponentEventManager.class);
        ecm.setComponentEventManager(cem);

        ecm.release(roleImpl);

        verify(cem).notifyComponentUnregistered(cd, ecm);
        verify(cem).notifyComponentRegistered(cd, ecm);

        assertNotNull(ecm.getInstance(TestRole.class));
        assertNotSame(roleImpl, ecm.getInstance(TestRole.class));
    }

    @Test
    void releaseDisposableComponent() throws Exception
    {
        EmbeddableComponentManager ecm = new EmbeddableComponentManager();

        DefaultComponentDescriptor<TestRole> cd = new DefaultComponentDescriptor<>();
        cd.setRoleType(TestRole.class);
        cd.setImplementation(DisposableRoleImpl.class);
        cd.setInstantiationStrategy(ComponentInstantiationStrategy.SINGLETON);

        ecm.registerComponent(cd);
        DisposableRoleImpl instance = ecm.getInstance(TestRole.class);

        assertFalse(instance.isFinalized());

        ecm.release(instance);

        assertTrue(instance.isFinalized());
    }

    @Test
    void registerComponentNotification() throws Exception
    {
        final EmbeddableComponentManager ecm = new EmbeddableComponentManager();

        final DefaultComponentDescriptor<TestRole> cd = new DefaultComponentDescriptor<>();
        cd.setRoleType(TestRole.class);
        cd.setImplementation(RoleImpl.class);

        final ComponentEventManager cem = mock(ComponentEventManager.class);
        ecm.setComponentEventManager(cem);

        ecm.registerComponent(cd);

        verify(cem).notifyComponentRegistered(cd, ecm);
    }

    @Test
    void unregisterComponentNotification() throws Exception
    {
        final EmbeddableComponentManager ecm = new EmbeddableComponentManager();

        final DefaultComponentDescriptor<TestRole> cd = new DefaultComponentDescriptor<>();
        cd.setRoleType(TestRole.class);
        cd.setImplementation(RoleImpl.class);
        ecm.registerComponent(cd);

        final ComponentEventManager cem = mock(ComponentEventManager.class);
        ecm.setComponentEventManager(cem);

        ecm.unregisterComponent(cd.getRoleType(), cd.getRoleHint());

        verify(cem).notifyComponentUnregistered(cd, ecm);
    }

    @Test
    void registerComponentNotificationOnSecondRegistration() throws Exception
    {
        final EmbeddableComponentManager ecm = new EmbeddableComponentManager();

        final DefaultComponentDescriptor<TestRole> cd1 = new DefaultComponentDescriptor<>();
        cd1.setRoleType(TestRole.class);
        cd1.setImplementation(RoleImpl.class);
        ecm.registerComponent(cd1);

        final DefaultComponentDescriptor<TestRole> cd2 = new DefaultComponentDescriptor<>();
        cd2.setRoleType(TestRole.class);
        cd2.setImplementation(OtherRoleImpl.class);

        final ComponentEventManager cem = mock(ComponentEventManager.class);
        ecm.setComponentEventManager(cem);

        ecm.registerComponent(cd2);

        verify(cem).notifyComponentUnregistered(cd1, ecm);
        verify(cem).notifyComponentRegistered(cd2, ecm);
    }

    /**
     * Loads the passed class again with another class loader, like when a new version of an extension is installed.
     */
    private static Class<? extends TestRole> loadAgain(Class<? extends TestRole> implementation) throws Exception
    {
        String className = implementation.getName();
        ClassLoader classLoader = new ClassLoader(EmbeddableComponentManagerTest.class.getClassLoader())
        {
            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException
            {
                if (name.equals(className)) {
                    synchronized (getClassLoadingLock(name)) {
                        Class<?> loadedClass = findLoadedClass(name);
                        if (loadedClass == null) {
                            try (InputStream stream =
                                getParent().getResourceAsStream(name.replace('.', '/') + ".class")) {
                                byte[] bytes = stream.readAllBytes();
                                loadedClass = defineClass(name, bytes, 0, bytes.length);
                            } catch (IOException e) {
                                throw new ClassNotFoundException(name, e);
                            }
                        }
                        return loadedClass;
                    }
                }

                return super.loadClass(name, resolve);
            }
        };
        Class<? extends TestRole> loadedClass = classLoader.loadClass(className).asSubclass(TestRole.class);
        assertNotSame(implementation, loadedClass);

        return loadedClass;
    }

    private static DefaultComponentDescriptor<TestRole> createDescriptor(Class<? extends TestRole> implementation,
        int roleHintPriority)
    {
        DefaultComponentDescriptor<TestRole> descriptor = new DefaultComponentDescriptor<>();
        descriptor.setRoleType(TestRole.class);
        descriptor.setImplementation(implementation);
        descriptor.setRoleHintPriority(roleHintPriority);

        return descriptor;
    }

    @Test
    void unregisterOverridingComponent() throws Exception
    {
        EmbeddableComponentManager ecm = new EmbeddableComponentManager();

        DefaultComponentDescriptor<TestRole> cd1 = createDescriptor(RoleImpl.class, 1000);
        ecm.registerComponent(cd1);
        DefaultComponentDescriptor<TestRole> cd2 = createDescriptor(OtherRoleImpl.class, 1000);
        ecm.registerComponent(cd2);

        // The last registered component wins in case of same priority
        assertSame(OtherRoleImpl.class, ecm.getInstance(TestRole.class).getClass());
        assertEquals(List.of(cd2), ecm.getComponentDescriptorList(TestRole.class));

        ComponentEventManager cem = mock(ComponentEventManager.class);
        ecm.setComponentEventManager(cem);

        ecm.unregisterComponent(cd2);

        // The overridden component is back
        assertSame(RoleImpl.class, ecm.getInstance(TestRole.class).getClass());
        InOrder inOrder = inOrder(cem);
        inOrder.verify(cem).notifyComponentUnregistered(cd2, ecm);
        inOrder.verify(cem).notifyComponentRegistered(cd1, ecm);

        ecm.unregisterComponent(cd1);

        assertFalse(ecm.hasComponent(TestRole.class));
    }

    @Test
    void unregisterComponentByRoleHintWhenOverridden() throws Exception
    {
        EmbeddableComponentManager ecm = new EmbeddableComponentManager();

        DefaultComponentDescriptor<TestRole> cd1 = createDescriptor(DisposableRoleImpl.class, 1000);
        DisposableRoleImpl instance = new DisposableRoleImpl();
        ecm.registerComponent(cd1, instance);
        DefaultComponentDescriptor<TestRole> cd2 = createDescriptor(OtherRoleImpl.class, 1000);
        ecm.registerComponent(cd2);

        ComponentEventManager cem = mock(ComponentEventManager.class);
        ecm.setComponentEventManager(cem);

        ecm.unregisterComponent(TestRole.class, "default");

        // The overridden component is unregistered too
        assertFalse(ecm.hasComponent(TestRole.class));
        assertTrue(instance.isFinalized());
        verify(cem).notifyComponentUnregistered(cd2, ecm);
        verifyNoMoreInteractions(cem);
    }

    @Test
    void registerComponentWithSameImplementationFromOtherClassLoader() throws Exception
    {
        EmbeddableComponentManager ecm = new EmbeddableComponentManager();

        ecm.registerComponent(createDescriptor(RoleImpl.class, 1000));

        Class<? extends TestRole> otherRoleImplClass = loadAgain(RoleImpl.class);
        DefaultComponentDescriptor<TestRole> cd2 = createDescriptor(otherRoleImplClass, 1000);
        ecm.registerComponent(cd2);

        assertSame(otherRoleImplClass, ecm.getInstance(TestRole.class).getClass());

        // The previous version of the class was replaced and not hidden
        ecm.unregisterComponent(cd2);
        assertFalse(ecm.hasComponent(TestRole.class));
    }

    @Test
    void registerComponentWithWorsePriority() throws Exception
    {
        EmbeddableComponentManager ecm = new EmbeddableComponentManager();

        DefaultComponentDescriptor<TestRole> cd1 = createDescriptor(RoleImpl.class, 500);
        ecm.registerComponent(cd1);

        ComponentEventManager cem = mock(ComponentEventManager.class);
        ecm.setComponentEventManager(cem);

        DefaultComponentDescriptor<TestRole> cd2 = createDescriptor(OtherRoleImpl.class, 1000);
        ecm.registerComponent(cd2);

        // The component with the best priority stays active
        assertSame(RoleImpl.class, ecm.getInstance(TestRole.class).getClass());
        verifyNoInteractions(cem);

        ecm.unregisterComponent(cd1);

        // The component registered with a worse priority was kept
        assertSame(OtherRoleImpl.class, ecm.getInstance(TestRole.class).getClass());
        verify(cem).notifyComponentUnregistered(cd1, ecm);
        verify(cem).notifyComponentRegistered(cd2, ecm);
    }

    @Test
    void unregisterOverriddenComponent() throws Exception
    {
        EmbeddableComponentManager ecm = new EmbeddableComponentManager();

        DefaultComponentDescriptor<TestRole> cd1 = createDescriptor(RoleImpl.class, 1000);
        ecm.registerComponent(cd1);
        DefaultComponentDescriptor<TestRole> cd2 = createDescriptor(OtherRoleImpl.class, 1000);
        ecm.registerComponent(cd2);

        ComponentEventManager cem = mock(ComponentEventManager.class);
        ecm.setComponentEventManager(cem);

        // Unregister the hidden component
        ecm.unregisterComponent(cd1);

        assertSame(OtherRoleImpl.class, ecm.getInstance(TestRole.class).getClass());
        verifyNoInteractions(cem);

        ecm.unregisterComponent(cd2);

        // Nothing left to restore
        assertFalse(ecm.hasComponent(TestRole.class));

        // Unregistering a component which is not registered does nothing
        ecm.unregisterComponent(cd2);
        ecm.unregisterComponent(TestRole.class, "default");
        verify(cem).notifyComponentUnregistered(cd2, ecm);
        verifyNoMoreInteractions(cem);
    }

    @Test
    void registerComponentWithSameImplementation() throws Exception
    {
        EmbeddableComponentManager ecm = new EmbeddableComponentManager();

        DefaultComponentDescriptor<TestRole> cd1 = createDescriptor(DisposableRoleImpl.class, 1000);
        cd1.setInstantiationStrategy(ComponentInstantiationStrategy.SINGLETON);
        ecm.registerComponent(cd1);
        DisposableRoleImpl instance1 = ecm.getInstance(TestRole.class);
        DefaultComponentDescriptor<TestRole> otherDescriptor = createDescriptor(OtherRoleImpl.class, 1500);
        ecm.registerComponent(otherDescriptor);

        ComponentEventManager cem = mock(ComponentEventManager.class);
        ecm.setComponentEventManager(cem);

        // The same implementation replaces the previous registration whatever its priority, and the priority decides
        // which component is active
        DefaultComponentDescriptor<TestRole> cd2 = createDescriptor(DisposableRoleImpl.class, 2000);
        cd2.setInstantiationStrategy(ComponentInstantiationStrategy.SINGLETON);
        ecm.registerComponent(cd2);

        assertTrue(instance1.isFinalized());
        assertSame(OtherRoleImpl.class, ecm.getInstance(TestRole.class).getClass());
        InOrder inOrder = inOrder(cem);
        inOrder.verify(cem).notifyComponentUnregistered(cd1, ecm);
        inOrder.verify(cem).notifyComponentRegistered(otherDescriptor, ecm);

        // The previous registration was replaced and not hidden
        ecm.unregisterComponent(otherDescriptor);
        assertEquals(List.of(cd2), ecm.getComponentDescriptorList(TestRole.class));
        DisposableRoleImpl instance2 = ecm.getInstance(TestRole.class);
        assertNotSame(instance1, instance2);

        ecm.unregisterComponent(cd2);

        assertFalse(ecm.hasComponent(TestRole.class));
        assertTrue(instance2.isFinalized());
    }

    @Test
    void registerSeveralInstancesOfSameImplementation() throws Exception
    {
        EmbeddableComponentManager ecm = new EmbeddableComponentManager();

        // Like components defined in wiki pages, which share a generic implementation class
        DefaultComponentDescriptor<TestRole> cd1 = createDescriptor(DisposableRoleImpl.class, 1000);
        DisposableRoleImpl instance1 = new DisposableRoleImpl();
        ecm.registerComponent(cd1, instance1);
        DefaultComponentDescriptor<TestRole> cd2 = createDescriptor(DisposableRoleImpl.class, 900);
        DisposableRoleImpl instance2 = new DisposableRoleImpl();
        ecm.registerComponent(cd2, instance2);

        // Different instances with different descriptors are different components, so the first one is hidden and
        // not replaced
        assertSame(instance2, ecm.getInstance(TestRole.class));
        assertFalse(instance1.isFinalized());

        ComponentEventManager cem = mock(ComponentEventManager.class);
        ecm.setComponentEventManager(cem);

        // Unregistering an instance which is not registered does nothing
        ecm.unregisterComponent(cd2, new DisposableRoleImpl());
        verifyNoInteractions(cem);

        ecm.unregisterComponent(cd2, instance2);

        assertSame(instance1, ecm.getInstance(TestRole.class));
        assertTrue(instance2.isFinalized());
        assertFalse(instance1.isFinalized());
        InOrder inOrder = inOrder(cem);
        inOrder.verify(cem).notifyComponentUnregistered(cd2, ecm);
        inOrder.verify(cem).notifyComponentRegistered(cd1, ecm);

        // Unregister a hidden instance
        DisposableRoleImpl instance3 = new DisposableRoleImpl();
        ecm.registerComponent(cd2, instance3);
        ecm.unregisterComponent(cd1, instance1);

        assertSame(instance3, ecm.getInstance(TestRole.class));
        assertTrue(instance1.isFinalized());
    }

    @Test
    void registerNewInstanceWithEqualDescriptor() throws Exception
    {
        EmbeddableComponentManager ecm = new EmbeddableComponentManager();

        // Like a component defined in a wiki page copied to another page: both share the same descriptor
        DefaultComponentDescriptor<TestRole> cd = createDescriptor(DisposableRoleImpl.class, 1000);
        DisposableRoleImpl instance1 = new DisposableRoleImpl();
        ecm.registerComponent(cd, instance1);
        DisposableRoleImpl instance2 = new DisposableRoleImpl();
        ecm.registerComponent(cd, instance2);

        // The new instance hides the previous one instead of replacing it
        assertSame(instance2, ecm.getInstance(TestRole.class));
        assertFalse(instance1.isFinalized());

        ComponentEventManager cem = mock(ComponentEventManager.class);
        ecm.setComponentEventManager(cem);

        // Unregistering the active instance restores the previous one
        ecm.unregisterComponent(cd, instance2);

        assertSame(instance1, ecm.getInstance(TestRole.class));
        assertTrue(instance2.isFinalized());
        InOrder inOrder = inOrder(cem);
        inOrder.verify(cem).notifyComponentUnregistered(cd, ecm);
        inOrder.verify(cem).notifyComponentRegistered(cd, ecm);

        // Unregistering by descriptor removes all the instances registered with an equal descriptor, so that none of
        // them comes back
        DisposableRoleImpl instance3 = new DisposableRoleImpl();
        ecm.registerComponent(cd, instance3);
        ecm.unregisterComponent(new DefaultComponentDescriptor<>(cd));

        assertFalse(ecm.hasComponent(TestRole.class));
        assertTrue(instance1.isFinalized());
        assertTrue(instance3.isFinalized());
    }

    @Test
    void registerSeveralInstancesWithoutImplementation() throws Exception
    {
        EmbeddableComponentManager ecm = new EmbeddableComponentManager();

        // Like wiki macros, which are registered without any implementation class
        DefaultComponentDescriptor<TestRole> cd1 = new DefaultComponentDescriptor<>();
        cd1.setRoleType(TestRole.class);
        TestRole instance1 = new RoleImpl();
        ecm.registerComponent(cd1, instance1);
        DefaultComponentDescriptor<TestRole> cd2 = new DefaultComponentDescriptor<>(cd1);
        cd2.setRoleHintPriority(cd1.getRoleHintPriority() - 1);
        TestRole instance2 = new OtherRoleImpl();
        ecm.registerComponent(cd2, instance2);

        assertSame(instance2, ecm.getInstance(TestRole.class));

        ecm.unregisterComponent(cd2, instance2);

        assertSame(instance1, ecm.getInstance(TestRole.class));

        // With an equal descriptor too, the new instance hides the previous one
        TestRole instance3 = new OtherRoleImpl();
        ecm.registerComponent(cd1, instance3);

        assertSame(instance3, ecm.getInstance(TestRole.class));

        ecm.unregisterComponent(cd1, instance3);

        assertSame(instance1, ecm.getInstance(TestRole.class));
    }

    @Test
    void registerInstanceOfClassLoadedAgain() throws Exception
    {
        EmbeddableComponentManager ecm = new EmbeddableComponentManager();

        // Like a script defining its component class and registering an instance of it each time it's executed
        RoleImpl instance1 = new RoleImpl();
        ecm.registerComponent(createDescriptor(RoleImpl.class, 1000), instance1);
        RoleImpl instance2 = new RoleImpl();
        ecm.registerComponent(createDescriptor(RoleImpl.class, 900), instance2);
        DefaultComponentDescriptor<TestRole> otherDescriptor = createDescriptor(OtherRoleImpl.class, 1000);
        ecm.registerComponent(otherDescriptor);

        // Instances of the same class are different components
        assertSame(instance2, ecm.getInstance(TestRole.class));

        // An instance of the class loaded again replaces all the instances of the previous class
        Class<? extends TestRole> reloadedClass = loadAgain(RoleImpl.class);
        TestRole instance3 = reloadedClass.getConstructor().newInstance();
        DefaultComponentDescriptor<TestRole> cd3 = createDescriptor(reloadedClass, 1000);
        ecm.registerComponent(cd3, instance3);

        assertSame(instance3, ecm.getInstance(TestRole.class));
        ecm.unregisterComponent(cd3, instance3);
        assertSame(OtherRoleImpl.class, ecm.getInstance(TestRole.class).getClass());

        // Whichever class is registered last wins, even when the previous class comes back
        ecm.registerComponent(cd3, instance3);
        RoleImpl instance4 = new RoleImpl();
        DefaultComponentDescriptor<TestRole> cd4 = createDescriptor(RoleImpl.class, 1000);
        ecm.registerComponent(cd4, instance4);

        assertSame(instance4, ecm.getInstance(TestRole.class));
        ecm.unregisterComponent(cd4, instance4);
        assertSame(OtherRoleImpl.class, ecm.getInstance(TestRole.class).getClass());
    }

    @Test
    void registerDescriptorAndInstanceOfSameImplementation() throws Exception
    {
        EmbeddableComponentManager ecm = new EmbeddableComponentManager();

        DefaultComponentDescriptor<TestRole> cd = createDescriptor(DisposableRoleImpl.class, 1000);
        ecm.registerComponent(cd);
        DisposableRoleImpl instance = new DisposableRoleImpl();
        ecm.registerComponent(cd, instance);

        // A provided instance doesn't replace the component created from the descriptor, it hides it
        assertSame(instance, ecm.getInstance(TestRole.class));

        ecm.unregisterComponent(cd, instance);

        DisposableRoleImpl createdInstance = ecm.getInstance(TestRole.class);
        assertNotSame(instance, createdInstance);
        assertTrue(instance.isFinalized());
    }

    @Test
    void registerSameInstanceWithAndWithoutImplementation() throws Exception
    {
        EmbeddableComponentManager ecm = new EmbeddableComponentManager();

        DisposableRoleImpl instance = new DisposableRoleImpl();
        ecm.registerComponent(createDescriptor(DisposableRoleImpl.class, 1000), instance);
        DefaultComponentDescriptor<TestRole> cd = new DefaultComponentDescriptor<>();
        cd.setRoleType(TestRole.class);
        ecm.registerComponent(cd, instance);

        // The same instance is the same component, so it's registered only once and kept
        assertSame(instance, ecm.getInstance(TestRole.class));
        assertFalse(instance.isFinalized());

        ecm.unregisterComponent(cd, instance);

        assertFalse(ecm.hasComponent(TestRole.class));
    }

    @Test
    void registerManyInstancesWithSameImplementation() throws Exception
    {
        EmbeddableComponentManager ecm = new EmbeddableComponentManager();

        DefaultComponentDescriptor<TestRole> cd = createDescriptor(DisposableRoleImpl.class, 1000);
        for (int i = 0; i < 11; i++) {
            ecm.registerComponent(cd, new DisposableRoleImpl());
        }

        // Probably the same component registered again without unregistering the previous instances
        assertEquals(1, this.logCapture.size());
        assertEquals("Component [" + cd + "] registered next to [10] other components with the same implementation,"
            + " role type and role hint. They may be the same component registered again with new instances without"
            + " unregistering the previous ones, which are then kept in memory.", this.logCapture.getMessage(0));

        // Only logged once
        ecm.registerComponent(cd, new DisposableRoleImpl());
        assertEquals(1, this.logCapture.size());
    }

    @Test
    void registerSameInstanceAgain() throws Exception
    {
        EmbeddableComponentManager ecm = new EmbeddableComponentManager();

        DisposableRoleImpl instance = new DisposableRoleImpl();
        DefaultComponentDescriptor<TestRole> cd1 = createDescriptor(DisposableRoleImpl.class, 1000);
        ecm.registerComponent(cd1, instance);

        ComponentEventManager cem = mock(ComponentEventManager.class);
        ecm.setComponentEventManager(cem);

        // Registering the same component again changes nothing
        ecm.registerComponent(createDescriptor(DisposableRoleImpl.class, 1000), instance);

        assertSame(instance, ecm.getInstance(TestRole.class));
        assertFalse(instance.isFinalized());
        verifyNoInteractions(cem);

        // Registering the same instance with another priority replaces the registration without disposing the instance
        DefaultComponentDescriptor<TestRole> cd2 = createDescriptor(DisposableRoleImpl.class, 500);
        ecm.registerComponent(cd2, instance);

        assertSame(instance, ecm.getInstance(TestRole.class));
        assertFalse(instance.isFinalized());
        assertEquals(List.of(cd2), ecm.getComponentDescriptorList(TestRole.class));
        InOrder inOrder = inOrder(cem);
        inOrder.verify(cem).notifyComponentUnregistered(cd1, ecm);
        inOrder.verify(cem).notifyComponentRegistered(cd2, ecm);
    }

    @Test
    void registerSameDescriptorAgain() throws Exception
    {
        EmbeddableComponentManager ecm = new EmbeddableComponentManager();

        DefaultComponentDescriptor<TestRole> cd = createDescriptor(DisposableRoleImpl.class, 1000);
        cd.setInstantiationStrategy(ComponentInstantiationStrategy.SINGLETON);
        ecm.registerComponent(cd);
        DisposableRoleImpl instance = ecm.getInstance(TestRole.class);

        ComponentEventManager cem = mock(ComponentEventManager.class);
        ecm.setComponentEventManager(cem);

        DefaultComponentDescriptor<TestRole> cd2 = new DefaultComponentDescriptor<>(cd);
        ecm.registerComponent(cd2);

        // Some callers rely on registering again a descriptor to drop the cached singleton
        assertTrue(instance.isFinalized());
        assertNotSame(instance, ecm.getInstance(TestRole.class));
        InOrder inOrder = inOrder(cem);
        inOrder.verify(cem).notifyComponentUnregistered(cd, ecm);
        inOrder.verify(cem).notifyComponentRegistered(cd2, ecm);

        // Nothing is hidden
        ecm.unregisterComponent(cd2);
        assertFalse(ecm.hasComponent(TestRole.class));
    }

    @Test
    void getInstanceListOrderWhenOverridden() throws Exception
    {
        EmbeddableComponentManager ecm = new EmbeddableComponentManager();

        DefaultComponentDescriptor<TestRole> cd1 = createDescriptor(RoleImpl.class, 1000);
        cd1.setRoleHint("hint1");
        ecm.registerComponent(cd1);
        DefaultComponentDescriptor<TestRole> cd2 = createDescriptor(RoleImpl.class, 1000);
        cd2.setRoleHint("hint2");
        ecm.registerComponent(cd2);

        // An overriding component goes after the other ones, like a newly registered component
        DefaultComponentDescriptor<TestRole> cd3 = createDescriptor(OtherRoleImpl.class, 1000);
        cd3.setRoleHint("hint1");
        ecm.registerComponent(cd3);

        assertEquals(List.of("hint2", "hint1"), List.copyOf(ecm.getInstanceMap(TestRole.class).keySet()));
        assertEquals(List.of(cd2, cd3), ecm.getComponentDescriptorList(TestRole.class));

        // So does the overridden component when it's active again
        ecm.unregisterComponent(cd3);

        assertEquals(List.of(cd2, cd1), ecm.getComponentDescriptorList(TestRole.class));
    }

    @Test
    void registerProviderOverridingBridgedProvider() throws Exception
    {
        EmbeddableComponentManager ecm = new EmbeddableComponentManager();

        ParameterizedType javaxRoleType = new DefaultParameterizedType(null, javax.inject.Provider.class, String.class);
        DefaultComponentDescriptor<javax.inject.Provider<String>> javaxDescriptor = new DefaultComponentDescriptor<>();
        javaxDescriptor.setRoleType(javaxRoleType);
        javaxDescriptor.setImplementation(JavaXProvider.class);
        javaxDescriptor.setRoleHintPriority(500);
        ecm.registerComponent(javaxDescriptor);

        // A jakarta Provider is registered even if the bridged javax Provider has a better priority
        ParameterizedType jakartaRoleType = new DefaultParameterizedType(null, Provider.class, String.class);
        DefaultComponentDescriptor<Provider<String>> jakartaDescriptor = new DefaultComponentDescriptor<>();
        jakartaDescriptor.setRoleType(jakartaRoleType);
        jakartaDescriptor.setImplementation(JakartaProvider.class);
        jakartaDescriptor.setRoleHintPriority(1000);
        ecm.registerComponent(jakartaDescriptor);

        assertEquals("jakarta", ecm.<Provider<String>>getInstance(jakartaRoleType).get());

        // And it's not lost when the javax Provider is unregistered
        ecm.unregisterComponent(javaxDescriptor);

        assertEquals("jakarta", ecm.<Provider<String>>getInstance(jakartaRoleType).get());
    }

    @Test
    void lookupComponentFromAnotherThreadWhenRestored() throws Exception
    {
        EmbeddableComponentManager ecm = new EmbeddableComponentManager();

        DefaultComponentDescriptor<TestRole> cd1 = createDescriptor(RoleImpl.class, 1000);
        ecm.registerComponent(cd1);
        DefaultComponentDescriptor<TestRole> cd2 = createDescriptor(OtherRoleImpl.class, 1000);
        ecm.registerComponent(cd2);

        // Listeners (e.g. the observation manager) look up the restored component in reaction to the event, which
        // would block if the event was sent while holding the lock
        List<TestRole> lookedUpInstances = new ArrayList<>();
        ComponentEventManager cem = mock(ComponentEventManager.class);
        doAnswer(invocation -> lookedUpInstances.add(CompletableFuture
            .supplyAsync(() -> assertDoesNotThrow(() -> ecm.<TestRole>getInstance(TestRole.class)))
            .get(10, TimeUnit.SECONDS))).when(cem).notifyComponentRegistered(cd1, ecm);
        ecm.setComponentEventManager(cem);

        ecm.unregisterComponent(cd2);

        assertEquals(1, lookedUpInstances.size());
        assertSame(RoleImpl.class, lookedUpInstances.get(0).getClass());
    }

    @Test
    void overrideSingletonComponent() throws Exception
    {
        EmbeddableComponentManager ecm = new EmbeddableComponentManager();

        DefaultComponentDescriptor<TestRole> cd1 = createDescriptor(DisposableRoleImpl.class, 1000);
        cd1.setInstantiationStrategy(ComponentInstantiationStrategy.SINGLETON);
        ecm.registerComponent(cd1);
        DisposableRoleImpl instance1 = ecm.getInstance(TestRole.class);

        DefaultComponentDescriptor<TestRole> cd2 = createDescriptor(OtherRoleImpl.class, 1000);
        ecm.registerComponent(cd2);

        // The hidden instance is disposed since the component manager can create it again
        assertTrue(instance1.isFinalized());

        ecm.unregisterComponent(cd2);

        DisposableRoleImpl instance2 = ecm.getInstance(TestRole.class);
        assertNotSame(instance1, instance2);
        assertFalse(instance2.isFinalized());
    }

    @Test
    void overrideComponentRegisteredWithInstance() throws Exception
    {
        EmbeddableComponentManager ecm = new EmbeddableComponentManager();

        DisposableRoleImpl instance = new DisposableRoleImpl();
        ecm.registerComponent(createDescriptor(DisposableRoleImpl.class, 1000), instance);

        DefaultComponentDescriptor<TestRole> cd2 = createDescriptor(OtherRoleImpl.class, 1000);
        ecm.registerComponent(cd2);

        // The hidden instance is kept since the component manager can't create it again
        assertFalse(instance.isFinalized());

        ecm.unregisterComponent(cd2);

        assertSame(instance, ecm.getInstance(TestRole.class));

        ecm.registerComponent(createDescriptor(OtherRoleImpl.class, 1000));
        ecm.dispose();

        // Disposing the component manager disposes the hidden instance too
        assertTrue(instance.isFinalized());
    }

    @Test
    void dispose() throws Exception
    {
        EmbeddableComponentManager ecm = new EmbeddableComponentManager();

        // Register 2 components:
        // - a first one using a low dispose priority
        // - a second one using a default dispose priority

        // First component
        DefaultComponentDescriptor<TestRole> cd1 = new DefaultComponentDescriptor<>();
        cd1.setRoleType(TestRole.class);
        cd1.setRoleHint("instance1");
        cd1.setImplementation(DisposableWithPriorityRoleImpl.class);
        cd1.setInstantiationStrategy(ComponentInstantiationStrategy.SINGLETON);
        ecm.registerComponent(cd1);
        DisposableWithPriorityRoleImpl instance1 = ecm.getInstance(TestRole.class, "instance1");

        // Second component
        DefaultComponentDescriptor<TestRole> cd2 = new DefaultComponentDescriptor<>();
        cd2.setRoleType(TestRole.class);
        cd2.setRoleHint("instance2");
        cd2.setImplementation(DisposableRoleImpl.class);
        cd2.setInstantiationStrategy(ComponentInstantiationStrategy.SINGLETON);
        ecm.registerComponent(cd2);
        DisposableRoleImpl instance2 = ecm.getInstance(TestRole.class, "instance2");

        assertFalse(instance1.isFinalized());
        assertFalse(instance2.isFinalized());

        ecm.dispose();

        assertTrue(instance1.isFinalized());
        assertTrue(instance2.isFinalized());

        assertNull(ecm.getComponentDescriptor(TestRole.class, "instance1"));
        assertNull(ecm.getComponentDescriptor(TestRole.class, "instance2"));
        assertNotNull(ecm.getComponentDescriptor(ComponentManager.class, "default"));

        // Verify that dispose() has been called in the right order.
        // We check that the last component which had its dispose() called is DisposableWithPriorityRoleImpl since
        // it has the lowest priority.
        assertEquals("DisposableWithPriorityRoleImpl", lastDisposedComponent);
    }

    @Test
    void disposeHiddenInstancesFirst() throws Exception
    {
        EmbeddableComponentManager ecm = new EmbeddableComponentManager();

        // The hidden instance has the lowest dispose priority, so it would be disposed last if it was disposed like
        // the active components
        DisposableWithPriorityRoleImpl hiddenInstance = new DisposableWithPriorityRoleImpl();
        ecm.registerComponent(createDescriptor(DisposableWithPriorityRoleImpl.class, 1000), hiddenInstance);
        DefaultComponentDescriptor<TestRole> cd = createDescriptor(DisposableRoleImpl.class, 1000);
        cd.setInstantiationStrategy(ComponentInstantiationStrategy.SINGLETON);
        ecm.registerComponent(cd);
        DisposableRoleImpl activeInstance = ecm.getInstance(TestRole.class);

        ecm.dispose();

        assertTrue(hiddenInstance.isFinalized());
        assertTrue(activeInstance.isFinalized());
        assertEquals("DisposableRoleImpl", lastDisposedComponent);
    }

    @Test
    void disposeWhenImplementationIsECM()
    {
        EmbeddableComponentManager ecm = new EmbeddableComponentManager();

        DefaultComponentDescriptor<ComponentManager> cd = new DefaultComponentDescriptor<>();
        cd.setRoleType(ComponentManager.class);
        cd.setRoleHint("hint");
        cd.setImplementation(EmbeddableComponentManager.class);
        cd.setInstantiationStrategy(ComponentInstantiationStrategy.SINGLETON);
        ecm.registerComponent(cd, ecm);

        // If the test fails, the following line will generate a StackOverflowException
        assertDoesNotThrow(ecm::dispose);
    }

    public static class ComponentDescriptorRoleImpl implements TestRole
    {
        private ComponentDescriptor<ComponentDescriptorRoleImpl> descriptor;

        public ComponentDescriptor<ComponentDescriptorRoleImpl> getComponentDescriptor()
        {
            return this.descriptor;
        }
    }

    @Test
    void componentDescriptorInjection() throws Exception
    {
        EmbeddableComponentManager ecm = new EmbeddableComponentManager();

        DefaultComponentDescriptor<TestRole> d = new DefaultComponentDescriptor<>();
        d.setRoleType(TestRole.class);
        d.setImplementation(ComponentDescriptorRoleImpl.class);

        DefaultComponentDependency dependencyDescriptor = new DefaultComponentDependency();
        dependencyDescriptor.setRoleType(
            new DefaultParameterizedType(null, ComponentDescriptor.class, ComponentDescriptorRoleImpl.class));
        dependencyDescriptor.setName("descriptor");

        d.addComponentDependency(dependencyDescriptor);
        ecm.registerComponent(d);

        ComponentDescriptorRoleImpl impl = ecm.getInstance(TestRole.class);
        assertNotNull(impl.getComponentDescriptor());
    }

    @Test
    void constructorWithNameSpace()
    {
        EmbeddableComponentManager ecm = new EmbeddableComponentManager("namespace");
        assertEquals("namespace", ecm.getNamespace());
    }

    public static class JakartaProvider implements Provider<String>
    {
        @Override
        public String get()
        {
            return "jakarta";
        }
    }

    public static class JavaXProvider implements javax.inject.Provider<String>
    {
        @Override
        public String get()
        {
            return "javax";
        }
    }

    public static class ComponentWithJakartaProvider
    {
        Provider<String> provider;

        public String get()
        {
            return this.provider.get();
        }
    }

    public static class ComponentWithJavaXProvider
    {
        javax.inject.Provider<String> provider;

        public String get()
        {
            return this.provider.get();
        }
    }

    private static <T> DefaultComponentDependency<T> dependency(Type roleType, String roleHint, String field)
    {
        DefaultComponentDependency<T> dependency = new DefaultComponentDependency<>();
        dependency.setRoleType(roleType);
        dependency.setRoleHint(roleHint);
        dependency.setName(field);

        return dependency;
    }

    private <T> void registerComponent(EmbeddableComponentManager ecm, Type roleType, String roleHint,
        Class<? extends T> implementation, ComponentDependency<?>... dependencies) throws ComponentRepositoryException
    {
        DefaultComponentDescriptor<T> djakarta = new DefaultComponentDescriptor<>();
        djakarta.setRoleType(roleType);
        djakarta.setRoleHint(roleHint);
        djakarta.setImplementation(implementation);

        for (ComponentDependency<?> dependency : dependencies) {
            djakarta.addComponentDependency(dependency);
        }

        ecm.registerComponent(djakarta);
    }

    @Test
    void getInstanceJakartaJavaxProvider() throws Exception
    {
        EmbeddableComponentManager ecm = new EmbeddableComponentManager();

        ParameterizedType jakartaRoleType = new DefaultParameterizedType(null, Provider.class, String.class);
        registerComponent(ecm, jakartaRoleType, "jakarta", JakartaProvider.class);

        ParameterizedType javaxRoleType = new DefaultParameterizedType(null, javax.inject.Provider.class, String.class);
        registerComponent(ecm, javaxRoleType, "javax", JavaXProvider.class);

        assertEquals("jakarta", ecm.<Provider<String>>getInstance(jakartaRoleType, "jakarta").get());
        assertEquals("javax", ecm.<Provider<String>>getInstance(jakartaRoleType, "javax").get());

        assertEquals("javax", ecm.<javax.inject.Provider<String>>getInstance(javaxRoleType, "javax").get());
        assertEquals("jakarta", ecm.<javax.inject.Provider<String>>getInstance(javaxRoleType, "jakarta").get());
    }

    @Test
    void injectJakartaJavaxProvider() throws Exception
    {
        EmbeddableComponentManager ecm = new EmbeddableComponentManager();

        ParameterizedType jakartaRoleType = new DefaultParameterizedType(null, Provider.class, String.class);
        registerComponent(ecm, jakartaRoleType, "jakarta", JakartaProvider.class);

        ParameterizedType javaxRoleType = new DefaultParameterizedType(null, javax.inject.Provider.class, String.class);
        registerComponent(ecm, javaxRoleType, "javax", JavaXProvider.class);

        registerComponent(ecm, ComponentWithJakartaProvider.class, "jakarta", ComponentWithJakartaProvider.class,
            dependency(jakartaRoleType, "jakarta", "provider"));
        registerComponent(ecm, ComponentWithJakartaProvider.class, "javax", ComponentWithJakartaProvider.class,
            dependency(jakartaRoleType, "javax", "provider"));

        registerComponent(ecm, ComponentWithJavaXProvider.class, "jakarta", ComponentWithJavaXProvider.class,
            dependency(javaxRoleType, "jakarta", "provider"));
        registerComponent(ecm, ComponentWithJavaXProvider.class, "javax", ComponentWithJavaXProvider.class,
            dependency(javaxRoleType, "javax", "provider"));

        assertEquals("jakarta",
            ecm.<ComponentWithJakartaProvider>getInstance(ComponentWithJakartaProvider.class, "jakarta").get());
        assertEquals("javax",
            ecm.<ComponentWithJakartaProvider>getInstance(ComponentWithJakartaProvider.class, "javax").get());

        assertEquals("jakarta",
            ecm.<ComponentWithJavaXProvider>getInstance(ComponentWithJavaXProvider.class, "jakarta").get());
        assertEquals("javax",
            ecm.<ComponentWithJavaXProvider>getInstance(ComponentWithJavaXProvider.class, "javax").get());
    }

    public static class CountingDisposableRoleImpl implements TestRole, Disposable
    {
        private final AtomicInteger disposeCount = new AtomicInteger();

        @Override
        public void dispose()
        {
            this.disposeCount.incrementAndGet();
        }
    }

    @Test
    void registerAndUnregisterStackedComponentsConcurrently() throws Exception
    {
        EmbeddableComponentManager ecm = new EmbeddableComponentManager();

        int threadCount = 8;
        int iterations = 500;
        List<CountingDisposableRoleImpl> instances = new CopyOnWriteArrayList<>();
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (int thread = 0; thread < threadCount; thread++) {
                // A different descriptor for each thread, so that the instances registered by the various threads hide
                // each other instead of replacing each other
                int priority = thread;
                futures.add(executor.submit(() -> {
                    for (int i = 0; i < iterations; i++) {
                        DefaultComponentDescriptor<TestRole> descriptor = new DefaultComponentDescriptor<>();
                        descriptor.setRoleType(TestRole.class);
                        descriptor.setRoleHint("stacked");
                        descriptor.setRoleHintPriority(priority);
                        descriptor.setImplementation(CountingDisposableRoleImpl.class);
                        CountingDisposableRoleImpl instance = new CountingDisposableRoleImpl();
                        instances.add(instance);

                        ecm.registerComponent(descriptor, instance);
                        // The instance registered by this thread is still there, active or hidden
                        assertTrue(ecm.hasComponent(TestRole.class, "stacked"));
                        assertNotNull(ecm.getInstance(TestRole.class, "stacked"));
                        ecm.unregisterComponent(descriptor, instance);
                    }

                    return null;
                }));
            }
            for (Future<?> future : futures) {
                future.get(1, TimeUnit.MINUTES);
            }
        } finally {
            executor.shutdownNow();
        }

        assertFalse(ecm.hasComponent(TestRole.class, "stacked"));
        assertEquals(threadCount * iterations, instances.size());
        // Each instance was unregistered, and none of them was left hidden nor disposed twice
        for (CountingDisposableRoleImpl instance : instances) {
            assertEquals(1, instance.disposeCount.get());
        }

        ecm.dispose();
        for (CountingDisposableRoleImpl instance : instances) {
            assertEquals(1, instance.disposeCount.get());
        }
    }
}
