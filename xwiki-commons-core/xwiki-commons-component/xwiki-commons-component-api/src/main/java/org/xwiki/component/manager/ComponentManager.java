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
package org.xwiki.component.manager;

import java.lang.reflect.Type;
import java.util.List;
import java.util.Map;

import org.xwiki.component.annotation.Role;
import org.xwiki.component.descriptor.ComponentDescriptor;
import org.xwiki.stability.Unstable;

/**
 * Provide way to access and modify components repository.
 *
 * @version $Id$
 */
@Role
public interface ComponentManager
{
    /**
     * @param role the class (aka role) that the component implements
     * @return true if the component is registered or false otherwise
     * @since 4.0M1
     */
    boolean hasComponent(Type role);

    /**
     * @param role the class (aka role) that the component implements
     * @param hint the hint that differentiates a component implementation from another one (each component is
     *     registered with a hint; the "default" hint being the default)
     * @return true if the component is registered for the passed hint or false otherwise
     * @since 4.0M1
     */
    boolean hasComponent(Type role, String hint);

    /**
     * Find a component instance that implements that passed type. If the component has a singleton lifecycle then this
     * method always return the same instance.
     *
     * @param <T> the component role type
     * @param roleType the class (aka role) that the component implements
     * @return the component instance
     * @throws ComponentLookupException if any error happen during component search (the component does not exist,
     *     the instance fail to initialize)
     * @since 4.0RC1
     */
    <T> T getInstance(Type roleType) throws ComponentLookupException;

    /**
     * Find a component instance that implements that passed interface class. If the component has a singleton lifecycle
     * then this method always return the same instance.
     *
     * @param <T> the component role type
     * @param roleType the class (aka role) that the component implements
     * @param roleHint the hint that differentiates a component implementation from another one (each component is
     *     registered with a hint; the "default" hint being the default)
     * @return the component instance
     * @throws ComponentLookupException if any error happen during component search (the component does not exist,
     *     the instance fail to initialize)
     * @since 4.0RC1
     */
    <T> T getInstance(Type roleType, String roleHint) throws ComponentLookupException;

    /**
     * Release the provided singleton instance but don't unregister the component descriptor. This means that next time
     * the component is looked up a new instance will be created.
     *
     * @param componentInstance the component to release passed as a component instance.
     * @throws ComponentLifecycleException if the component's ending lifecycle raises an error
     * @since 4.0M1
     */
    void release(Object componentInstance) throws ComponentLifecycleException;

    /**
     * Find all the components implementing the provided role.
     * <p>
     * Since 15.0RC1, by default, if one of the components fail it won't fail the whole {@link #getInstanceList(Type)}
     * (the failing component simply won't be returned). It's possible to force failing {@link #getInstanceList(Type)}
     * by using the {@link org.xwiki.component.annotation.ComponentMandatory} annotation either on the component or at a
     * lower level, like the role interface.
     * <p>
     * Since 15.4RC1, the resulting list is sorted according to components priority.
     *
     * @param role the type of the components role
     * @param <T> the type of the components role
     * @return the components
     * @throws ComponentLookupException if any error happen during component search
     * @since 4.0RC1
     */
    <T> List<T> getInstanceList(Type role) throws ComponentLookupException;

    /**
     * Find all the components implementing the provided role and organize then in a {@link Map} with role hint as key.
     * <p>
     * Since 15.0RC1, by default, if one of the components fail it won't fail the whole {@link #getInstanceMap(Type)}
     * (the failing component simply won't be returned). It's possible to force failing {@link #getInstanceMap(Type)} by
     * using the {@link org.xwiki.component.annotation.ComponentMandatory} annotation either on the component or at a
     * lower level, like the role interface.
     *
     * @param role the type of the components role
     * @param <T> the type of the components role
     * @return the components
     * @throws ComponentLookupException if any error happen during component search
     * @since 4.0M1
     */
    <T> Map<String, T> getInstanceMap(Type role) throws ComponentLookupException;

    /**
     * Add a component in the component repository dynamically.
     * <p>
     * See {@link #registerComponent(ComponentDescriptor, Object)} for what happens when a component with the same role
     * and role hint is already registered.
     *
     * @param <T> the component role type
     * @param componentDescriptor the descriptor of the component to register.
     * @throws ComponentRepositoryException error when registering component descriptor.
     * @since 1.7M1
     */
    <T> void registerComponent(ComponentDescriptor<T> componentDescriptor) throws ComponentRepositoryException;

