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

import java.lang.reflect.Field;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.ServiceLoader;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;

import jakarta.inject.Provider;

import org.apache.commons.lang3.exception.ExceptionUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.xwiki.collection.internal.PriorityEntries;
import org.xwiki.component.annotation.ComponentAnnotationLoader;
import org.xwiki.component.annotation.DisposePriority;
import org.xwiki.component.descriptor.ComponentDependency;
import org.xwiki.component.descriptor.ComponentDescriptor;
import org.xwiki.component.descriptor.ComponentInstantiationStrategy;
import org.xwiki.component.descriptor.DefaultComponentDescriptor;
import org.xwiki.component.internal.JakartaGenericProvider;
import org.xwiki.component.internal.JakartaJavaxProvider;
import org.xwiki.component.internal.JavaxGenericProvider;
import org.xwiki.component.internal.JavaxJakartaProvider;
import org.xwiki.component.internal.RoleHint;
import org.xwiki.component.manager.ComponentEventManager;
import org.xwiki.component.manager.ComponentLifecycleException;
import org.xwiki.component.manager.ComponentLookupException;
import org.xwiki.component.manager.ComponentManager;
import org.xwiki.component.manager.ComponentManagerInitializer;
import org.xwiki.component.manager.ComponentRepositoryException;
import org.xwiki.component.manager.NamespacedComponentManager;
import org.xwiki.component.phase.Disposable;
import org.xwiki.component.util.DefaultParameterizedType;
import org.xwiki.component.util.ReflectionUtils;

/**
 * Simple implementation of {@link ComponentManager} to be used when using some XWiki modules standalone.
 *
 * @version $Id$
 * @since 2.0M1
 */
// The fan-out is inherent to a component manager, which necessarily references most of the component APIs.
@SuppressWarnings("checkstyle:ClassFanOutComplexity")
public class EmbeddableComponentManager implements NamespacedComponentManager, Disposable
{
    private static final Logger LOGGER = LoggerFactory.getLogger(EmbeddableComponentManager.class);

    /**
     * Logger to use to log shutdown information (opposite of initialization).
     */
    private static final Logger SHUTDOWN_LOGGER = LoggerFactory.getLogger("org.xwiki.shutdown");

    /**
     * The number of other components registered with the same role type, role hint and implementation at which
     * registering one more is logged as a warning.
     */
    private static final int SAME_IMPLEMENTATION_WARNING_THRESHOLD = 10;

    private static class ComponentEntry<R> implements Comparable<ComponentEntry<R>>
    {
        /**
         * Descriptor of the component.
         */
        private final ComponentDescriptor<R> descriptor;

        /**
         * Cached instance of the component. Lazily initialized when needed.
         * <p>
         * This reference can be accessed and modified by many different threads at the same time so we hold it in an
         * {@link AtomicReference} to ensure it's really shared and synchronized between all of them and not kept in each
         * thread's memory.
         */
        private final AtomicReference<R> instance = new AtomicReference<>();

        /**
         * {@code true} when the instance was provided at registration time, in which case the component manager can't
         * create it again after releasing it.
         */
        private final boolean providedInstance;

        /**
         * What identifies the component: the instance when it was provided at registration time, otherwise the name of
         * the implementation class, so that a class loaded again by another class loader (for example by a new version
         * of an extension) still identifies the same component. It's kept since the instance can be released.
         */
        private final Object identity;

        /**
         * Flag used when computing the disposal order.
         */
        private boolean disposing;

        private boolean constructing;

        ComponentEntry(ComponentDescriptor<R> descriptor, R instance)
        {
            this.descriptor = descriptor;
            this.instance.set(instance);
            this.providedInstance = instance != null;
            this.identity = this.providedInstance ? instance : getImplementationName(descriptor);
        }

        /**
         * @param other the other entry
         * @return {@code true} if both entries identify the same component (see {@link #identity})
         */
        boolean hasSameIdentity(ComponentEntry<?> other)
        {
            if (this.providedInstance != other.providedInstance) {
                return false;
            }

            return this.providedInstance ? this.identity == other.identity
                : Objects.equals(this.identity, other.identity);
        }

        /**
         * @param other the other entry
         * @return {@code true} if both entries have implementation classes with the same name but which are different
         *     classes, for example because the class was loaded again by a new version of an extension, or by a
         *     script executed again
         */
        // Comparing class names is the point of this method: the classes are different but have the same name
        @SuppressWarnings("java:S1872")
        boolean hasOtherClassWithSameName(ComponentEntry<?> other)
        {
            Class<?> implementation = this.descriptor.getImplementation();
            Class<?> otherImplementation = other.descriptor.getImplementation();

            return implementation != null && otherImplementation != null && implementation != otherImplementation
                && implementation.getName().equals(otherImplementation.getName());
        }

        String getImplementationName()
        {
            return getImplementationName(this.descriptor);
        }

        private static String getImplementationName(ComponentDescriptor<?> descriptor)
        {
            Class<?> implementation = descriptor.getImplementation();

            return implementation != null ? implementation.getName() : null;
        }

        int getRoleHintPriority()
        {
            return this.descriptor.getRoleHintPriority();
        }

        @Override
        public int compareTo(ComponentEntry<R> other)
        {
            return Integer.compare(this.descriptor.getRoleTypePriority(), other.descriptor.getRoleTypePriority());
        }

        @Override
        public String toString()
        {
            return this.descriptor.toString();
        }
    }

    /**
     * The result of adding an entry to a {@link ComponentEntries}.
     *
     * @param previousActiveEntry the entry which was active before the change, {@code null} if none
     * @param newActiveEntry the entry which is active after the change
     * @param removedEntries the entries removed to keep the invariants of the stack (see {@link ComponentEntries})
     */
    private record StackChange<R>(ComponentEntry<R> previousActiveEntry, ComponentEntry<R> newActiveEntry,
        List<ComponentEntry<R>> removedEntries)
    {
    }

