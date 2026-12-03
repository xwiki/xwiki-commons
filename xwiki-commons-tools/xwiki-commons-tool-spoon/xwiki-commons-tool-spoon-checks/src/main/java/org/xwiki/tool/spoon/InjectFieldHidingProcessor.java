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
package org.xwiki.tool.spoon;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import spoon.reflect.declaration.CtField;
import spoon.reflect.declaration.CtType;
import spoon.reflect.reference.CtTypeReference;

/**
 * Fails when a field annotated with {@code @Inject} has the same name as a field annotated with {@code @Inject} in a
 * superclass. The component manager collects the dependencies of a component by field name, keeping the field of the
 * subclass, so the field of the superclass would never be injected and stay {@code null}, without any error when the
 * component is created.
 *
 * @version $Id$
 * @since 19.0.0RC1
 */
public class InjectFieldHidingProcessor extends AbstractXWikiProcessor<CtField<?>>
{
    private static final List<String> INJECT_ANNOTATIONS = List.of("javax.inject.Inject", "jakarta.inject.Inject");

    @Override
    public boolean isToBeProcessed(CtField<?> ctField)
    {
        return isInjected(ctField);
    }

    @Override
    public void process(CtField<?> ctField)
    {
        CtType<?> declaringType = ctField.getDeclaringType();
        Set<String> visited = new HashSet<>();
        CtTypeReference<?> superclass = declaringType.getSuperclass();
        while (superclass != null && visited.add(superclass.getQualifiedName())) {
            CtType<?> superType = getTypeDeclaration(superclass);
            if (superType == null) {
                // The type is neither in the sources nor in the classpath: nothing more can be checked.
                return;
            }
            CtField<?> hiddenField = superType.getField(ctField.getSimpleName());
            if (hiddenField != null && isInjected(hiddenField)) {
                registerError(String.format("The injected field [%s] of [%s] has the same name as an injected field "
                    + "of its superclass [%s], which is thus never injected: rename one of them. Problem at %s",
                    ctField.getSimpleName(), declaringType.getQualifiedName(), superType.getQualifiedName(),
                    ctField.getPosition()));
                return;
            }
            superclass = superType.getSuperclass();
        }
    }

    private static boolean isInjected(CtField<?> ctField)
    {
        return ctField.getAnnotations().stream()
            .anyMatch(annotation -> INJECT_ANNOTATIONS.contains(annotation.getAnnotationType().getQualifiedName()));
    }

    private static CtType<?> getTypeDeclaration(CtTypeReference<?> reference)
    {
        try {
            return reference.getTypeDeclaration();
        } catch (RuntimeException e) {
            // Spoon fails when the type is neither in the sources nor in the classpath.
            return null;
        }
    }
}
