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
package org.xwiki.component.annotation;

import java.lang.reflect.Field;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;
import java.util.ServiceLoader;

import javax.annotation.Priority;

import jakarta.inject.Named;
import jakarta.inject.Singleton;

import org.xwiki.component.descriptor.ComponentDependency;
import org.xwiki.component.descriptor.ComponentDescriptor;
import org.xwiki.component.descriptor.ComponentInstantiationStrategy;
import org.xwiki.component.descriptor.DefaultComponentDependency;
import org.xwiki.component.descriptor.DefaultComponentDescriptor;
import org.xwiki.stability.SuppressForbidden;

/**
 * Constructs a Component Descriptor out of a class definition that contains Annotations.
 *
 * @see ComponentAnnotationLoader
 * @version $Id$
 * @since 1.8.1
 */
public class ComponentDescriptorFactory
{
    /**
     * Load all Component Descriptor Factories implementations using the JDK's Service Loader facility. Note that we
     * cannot use Components to do this since it would be a chicken and egg issue since this factory class is used to
     * initialize Components...
     */
    private ServiceLoader<ComponentDependencyFactory> componentDependencyFactories =
        ServiceLoader.load(ComponentDependencyFactory.class);

    /**
     * Create component descriptors for the passed component implementation class and component role class. There can be
     * more than one descriptor if the component class has specified several hints.
     *
     * @param componentClass the component implementation class
     * @param componentRoleClass the component role class
     * @param <T> the described class type
     * @return the component descriptors with resolved component dependencies
     */
    public <T> List<ComponentDescriptor<T>> createComponentDescriptors(Class<? extends T> componentClass,
        Class<?> componentRoleClass)
    {
        return createComponentDescriptors(componentClass, (Type) componentRoleClass);
    }

    /**
     * Create component descriptors for the passed component implementation class and component role class. There can be
     * more than one descriptor if the component class has specified several hints.
     *
     * @param componentClass the component implementation class
     * @param componentRoleType the component role type
     * @param <T> the described class type
     * @return the component descriptors with resolved component dependencies
     * @since 4.0M1
     */
    public <T> List<ComponentDescriptor<T>> createComponentDescriptors(Class<? extends T> componentClass,
        Type componentRoleType)
    {
        return this.createComponentDescriptors(componentClass, componentRoleType, ComponentDescriptor.DEFAULT_PRIORITY);
    }

    /**
     * Create component descriptors for the passed component implementation class and component role class. There can be
     * more than one descriptor if the component class has specified several hints.
     *
     * @param componentClass the component implementation class
     * @param componentRoleType the component role type
     * @param roleHintPriority the priority to use for comparing components sharing the same type and hint
     * @param <T> the described class type
     * @return the component descriptors with resolved component dependencies
     * @since 15.4RC1
     */
    // Legacy components keep javax.inject.Named and javax.annotation.Priority, so both namespaces are read.
    @SuppressForbidden
    public <T> List<ComponentDescriptor<T>> createComponentDescriptors(Class<? extends T> componentClass,
        Type componentRoleType, int roleHintPriority)
    {
        List<ComponentDescriptor<T>> descriptors = new ArrayList<>();

        // If there's a @Named annotation, use it and ignore hints specified in the
        // @Component annotation.
        String[] hints;
        Named named = componentClass.getAnnotation(Named.class);

        if (named != null) {
            hints = new String[] {named.value()};
        } else {
            javax.inject.Named legacyNamed = componentClass.getAnnotation(javax.inject.Named.class);

            if (legacyNamed != null) {
                hints = new String[] {legacyNamed.value()};
            } else {
                Component component = componentClass.getAnnotation(Component.class);

                // If the Component annotation has several hints specified ignore the default
                // hint value and for each
                // specified hint create a Component Descriptor
                if (component != null && component.hints().length > 0) {
                    hints = component.hints();
                } else {
                    if (component != null && !component.value().trim().isEmpty()) {
                        hints = new String[] {component.value().trim()};
                    } else {
                        hints = new String[] {"default"};
                    }
                }
            }
        }

        int roleTypePriority;
        // Jakarta role type priority
        jakarta.annotation.Priority jakartaRoleTypePriorityAnnotation =
            componentClass.getAnnotation(jakarta.annotation.Priority.class);
        if (jakartaRoleTypePriorityAnnotation != null) {
            roleTypePriority = jakartaRoleTypePriorityAnnotation.value();
        } else {
            // Javax role type priority
            Priority javaxRoleTypePriorityAnnotation = componentClass.getAnnotation(Priority.class);
            if (javaxRoleTypePriorityAnnotation != null) {
                roleTypePriority = javaxRoleTypePriorityAnnotation.value();
            } else {
                roleTypePriority = ComponentDescriptor.DEFAULT_PRIORITY;
            }
        }

        // Create the descriptors
        for (String hint : hints) {
            descriptors.add(
                createComponentDescriptor(componentClass, hint, componentRoleType, roleTypePriority, roleHintPriority));
        }

        return descriptors;
    }