    /**
     * The entries registered for a role type, by role hint.
     * <p>
     * All the entries registered with the same role hint form a stack, which respects the following invariants:
     * <ol>
     * <li>it contains at most one entry per identity: the instance when it was provided at registration time,
     * otherwise the name of the implementation class</li>
     * <li>all its entries whose implementation classes have the same name have the same implementation class: when a
     * class is loaded again (for example by a new version of an extension, or by a script executed again), the entries
     * using the previous class are seen as previous versions of the same component and are replaced</li>
     * <li>its entries are sorted by role hint priority, the best first, and for the same priority the last registered
     * first. The first entry is the active one, returned by lookups, the other ones are hidden until it's
     * unregistered.</li>
     * </ol>
     */
    private static class ComponentEntries<R> extends PriorityEntries<ComponentEntry<R>>
    {
        /**
         * The registered components hidden by the active one with the same hint, from the best priority to the worst.
         * They are kept so that unregistering the active component makes the next one active again, instead of
         * leaving the hint without any component (e.g. uninstalling an extension overriding a standard component).
         */
        private final Map<String, List<ComponentEntry<R>>> hidden = new HashMap<>();

        ComponentEntries()
        {
        }

        ComponentEntries(int initialCapacity)
        {
            super(initialCapacity);
        }

        ComponentEntry<R> get(R instance)
        {
            this.lock.readLock().lock();

            try {
                for (ComponentEntry<R> entry : this.map.values()) {
                    if (entry.instance.get() == instance) {
                        return entry;
                    }
                }
            } finally {
                this.lock.readLock().unlock();
            }

            return null;
        }

        List<ComponentDescriptor<R>> toComponentDescriptorList()
        {
            this.lock.readLock().lock();

            try {
                List<ComponentDescriptor<R>> list = new ArrayList<>(size());
                for (ComponentEntry<R> entry : getSorted()) {
                    list.add(entry.descriptor);
                }

                return list;
            } finally {
                this.lock.readLock().unlock();
            }
        }

        void put(ComponentDescriptor<R> descriptor)
        {
            put(descriptor, null);
        }

        void put(ComponentDescriptor<R> descriptor, R instance)
        {
            this.lock.writeLock().lock();

            try {
                ComponentEntry<R> currentEntry = this.map.get(descriptor.getRoleHint());

                if (currentEntry == null
                    // In case of same priority, first inserted wins
                    || currentEntry.descriptor.getRoleHintPriority() > descriptor.getRoleHintPriority()) {
                    put(descriptor.getRoleHint(), new ComponentEntry<>(descriptor, instance));
                }
            } finally {
                this.lock.writeLock().unlock();
            }
        }

        void putAll(ComponentEntries<R> newEntries)
        {
            this.lock.writeLock().lock();

            try {
                for (ComponentEntry<R> newEntry : newEntries.map.values()) {
                    ComponentEntry<R> currentEntry = this.map.get(newEntry.descriptor.getRoleHint());

                    if (currentEntry == null
                        // In case of same priority, first inserted wins
                        || currentEntry.descriptor.getRoleHintPriority() > newEntry.descriptor.getRoleHintPriority()) {
                        put(newEntry.descriptor.getRoleHint(), newEntry);
                    }
                }
            } finally {
                this.lock.writeLock().unlock();
            }
        }

        /**
         * Gets the stack of entries registered with the passed hint. The caller must hold the write lock.
         *
         * @param hint the role hint
         * @return a modifiable copy of all the entries registered with the passed hint, the active one first, or an
         *     empty list if there is none
         */
        List<ComponentEntry<R>> getStack(String hint)
        {
            List<ComponentEntry<R>> stack = new ArrayList<>();

            ComponentEntry<R> activeEntry = this.map.get(hint);
            if (activeEntry != null) {
                stack.add(activeEntry);
                stack.addAll(this.hidden.getOrDefault(hint, List.of()));
            }

            return stack;
        }

        /**
         * Replaces the stack of entries registered with the passed hint: its first entry becomes the active one and the
         * other ones are hidden. The caller must hold the write lock.
         *
         * @param hint the role hint
         * @param stack all the entries to register with the passed hint, the active one first, or an empty list to
         *     remove all the entries registered with the passed hint
         */
        void setStack(String hint, List<ComponentEntry<R>> stack)
        {
            if (stack.isEmpty()) {
                remove(hint);
                this.hidden.remove(hint);
            } else {
                if (this.map.get(hint) != stack.get(0)) {
                    // Remove first so that the new active entry goes after the other hints in the iteration order of
                    // the map, as for a newly registered component
                    remove(hint);
                    put(hint, stack.get(0));
                }
                if (stack.size() > 1) {
                    this.hidden.put(hint, new ArrayList<>(stack.subList(1, stack.size())));
                } else {
                    this.hidden.remove(hint);
                }
            }
        }