    /**
     * Add a component in the component repository dynamically. This method also makes possible to set the instance
     * returned by the {@link ComponentManager} instead of letting it created it from descriptor.
     * <p>
     * Several components can be registered with the same role and role hint: the one with the best role hint priority
     * is returned by lookups (the last registered one in case of same priority) and the other ones are hidden until
     * it's unregistered. A component is identified by its instance when one is provided, otherwise by the name of its
     * implementation class. When components are already registered with the same role and role hint:
     * <ul>
     * <li>if the same instance is already registered with an equal descriptor, nothing changes</li>
     * <li>the component with the same identity, if any, is replaced by the new one, whatever their role hint
     * priorities. Registering again a descriptor without instance thus drops the instance created for the previous
     * registration: the next lookup creates a new one</li>
     * <li>the components whose implementation class has the same name as the new one's but is another class are
     * replaced too, since the class was loaded again (for example by a new version of an extension, or by a script
     * executed again)</li>
     * <li>the other components are kept. In particular, registering a new instance does not replace an instance
     * registered before with an equal descriptor (for example several components defined in wiki pages, which share
     * the same implementation): to replace it, unregister it first with
     * {@link #unregisterComponent(ComponentDescriptor, Object)}, otherwise it's kept in memory</li>
     * </ul>
     *
     * @param <T> the component role type
     * @param componentDescriptor the descriptor of the component to register.
     * @param componentInstance the initial component instance
     * @throws ComponentRepositoryException error when registering component descriptor.
     * @since 2.0M2
     */
    <T> void registerComponent(ComponentDescriptor<T> componentDescriptor, T componentInstance)
        throws ComponentRepositoryException;

    /**
     * Remove a component from the component repository dynamically.
     * <p>
     * All the components registered with the passed role and role hint are removed, including the ones hidden by the
     * one returned by lookups.
     *
     * @param role the role identifying the component
     * @param hint the hint identifying the component
     * @since 4.0M1
     */
    void unregisterComponent(Type role, String hint);

    /**
     * Remove a component from the component repository dynamically.
     * <p>
     * All the components registered with a descriptor equal to the passed one are removed, including the ones hidden
     * by another component registered with the same role and role hint, but not the other components registered with
     * the same role and role hint. If the one returned by lookups is removed, the remaining component with the best
     * role hint priority takes its place. Use {@link #unregisterComponent(ComponentDescriptor, Object)} to remove only
     * one of several instances registered with equal descriptors.
     *
     * @param componentDescriptor the component descriptor
     * @since 4.0M1
     */
    void unregisterComponent(ComponentDescriptor<?> componentDescriptor);

    /**
     * Remove the component registered with a descriptor equal to the passed one and the passed instance, in the same
     * way as {@link #unregisterComponent(ComponentDescriptor)}, but leaving the other instances registered with an
     * equal descriptor. Nothing is removed if the passed instance is not registered anymore. It's needed for components
     * which share the same descriptor and only differ by their instance (for example several components defined in
     * wiki pages).
     *
     * @param <T> the component role type
     * @param componentDescriptor the component descriptor
     * @param componentInstance the instance provided when registering the component; when {@code null}, it behaves
     *     like {@link #unregisterComponent(ComponentDescriptor)}
     * @since 19.0.0RC1
     */
    @Unstable
    default <T> void unregisterComponent(ComponentDescriptor<T> componentDescriptor, T componentInstance)
    {
        unregisterComponent(componentDescriptor);
    }

    /**
     * @param <T> the component role type
     * @param role the role identifying the component
     * @param hint the hint identifying the component
     * @return the descriptor for the component matching the passed parameter or null if this component doesn't exist
     * @since 4.0M1
     */
    <T> ComponentDescriptor<T> getComponentDescriptor(Type role, String hint);

    /**
     * Find all the descriptors of all components implementing the provided role.
     * <p>
     * Since 15.4RC1, the resulting list is sorted according to components priority.
     *
     * @param <T> the role class for which to return all component implementations
     * @param role the role class for which to return all component implementations
     * @return all component implementations for the passed role
     * @since 4.0M1
     */
    <T> List<ComponentDescriptor<T>> getComponentDescriptorList(Type role);

    /**
     * @return the manager to use to send events when a component descriptor is registered
     * @since 2.1RC1
     */
    ComponentEventManager getComponentEventManager();

    /**
     * @param eventManager the manager to use to send events when a component descriptor is registered
     */
    void setComponentEventManager(ComponentEventManager eventManager);

    /**
     * @return the parent Component Manager of this Component Manager. When doing lookups if the component cannot be
     *     found in the current Component Manager it'll also be looked for in the parent Component Manager
     */
    ComponentManager getParent();

    /**
     * @param parentComponentManager see {@link #getParent()}
     */
    void setParent(ComponentManager parentComponentManager);

    // Legacy

    /**
     * Find all the descriptors of all components implementing the provided role.
     * <p>
     * Since 15.4RC1, the resulting list is sorted according to components priority.
     *
     * @param <T> the role class for which to return all component implementations
     * @param role the role class for which to return all component implementations
     * @return all component implementations for the passed role
     */
    default <T> List<ComponentDescriptor<T>> getComponentDescriptorList(Class<T> role)
    {
        return getComponentDescriptorList((Type) role);
    }
}
