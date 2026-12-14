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
package org.xwiki.velocity.internal.util;

import java.util.ArrayDeque;
import java.util.Deque;

import org.apache.velocity.Template;
import org.apache.velocity.runtime.parser.node.ASTIdentifier;
import org.apache.velocity.runtime.parser.node.ASTMethod;
import org.apache.velocity.runtime.parser.node.ASTReference;
import org.apache.velocity.runtime.parser.node.Node;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Log a warning for each identifier containing a hyphen (like {@code $foo-bar}) found in a compiled Velocity
 * template, since this syntax (enabled by the {@code parser.allow_hyphen_in_identifiers} option) is deprecated and
 * won't be supported anymore in the next major version of Velocity.
 *
 * @version $Id$
 * @since 19.0.0RC1
 */
public class HyphenatedIdentifierDetector
{
    private static final Logger LOGGER = LoggerFactory.getLogger(HyphenatedIdentifierDetector.class);

    private static final char HYPHEN = '-';

    /**
     * Log a warning for each identifier containing a hyphen found in the passed template.
     *
     * @param template the compiled template
     */
    public void detect(Template template)
    {
        if (!(template.getData() instanceof Node root)) {
            return;
        }

        // Avoid recursion since the AST of a big template can be deep
        Deque<Node> nodes = new ArrayDeque<>();
        nodes.push(root);
        while (!nodes.isEmpty()) {
            Node node = nodes.pop();

            String identifier = getIdentifier(node);
            if (identifier != null && identifier.indexOf(HYPHEN) != -1) {
                LOGGER.warn("Deprecated usage of a hyphen in the Velocity identifier [{}] in template [{}] at line {},"
                    + " column {}: rename it (hyphens won't be supported anymore in identifiers in the next major"
                    + " version of Velocity)", identifier, template.getName(), node.getLine(), node.getColumn());
            }

            for (int i = node.jjtGetNumChildren() - 1; i >= 0; i--) {
                nodes.push(node.jjtGetChild(i));
            }
        }
    }

    private String getIdentifier(Node node)
    {
        String identifier;
        if (node instanceof ASTReference reference) {
            identifier = reference.getRootString();
        } else if (node instanceof ASTIdentifier property) {
            identifier = property.getIdentifier();
        } else if (node instanceof ASTMethod method) {
            identifier = method.getMethodName();
        } else {
            identifier = null;
        }

        return identifier;
    }
}