        /**
         * Adds a new entry for the passed hint, after removing the entries which would break the invariants of the
         * stack with it (see {@link ComponentEntries}).
         *
         * @param hint the role hint
         * @param newEntry the entry to add
         * @return what changed, or {@code null} if nothing changed because the same instance is already registered
         *     with an equal descriptor
         */
        StackChange<R> push(String hint, ComponentEntry<R> newEntry)
        {
            this.lock.writeLock().lock();

            try {
                List<ComponentEntry<R>> stack = getStack(hint);

                if (newEntry.providedInstance && stack.stream()
                    .anyMatch(e -> e.hasSameIdentity(newEntry) && e.descriptor.equals(newEntry.descriptor))) {
                    // Replacing the existing entry would dispose an instance which is still registered
                    return null;
                }

                ComponentEntry<R> previousActiveEntry = stack.isEmpty() ? null : stack.get(0);

                List<ComponentEntry<R>> removedEntries = new ArrayList<>();
                for (Iterator<ComponentEntry<R>> it = stack.iterator(); it.hasNext();) {
                    ComponentEntry<R> entry = it.next();
                    if (entry.hasSameIdentity(newEntry) || entry.hasOtherClassWithSameName(newEntry)) {
                        removedEntries.add(entry);
                        it.remove();
                    }
                }

                // In case of same priority, the last registered entry is the active one
                int index = 0;
                while (index < stack.size()
                    && stack.get(index).getRoleHintPriority() < newEntry.getRoleHintPriority()) {
                    index++;
                }
                stack.add(index, newEntry);

                setStack(hint, stack);

                logSameImplementation(stack, newEntry);

                return new StackChange<>(previousActiveEntry, stack.get(0), removedEntries);
            } finally {
                this.lock.writeLock().unlock();
            }
        }

        /**
         * Logs when the new entry is registered next to other entries with the same implementation (or without
         * implementation). It's expected for components sharing a generic implementation (for example components
         * defined in wiki pages), but it's also what happens when the same component is registered again with a new
         * instance without unregistering the previous one, which then stays in memory.
         */
        private void logSameImplementation(List<ComponentEntry<R>> stack, ComponentEntry<R> newEntry)
        {
            String implementationName = newEntry.getImplementationName();
            long others = stack.stream()
                .filter(e -> e != newEntry && Objects.equals(e.getImplementationName(), implementationName)).count();

            if (others > 0) {
                LOGGER.debug("Component [{}] registered next to [{}] other component(s) with the same implementation,"
                    + " role type and role hint", newEntry.descriptor, others);

                if (others == SAME_IMPLEMENTATION_WARNING_THRESHOLD) {
                    LOGGER.warn("Component [{}] registered next to [{}] other components with the same implementation,"
                        + " role type and role hint. They may be the same component registered again with new instances"
                        + " without unregistering the previous ones, which are then kept in memory.",
                        newEntry.descriptor, others);
                }
            }
        }

        /**
         * Forget all the hidden entries.
         *
         * @return the entries which were hidden
         */
        List<ComponentEntry<R>> clearHidden()
        {
            this.lock.writeLock().lock();

            try {
                List<ComponentEntry<R>> entries = new ArrayList<>();
                this.hidden.values().forEach(entries::addAll);
                this.hidden.clear();

                return entries;
            } finally {
                this.lock.writeLock().unlock();
            }
        }
    }

    /**
     * @see #getNamespace()
     */
    private String namespace;

    private ComponentEventManager eventManager;

    /**
     * Used as fallback for lookup methods.
     */
    private ComponentManager parent;

    private ConcurrentMap<Type, ComponentEntries> componentEntries = new ConcurrentHashMap<>();


    /**
     * Finds all lifecycle handlers to use when instantiating a Component.
     */
    private ServiceLoader<LifecycleHandler> lifecycleHandlers = ServiceLoader.load(LifecycleHandler.class);

    /**
     * Creates a component manager that is not associated with any namespace (its namespace is {@code null}), and
     * registers itself as a {@link ComponentManager} component so that it can be looked up like any other component.
     */
    public EmbeddableComponentManager()
    {
        registerThis();
    }

    /**
     * @param namespace the namespace associated with this component manager
     * @since 6.4M2
     */
    public EmbeddableComponentManager(String namespace)
    {
        registerThis();

        this.namespace = namespace;
    }

    @Override
    public String getNamespace()
    {
        return this.namespace;
    }

    /**
     * Allow to lookup the this as default {@link ComponentManager} implementation.
     */
    private void registerThis()
    {
        DefaultComponentDescriptor<ComponentManager> cd = new DefaultComponentDescriptor<>();
        cd.setRoleType(ComponentManager.class);

        registerComponent(cd, this);
    }

    /**
     * Load all component annotations and register them as components.
     *
     * @param classLoader the class loader to use to look for component definitions
     */
    public void initialize(ClassLoader classLoader)
    {
        ComponentAnnotationLoader loader = new ComponentAnnotationLoader();
        loader.initialize(this, classLoader);

        // Extension point to allow component to manipulate ComponentManager initialized state.
        try {
            List<ComponentManagerInitializer> initializers = this.getInstanceList(ComponentManagerInitializer.class);
            for (ComponentManagerInitializer initializer : initializers) {
                initializer.initialize(this);
            }
        } catch (ComponentLookupException e) {
            // Should never happen
            LOGGER.error("Failed to lookup ComponentManagerInitializer components", e);
        }
    }

    @Override
    public boolean hasComponent(Type role)
    {
        return hasComponent(role, null);
    }

    @Override
    public boolean hasComponent(Type roleType, String roleHint)
    {
        if (getComponentEntry(roleType, roleHint, true) != null) {
            return true;
        }

        return getParent() != null && getParent().hasComponent(roleType, roleHint);
    }

    @Override
    public <T> T getInstance(Type roleType) throws ComponentLookupException
    {
        return getInstance(roleType, null);
    }

    @Override
    public <T> T getInstance(Type roleType, String roleHint) throws ComponentLookupException
    {
        T instance;

        ComponentEntry<T> componentEntry = (ComponentEntry<T>) getComponentEntry(roleType, roleHint, true);

        if (componentEntry == null) {
            if (getParent() != null) {
                // Try the parent
                instance = getParent().getInstance(roleType, roleHint);
            } else {
                throw new ComponentLookupException(
                    "Can't find descriptor for the component with type [%s] and hint [%s]".formatted(roleType,
                        roleHint));
            }
        } else if (getParent() != null) {
            // Get parent descriptor
            ComponentDescriptor<T> parentDescriptor = getParent().getComponentDescriptor(roleType, roleHint);

            if (parentDescriptor != null
                && parentDescriptor.getRoleHintPriority() < componentEntry.descriptor.getRoleHintPriority()) {
                // The parent component has priority over the current one
                instance = getParent().getInstance(roleType, roleHint);
            } else {
                // The current component has priority over the parent one
                instance = getInstance(componentEntry);
            }
        } else {
            instance = getInstance(componentEntry);
        }

        return instance;
    }

