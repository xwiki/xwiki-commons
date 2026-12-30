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
package org.xwiki.stability;

import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

import static java.lang.annotation.ElementType.CONSTRUCTOR;
import static java.lang.annotation.ElementType.FIELD;
import static java.lang.annotation.ElementType.METHOD;
import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.CLASS;

/**
 * Excludes the annotated element from the build-time check that forbids {@code javax.*} APIs which have a
 * {@code jakarta.*} replacement (see https://forum.xwiki.org/t/new-code-uses-jakarta-rather-than-javax/19211).
 * <p>
 * Use it only for code that implements or calls an API that still exposes {@code javax.*} types, so that the
 * {@code javax.*} type cannot be avoided. Code that merely prefers the old package must use {@code jakarta.*} instead.
 * The annotation is kept in the class files, since the check reads bytecode.
 *
 * @version $Id$
 * @since 19.0.0RC1
 */
@Documented
@Retention(CLASS)
@Target({ TYPE, METHOD, FIELD, CONSTRUCTOR })
@Unstable
public @interface SuppressForbidden
{
}