    /**
     * Create a component descriptor for the passed component implementation class, hint and component role class.
     *
     * @param componentClass the component implementation class
     * @param hint the hint
     * @param componentRoleType the component role type
     * @return the component descriptor with resolved component dependencies
     */
    private <T> ComponentDescriptor<T> createComponentDescriptor(Class<? extends T> componentClass, String hint,
        Type componentRoleType, int roleTypePriority, int roleHintPriority)
    {
        DefaultComponentDescriptor<T> descriptor = new DefaultComponentDescriptor<>();
        descriptor.setRoleType(componentRoleType);
        descriptor.setImplementation(componentClass);
        descriptor.setRoleHint(hint);
        descriptor.setInstantiationStrategy(createComponentInstantiationStrategy(componentClass));
        descriptor.setRoleTypePriority(roleTypePriority);
        descriptor.setRoleHintPriority(roleHintPriority);

        // Set the injected fields, including the ones declared in a superclass. A field of a superclass with the same
        // name as a field of a subclass is a distinct field that needs to be injected too.
        for (Field field : getAllDeclaredFields(componentClass)) {
            ComponentDependency<?> dependency = createComponentDependency(field);
            if (dependency != null) {
                descriptor.addComponentDependency(dependency);
            }
        }

        return descriptor;
    }

    /**
     * @param componentClass the component class from which to extract the component instantiation strategy
     * @return the component instantiation strategy to use
     */
    // Legacy components keep javax.inject.Singleton, so both namespaces are read.
    @SuppressForbidden
    private ComponentInstantiationStrategy createComponentInstantiationStrategy(Class<?> componentClass)
    {
        ComponentInstantiationStrategy strategy;

        // Support both InstantiationStrategy and JSR 330's Singleton annotations.
        Singleton singleton = componentClass.getAnnotation(Singleton.class);

        if (singleton != null) {
            strategy = ComponentInstantiationStrategy.SINGLETON;
        } else {
            javax.inject.Singleton legacySingleton = componentClass.getAnnotation(javax.inject.Singleton.class);
            if (legacySingleton != null) {
                strategy = ComponentInstantiationStrategy.SINGLETON;
            } else {
                InstantiationStrategy instantiationStrategy = componentClass.getAnnotation(InstantiationStrategy.class);
                if (instantiationStrategy != null) {
                    strategy = instantiationStrategy.value();
                } else {
                    // TODO: In order to be JSR330 compliant we need to change this behavior and
                    // consider components are
                    // per lookup when no annotation is specified. Before we can do this we need to
                    // modify the full xwiki
                    // code base and possibly introduce a configuration option. To be discussed.
                    strategy = ComponentInstantiationStrategy.SINGLETON;
                }
            }
        }

        return strategy;
    }

    /**
     * @param field the field for which to extract a Component Dependency
     * @return the Component Dependency instance created from the passed field
     */
    private ComponentDependency<?> createComponentDependency(Field field)
    {
        ComponentDependency<?> dependency = null;

        // Try each factory till one returns a non null result
        for (ComponentDependencyFactory factory : this.componentDependencyFactories) {
            dependency = factory.createComponentDependency(field);
            if (dependency != null) {
                break;
            }
        }

        // Bind the dependency to its field, so that the field is injected even when a subclass declares a field with
        // the same name. The field is made accessible once here, as toggling the accessibility of a field shared by
        // concurrent injections isn't thread safe.
        if (dependency instanceof DefaultComponentDependency<?> defaultDependency
            && defaultDependency.getField() == null && field.trySetAccessible()) {
            defaultDependency.setField(field);
        }

        return dependency;
    }

    /**
     * @param componentClass the class of the component
     * @return the fields declared by the class and its superclasses, including the fields hidden by a field with the
     *     same name in a subclass, starting with the fields of the class
     */
    private static List<Field> getAllDeclaredFields(Class<?> componentClass)
    {
        List<Field> fields = new ArrayList<>();
        for (Class<?> current = componentClass; current != null; current = current.getSuperclass()) {
            Field[] declaredFields;
            try {
                declaredFields = current.getDeclaredFields();
            } catch (NoClassDefFoundError e) {
                // Name the class whose fields couldn't be loaded, to make component loading issues easier to debug.
                throw new NoClassDefFoundError("Failed to get fields for class [" + current.getName()
                    + "] because the class [" + e.getMessage() + "] couldn't be found in the ClassLoader.");
            }
            for (Field field : declaredFields) {
                if (!field.isSynthetic()) {
                    fields.add(field);
                }
            }
        }
        return fields;
    }
}