    private <T> T getInstance(ComponentEntry<T> componentEntry) throws ComponentLookupException
    {
        try {
            return getComponentInstance(componentEntry);
        } catch (Throwable e) {
            throw new ComponentLookupException(
                String.format("Failed to lookup component [%s] identified by type [%s] and hint [%s]",
                    componentEntry.descriptor.getImplementation().getName(), componentEntry.descriptor.getRoleType(),
                    componentEntry.descriptor.getRoleHint()),
                e);
        }
    }

    @Override
    public <T> List<T> getInstanceList(Type role) throws ComponentLookupException
    {
        // Reuse getInstanceMap to make sure to not return components from parent Component Manager overridden by this
        // Component Manager
        Map<String, T> objects = getInstanceMap(role);

        return objects.isEmpty() ? Collections.<T>emptyList() : new ArrayList<>(objects.values());
    }

    private <T> List<ComponentDescriptor<T>> getParentDescriptors(Type roleType)
    {
        return getParent() != null ? getParent().getComponentDescriptorList(roleType) : Collections.emptyList();
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> Map<String, T> getInstanceMap(Type roleType) throws ComponentLookupException
    {
        Map<String, T> entries;

        ComponentEntries<T> localEntries = this.componentEntries.get(roleType);
        if (localEntries == null || localEntries.isEmpty()) {
            if (getParent() != null) {
                // We have only parent entries
                entries = getParent().getInstanceMap(roleType);
            } else {
                // We have neither parent nor local entries
                entries = Collections.emptyMap();
            }
        } else {
            localEntries.getLock().readLock().lock();

            try {
                // Get parent descriptors
                List<ComponentDescriptor<T>> parentDescriptors = getParentDescriptors(roleType);
                if (!parentDescriptors.isEmpty()) {
                    // We have both parent and local entries
                    ComponentEntries<T> mergedEntries =
                        new ComponentEntries<>(localEntries.size() + parentDescriptors.size());

                    // Add local entries
                    mergedEntries.putAll(localEntries);

                    // Add parent entries
                    putParentEntries(mergedEntries, roleType, parentDescriptors);

                    entries = toInstanceMap(mergedEntries);
                } else {
                    // We have only local entries
                    entries = toInstanceMap(localEntries);
                }
            } finally {
                localEntries.getLock().readLock().unlock();
            }
        }

        return entries;
    }

    private <T> Map<String, T> toInstanceMap(ComponentEntries<T> componentEntries) throws ComponentLookupException
    {
        Map<String, T> map = new LinkedHashMap<>();

        for (ComponentEntry<T> roleEntry : componentEntries.getSorted()) {
            T instance = getMapInstance(roleEntry);
            if (instance != null) {
                map.put(roleEntry.descriptor.getRoleHint(), instance);
            }
        }

        return map;
    }

    private <T> T getMapInstance(ComponentEntry<T> roleEntry) throws ComponentLookupException
    {
        try {
            return getComponentInstance(roleEntry);
        } catch (Exception | Error e) {
            handleMapInstanceFailure(roleEntry.descriptor, e);
        }

        return null;
    }

    private <T> void putParentEntries(ComponentEntries<T> entries, Type roleType,
        List<ComponentDescriptor<T>> parentDescriptors) throws ComponentLookupException
    {
        for (ComponentDescriptor<T> parentDescriptor : parentDescriptors) {
            T parentInstance = getParentMapInstance(roleType, parentDescriptor);
            if (parentInstance != null) {
                entries.put(parentDescriptor, parentInstance);
            }
        }
    }

    private <T> T getParentMapInstance(Type roleType, ComponentDescriptor<T> parentDescriptor)
        throws ComponentLookupException
    {
        String roleHint = parentDescriptor.getRoleHint();

        try {
            return getParent().getInstance(roleType, roleHint);
        } catch (ComponentLookupException e) {
            if (!getParent().hasComponent(roleType, roleHint)) {
                // The component was unregistered from the parent Component Manager after its descriptor was listed
                // (e.g. by another thread uninstalling an extension), so it's not part of the components anymore.
                LOGGER.info("Skipped the component with type [{}] and hint [{}] since it was unregistered from the"
                    + " parent Component Manager while looking up the components of this type", roleType, roleHint);
            } else {
                handleMapInstanceFailure(parentDescriptor, e);
            }
        }

        return null;
    }

    private void handleMapInstanceFailure(ComponentDescriptor<?> descriptor, Throwable failure)
        throws ComponentLookupException
    {
        if (descriptor.isMandatory()) {
            throw new ComponentLookupException("Failed to lookup component with type [%s] and hint [%s]"
                .formatted(descriptor.getRoleType(), descriptor.getRoleHint()), failure);
        } else {
            LOGGER.error("Failed to lookup component with type [{}] and hint [{}]", descriptor.getRoleType(),
                descriptor.getRoleHint(), failure);
        }
    }

    private ComponentEntry<?> tryOtherProvider(Type roleType, String roleHint)
    {
        ComponentEntry<?> entry = null;

        if (roleType instanceof ParameterizedType parameterizedRoleType) {
            if (parameterizedRoleType.getRawType() == Provider.class) {
                // Try to get the javax version of the provider
                ParameterizedType javaxProviderType = new DefaultParameterizedType(null, javax.inject.Provider.class,
                    parameterizedRoleType.getActualTypeArguments()[0]);
                ComponentEntry<?> javaxEntry = getComponentEntry(javaxProviderType, roleHint);

                if (javaxEntry != null) {
                    // Wrap it as a jakarta provider
                    DefaultComponentDescriptor descriptor = new DefaultComponentDescriptor<>(javaxEntry.descriptor);
                    descriptor.setRoleType(Provider.class);
                    descriptor.setImplementation(JavaxJakartaProvider.class);

                    entry = new ComponentEntry(descriptor, new JavaxJakartaProvider(this, javaxProviderType, roleHint));
                }
            } else if (parameterizedRoleType.getRawType() == javax.inject.Provider.class) {
                // Try to get the jakarta version of the provider
                ParameterizedType jakartaProviderType = new DefaultParameterizedType(null, Provider.class,
                    parameterizedRoleType.getActualTypeArguments()[0]);
                ComponentEntry<?> jakartaEntry = getComponentEntry(jakartaProviderType, roleHint);

                if (jakartaEntry != null) {
                    // Wrap it as a javax provider
                    DefaultComponentDescriptor descriptor = new DefaultComponentDescriptor<>(jakartaEntry.descriptor);
                    descriptor.setRoleType(javax.inject.Provider.class);
                    descriptor.setImplementation(JakartaJavaxProvider.class);

                    entry =
                        new ComponentEntry(descriptor, new JakartaJavaxProvider(this, jakartaProviderType, roleHint));
                }
            }
        }

        return entry;
    }

    private ComponentEntry<?> getComponentEntry(Type role, String hint, boolean javaxBridge)
    {
        ComponentEntry<?> entry = getComponentEntry(role, hint);

        if (entry == null && javaxBridge) {
            // Retro compatibility: proxy javax or jakarta Provider to the other side
            entry = tryOtherProvider(role, hint);
        }

        return entry;
    }

    private ComponentEntry<?> getComponentEntry(Type role, String hint)
    {
        ComponentEntries<?> entries = this.componentEntries.get(role);
        if (entries != null) {
            return entries.get(hint != null ? hint : RoleHint.DEFAULT_HINT);
        }

        return null;
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> ComponentDescriptor<T> getComponentDescriptor(Type role, String hint)
    {
        ComponentDescriptor<T> result = null;

        ComponentEntry<?> componentEntry = getComponentEntry(role, hint);
        if (componentEntry == null) {
            // Check in parent!
            if (getParent() != null) {
                // We have only parent entries
                result = getParent().getComponentDescriptor(role, hint);
            }
        } else {
            result = (ComponentDescriptor<T>) componentEntry.descriptor;
        }

        return result;
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> List<ComponentDescriptor<T>> getComponentDescriptorList(Type roleType)
    {
        List<ComponentDescriptor<T>> descriptors;

        ComponentEntries<T> localEntries = this.componentEntries.get(roleType);
        List<ComponentDescriptor<T>> parentDescriptors = getParentDescriptors(roleType);
        if (localEntries == null || localEntries.isEmpty()) {
            if (!parentDescriptors.isEmpty()) {
                // We have only parent entries
                descriptors = parentDescriptors;
            } else {
                // We have neither parent nor local entries
                descriptors = Collections.emptyList();
            }
        } else {
            // Get parent descriptors
            if (!parentDescriptors.isEmpty()) {
                // We have both parent and local entries
                ComponentEntries<T> mergedEntries =
                    new ComponentEntries<>(localEntries.size() + parentDescriptors.size());

                // Add local entries
                mergedEntries.putAll(localEntries);

                // Add parent entries
                for (ComponentDescriptor<T> parentDescriptor : parentDescriptors) {
                    mergedEntries.put(parentDescriptor);
                }

                descriptors = mergedEntries.toComponentDescriptorList();
            } else {
                // We have only local entries
                descriptors = localEntries.toComponentDescriptorList();
            }
        }

        return descriptors;
    }

    @Override
    public ComponentEventManager getComponentEventManager()
    {
        return this.eventManager;
    }

    @Override
    public void setComponentEventManager(ComponentEventManager eventManager)
    {
        this.eventManager = eventManager;
    }

    @Override
    public ComponentManager getParent()
    {
        return this.parent;
    }

    @Override
    public void setParent(ComponentManager parentComponentManager)
    {
        this.parent = parentComponentManager;
    }

    private <T> T createInstance(ComponentDescriptor<T> descriptor) throws Exception
    {
        T instance = descriptor.getImplementation().newInstance();

        // Set each dependency
        for (ComponentDependency<?> dependency : descriptor.getComponentDependencies()) {

            // TODO: Handle dependency cycles

            // Handle different field types
            Object fieldValue = getDependencyInstance(descriptor, instance, dependency);

            if (fieldValue != null) {
                injectDependency(instance, dependency, fieldValue);
            }
        }

        // Call Lifecycle Handlers
        for (LifecycleHandler lifecycleHandler : this.lifecycleHandlers) {
            lifecycleHandler.handle(instance, descriptor, this);
        }

        return instance;
    }

    // Injecting private fields is what field injection is about: the descriptor factory made the field accessible.
    @SuppressWarnings("java:S3011")
    private void injectDependency(Object instance, ComponentDependency<?> dependency, Object value)
        throws IllegalAccessException
    {
        Field field = dependency.getField();
        if (field != null) {
            // The field of the dependency, which can be hidden by a field with the same name in a subclass.
            field.set(instance, value);
        } else {
            ReflectionUtils.setFieldValue(instance, dependency.getName(), value);
        }
    }

    protected Object getDependencyInstance(ComponentDescriptor<?> descriptor, Object parentInstance,
        ComponentDependency<?> dependency) throws ComponentLookupException
    {
        // TODO: Handle dependency cycles

        // Handle different field types
        Object fieldValue;

        ComponentEntry<?> dependencyEntry = getComponentEntry(dependency.getRoleType(), dependency.getRoleHint(), true);

        if (dependencyEntry != null) {
            // There is a component explicitly registered for this role type
            fieldValue = getInstance(dependency.getRoleType(), dependency.getRoleHint());
        } else {
            // There is no component explicitly registered for this role type, check for various types with a special
            // meaning
            Class<?> dependencyRoleClass = ReflectionUtils.getTypeClass(dependency.getRoleType());

            if (dependencyRoleClass.isAssignableFrom(Logger.class)) {
                fieldValue = createLogger(parentInstance.getClass());
            } else if (dependencyRoleClass.isAssignableFrom(List.class)) {
                fieldValue = getInstanceList(ReflectionUtils.getLastTypeGenericArgument(dependency.getRoleType()));
            } else if (dependencyRoleClass.isAssignableFrom(Map.class)) {
                fieldValue = getInstanceMap(ReflectionUtils.getLastTypeGenericArgument(dependency.getRoleType()));
            } else if (dependencyRoleClass.isAssignableFrom(Provider.class)) {
                // Check if there's a Provider registered for the type
                if (hasComponent(dependency.getRoleType(), dependency.getRoleHint())) {
                    fieldValue = getInstance(dependency.getRoleType(), dependency.getRoleHint());
                } else {
                    fieldValue = createJakartaGenericProvider(descriptor, dependency);
                }
            } else if (dependencyRoleClass.isAssignableFrom(javax.inject.Provider.class)) {
                // Check if there's a Provider registered for the type
                if (hasComponent(dependency.getRoleType(), dependency.getRoleHint())) {
                    fieldValue = getInstance(dependency.getRoleType(), dependency.getRoleHint());
                } else {
                    fieldValue = createGenericProvider(descriptor, dependency);
                }
            } else if (dependencyRoleClass.isAssignableFrom(ComponentDescriptor.class)) {
                fieldValue = new DefaultComponentDescriptor<>(descriptor);
            } else {
                fieldValue = getInstance(dependency.getRoleType(), dependency.getRoleHint());
            }
        }

        return fieldValue;
    }

    protected javax.inject.Provider<?> createGenericProvider(ComponentDescriptor<?> descriptor,
        ComponentDependency<?> dependency)
    {
        return new JavaxGenericProvider<>(this, new RoleHint<>(
            ReflectionUtils.getLastTypeGenericArgument(dependency.getRoleType()), dependency.getRoleHint()));
    }

    protected Provider<?> createJakartaGenericProvider(ComponentDescriptor<?> descriptor,
        ComponentDependency<?> dependency)
    {
        return new JakartaGenericProvider<>(this, new RoleHint<>(
            ReflectionUtils.getLastTypeGenericArgument(dependency.getRoleType()), dependency.getRoleHint()));
    }

    /**
     * Create a Logger instance to inject.
     */
    protected Object createLogger(Class<?> instanceClass)
    {
        return LoggerFactory.getLogger(instanceClass);
    }

    /**
     * @deprecated use {@link #getInstance(Type, String)} instead
     */
    @Deprecated
    protected <T> T getComponentInstance(RoleHint<T> roleHint) throws ComponentLookupException
    {
        return getInstance(roleHint.getRoleType(), roleHint.getHint());
    }

    private <T> T getComponentInstance(ComponentEntry<T> componentEntry) throws Exception
    {
        T instance;

        ComponentDescriptor<T> descriptor = componentEntry.descriptor;

        if (descriptor.getInstantiationStrategy() == ComponentInstantiationStrategy.SINGLETON) {
            if (componentEntry.instance.get() != null) {
                // If the instance exists return it
                instance = componentEntry.instance.get();
            } else {
                synchronized (componentEntry) {
                    // Re-check in case it has been created while we were waiting
                    if (componentEntry.instance.get() != null) {
                        instance = componentEntry.instance.get();
                    } else if (componentEntry.constructing) {
                        throw new ComponentLookupException(
                            "Detected component construction cycle for component [%s] of hint [%s]."
                                .formatted(descriptor.getRoleType(), descriptor.getRoleHint()));
                    } else {
                        componentEntry.constructing = true;
                        try {
                            componentEntry.instance.set(createInstance(descriptor));
                        } finally {
                            componentEntry.constructing = false;
                        }
                        instance = componentEntry.instance.get();
                    }
                }
            }
        } else {
            instance = createInstance(descriptor);
        }

        return instance;
    }

    // Add

    @Override
    public <T> void registerComponent(ComponentDescriptor<T> componentDescriptor) throws ComponentRepositoryException
    {
        registerComponent(componentDescriptor, null);
    }

    @Override
    public <T> void registerComponent(ComponentDescriptor<T> componentDescriptor, T componentInstance)
    {
        ComponentEntry<T> newEntry =
            new ComponentEntry<>(new DefaultComponentDescriptor<>(componentDescriptor), componentInstance);
        Type roleType = newEntry.descriptor.getRoleType();
        String roleHint = toHint(newEntry.descriptor.getRoleHint());

        // A Provider bridged from the other side (javax/jakarta) is not taken into account: it's only a fallback for
        // lookups, and ignoring the new Provider would lose it for good when the bridged one is unregistered.
        ComponentEntries<T> entries = this.componentEntries.computeIfAbsent(roleType, k -> new ComponentEntries());
        StackChange<T> change = entries.push(roleHint, newEntry);

        if (change != null) {
            for (ComponentEntry<T> removedEntry : change.removedEntries()) {
                // The same instance can be registered again with another descriptor (for example another priority)
                if (removedEntry.instance.get() != newEntry.instance.get()) {
                    releaseEntry(removedEntry);
                }
            }

            if (change.previousActiveEntry() != change.newActiveEntry()) {
                changeActiveEntry(change);
            }
        }
    }

    private <T> void changeActiveEntry(StackChange<T> change)
    {
        ComponentEntry<T> previousActiveEntry = change.previousActiveEntry();
        if (previousActiveEntry != null) {
            if (!change.removedEntries().contains(previousActiveEntry)) {
                hideEntry(previousActiveEntry);
            }

            // Send event about the unregistration of the component which is not active anymore
            notifyComponentUnregistered(previousActiveEntry);
        }

        // Send event about the registration of the component which is now active
        notifyComponentRegistered(change.newActiveEntry());
    }

    private static String toHint(String hint)
    {
        return hint != null ? hint : RoleHint.DEFAULT_HINT;
    }

    private void notifyComponentRegistered(ComponentEntry<?> entry)
    {
        if (this.eventManager != null) {
            this.eventManager.notifyComponentRegistered(entry.descriptor, this);
        }
    }

    private void notifyComponentUnregistered(ComponentEntry<?> entry)
    {
        if (this.eventManager != null) {
            this.eventManager.notifyComponentUnregistered(entry.descriptor, this);
        }
    }

    // Remove

    @Override
    @SuppressWarnings("unchecked")
    public void unregisterComponent(Type role, String hint)
    {
        ComponentEntries<Object> entries = this.componentEntries.get(role);

        if (entries != null) {
            String roleHint = toHint(hint);

            List<ComponentEntry<Object>> stack;

            // Make sure to remove the entries from the map before destroying them to reduce at the minimum the risk of
            // lookupping something invalid
            entries.getLock().writeLock().lock();

            try {
                stack = entries.getStack(roleHint);
                entries.setStack(roleHint, List.of());
            } finally {
                entries.getLock().writeLock().unlock();
            }

            // Clean any resource associated to the component instances and descriptors
            stack.forEach(this::releaseEntry);

            if (!stack.isEmpty()) {
                // Send event about component unregistration (the other ones were not visible)
                notifyComponentUnregistered(stack.get(0));
            }
        }
    }

    @Override
    public void unregisterComponent(ComponentDescriptor<?> componentDescriptor)
    {
        unregisterEntry(componentDescriptor, e -> true);
    }

    @Override
    public <T> void unregisterComponent(ComponentDescriptor<T> componentDescriptor, T componentInstance)
    {
        if (componentInstance == null) {
            unregisterComponent(componentDescriptor);
        } else {
            unregisterEntry(componentDescriptor, e -> e.providedInstance && e.identity == componentInstance);
        }
    }

    /**
     * Unregisters all the entries registered with a descriptor equal to the passed one and matching the passed filter,
     * including the hidden ones.
     *
     * @param componentDescriptor the descriptor of the components to unregister
     * @param filter the condition the entries with an equal descriptor must also match to be unregistered
     */
    @SuppressWarnings("unchecked")
    private void unregisterEntry(ComponentDescriptor<?> componentDescriptor, Predicate<ComponentEntry<?>> filter)
    {
        ComponentEntries<Object> entries = this.componentEntries.get(componentDescriptor.getRoleType());

        if (entries != null) {
            String roleHint = toHint(componentDescriptor.getRoleHint());

            List<ComponentEntry<Object>> removedEntries;
            ComponentEntry<Object> deactivatedEntry = null;
            ComponentEntry<Object> newActiveEntry = null;

            // Make sure to remove the entries from the map before destroying them to reduce at the minimum the risk of
            // lookupping something invalid
            entries.getLock().writeLock().lock();

            try {
                List<ComponentEntry<Object>> stack = entries.getStack(roleHint);
                removedEntries =
                    stack.stream().filter(e -> e.descriptor.equals(componentDescriptor) && filter.test(e)).toList();
                if (removedEntries.isEmpty()) {
                    return;
                }

                if (removedEntries.contains(stack.get(0))) {
                    deactivatedEntry = stack.get(0);
                }
                stack.removeAll(removedEntries);
                entries.setStack(roleHint, stack);

                if (deactivatedEntry != null && !stack.isEmpty()) {
                    newActiveEntry = stack.get(0);
                }
            } finally {
                entries.getLock().writeLock().unlock();
            }

            // Clean any resource associated to the component instances and descriptors
            removedEntries.forEach(this::releaseEntry);

            if (deactivatedEntry != null) {
                // Send event about component unregistration (the other removed entries were not visible)
                notifyComponentUnregistered(deactivatedEntry);

                if (newActiveEntry != null) {
                    // Send event about the registration of the component which is active again
                    notifyComponentRegistered(newActiveEntry);
                }
            }
        }
    }

    @Override
    public void release(Object component) throws ComponentLifecycleException
    {
        // First find the descriptor matching the passed component. The hidden components are not taken into account
        // since they're not used.
        ComponentEntry<?> componentEntry = null;
        for (ComponentEntries entries : this.componentEntries.values()) {
            componentEntry = entries.get(component);
            if (componentEntry != null) {
                break;
            }
        }

        // Note that we're not removing inside the for loop above since it would cause a Concurrent
        // exception since we'd modify the map accessed by the iterator.
        if (componentEntry != null) {
            // Release the entry
            releaseInstance(componentEntry);

            // Warn others about it:
            // - fire an unregistration event, to tell the world that this reference is now dead
            // - fire a registration event, to tell the world that it could get a new reference for this component
            // now
            // We need to do this since code holding a reference on the released component may need to know it's
            // been removed and thus discard its own reference to that component and look it up again.
            // Another solution would be to introduce a new event for Component creation/destruction (right now
            // we only send events for Component registration/unregistration).
            if (this.eventManager != null) {
                this.eventManager.notifyComponentUnregistered(componentEntry.descriptor, this);
                this.eventManager.notifyComponentRegistered(componentEntry.descriptor, this);
            }
        }
    }

    private void releaseInstance(ComponentEntry<?> componentEntry) throws ComponentLifecycleException
    {
        // Make sure the singleton component instance can't be "lost" (impossible to dispose because returned but not
        // stored).
        synchronized (componentEntry) {
            Object instance = componentEntry.instance.get();

            // Give a chance to the component to clean up
            if (instance instanceof Disposable disposable) {
                disposable.dispose();
            }

            componentEntry.instance.set(null);
        }
    }

    /**
     * Release the instance of a component which is not registered anymore.
     * <p>
     * Note: register/unregister methods should throw a {@link ComponentLifecycleException} instead of logging it but
     * that would break backward compatibility to add it.
     */
    private void releaseEntry(ComponentEntry<?> componentEntry)
    {
        // We don't want the component manager to dispose itself just because it's not registered as component anymore
        if (componentEntry.instance.get() != this) {
            try {
                releaseInstance(componentEntry);
            } catch (Exception e) {
                LOGGER.warn("Instance released but disposal failed. Some resources may not have been released: [{}]",
                    ExceptionUtils.getRootCauseMessage(e));
            }
        }
    }

    /**
     * Release the instance of a component hidden by another component registered with the same role type and role
     * hint, so that it does not keep running while not being active. An instance provided at registration time is kept
     * since it could not be created again when the component becomes active again.
     */
    private void hideEntry(ComponentEntry<?> componentEntry)
    {
        if (!componentEntry.providedInstance) {
            releaseEntry(componentEntry);
        }
    }

    private void addForDisposalReversedOrder(ComponentEntry<?> componentEntry, List<RoleHint<?>> keys)
    {
        if (!componentEntry.disposing) {
            componentEntry.disposing = true;
            ComponentDescriptor<?> descriptor = componentEntry.descriptor;
            for (ComponentDependency<?> dependency : descriptor.getComponentDependencies()) {
                ComponentEntry<?> dependencyEntry =
                    getComponentEntry(dependency.getRoleType(), dependency.getRoleHint());
                if (dependencyEntry != null) {
                    addForDisposalReversedOrder(dependencyEntry, keys);
                }
            }
            keys.add(new RoleHint<>(descriptor.getRoleType(), descriptor.getRoleHint()));
        }
    }

    private void addForDisposalReversedOrder(List<RoleHint<?>> keys)
    {
        for (ComponentEntries<?> entries : this.componentEntries.values()) {
            entries.getLock().readLock().lock();

            try {
                entries.forEachEntry(e -> addForDisposalReversedOrder(e, keys));
            } finally {
                entries.getLock().readLock().unlock();
            }
        }
    }

    @Override
    public void dispose()
    {
        List<RoleHint<?>> keys = new ArrayList<>(this.componentEntries.size() * 2);

        // Add components based on dependencies relations.
        addForDisposalReversedOrder(keys);
        Collections.reverse(keys);

        // Exclude this component
        RoleHint<ComponentManager> cmRoleHint = new RoleHint<>(ComponentManager.class);
        ComponentEntry<?> cmEntry = getComponentEntry(cmRoleHint.getRoleType(), cmRoleHint.getHint());
        if (cmEntry != null && cmEntry.instance.get() == this) {
            cmEntry.disposing = false;
            keys.remove(cmRoleHint);
        }

        // Sort component by DisposePriority
        Collections.sort(keys, new Comparator<RoleHint<?>>()
        {
            @Override
            public int compare(RoleHint<?> rh1, RoleHint<?> rh2)
            {
                return Integer.compare(getPriority(rh1), getPriority(rh2));
            }

            private int getPriority(RoleHint<?> rh)
            {
                Object instance = getComponentEntry(rh.getRoleType(), rh.getHint()).instance.get();
                if (instance == null) {
                    // The component has not been instantiated yet. We don't need to dispose it in this case... :)
                    // Return the default priority since it doesn't matter.
                    return DisposePriority.DEFAULT_PRIORITY;
                } else {
                    DisposePriority priorityAnnotation = instance.getClass().getAnnotation(DisposePriority.class);
                    return (priorityAnnotation == null) ? DisposePriority.DEFAULT_PRIORITY : priorityAnnotation.value();
                }
            }
        });

        // Dispose first the instances provided for components hidden by other ones (the other hidden components have
        // no instance), so that the components they may need when being disposed are still available. They're not
        // taken into account in the dependency order since they're not returned by lookups anymore, even if other
        // components may still hold them, from when they were active.
        for (ComponentEntries<?> entries : this.componentEntries.values()) {
            entries.clearHidden().forEach(this::releaseEntry);
        }

        // Dispose old components
        for (RoleHint<?> key : keys) {
            ComponentEntry<?> componentEntry = getComponentEntry(key.getRoleType(), key.getHint());

            synchronized (componentEntry) {
                Object instance = componentEntry.instance.get();

                // Protection to prevent infinite recursion in case a component implementation points to this
                // instance.
                if (instance instanceof Disposable disposable && componentEntry.instance.get() != this) {
                    try {
                        SHUTDOWN_LOGGER.debug("Disposing component [{}]...", instance.getClass().getName());
                        disposable.dispose();
                        SHUTDOWN_LOGGER.debug("Component [{}] has been disposed", instance.getClass().getName());
                    } catch (ComponentLifecycleException e) {
                        LOGGER.error("Failed to dispose component with role type [{}] and role hint [{}]",
                            componentEntry.descriptor.getRoleType(), componentEntry.descriptor.getRoleHint(), e);
                    }
                }
            }
        }

        // Remove disposed components from the map. Doing it in two steps to give as many chances as possible to the
        // components that have to use a component already disposed (usually because it dynamically requires it and
        // there is no way for the ComponentManager to know that dependency).
        for (RoleHint<?> key : keys) {
            this.componentEntries.get(key.getRoleType()).remove(key.getHint());
        }
    }
}
