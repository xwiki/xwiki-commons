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
package org.xwiki.diff.display;

import java.util.List;

import org.apache.commons.lang3.builder.EqualsBuilder;
import org.apache.commons.lang3.builder.HashCodeBuilder;
import org.xwiki.stability.Unstable;

/**
 * Wraps the elements that are compared to produce a diff, holding information like their index and type of change
 * (added, removed, unmodified) to simplify the process of displaying them in an unified diff. If the wrapped element is
 * a composite element (can be split in sub-elements) and was modified (replaced by another element) then this class can
 * also store information about changes at the level of sub-elements.
 *
 * @param <E> the type of elements that are compared to produce the first-level diff
 * @param <F> the type of sub-elements that are compared to produce the second-level diff
 * @version $Id$
 * @since 4.1RC1
 */
public class UnifiedDiffElement<E, F>
{
    /**
     * The possible types of elements you can find within a unified diff.
     */
    public enum Type
    {
        /**
         * An element that was added.
         */
        ADDED('+'),

        /**
         * An element that was removed.
         */
        DELETED('-'),

        /**
         * An element that was left unmodified. This type of elements show the context where a change was made.
         */
        CONTEXT(' ');

        /**
         * The symbol associated with this element type. This is need only for the default string serialization.
         *
         * @see UnifiedDiffElement#toString()
         */
        private final char symbol;

        /**
         * Creates a new element type that has the given symbol associated.
         *
         * @param symbol the symbol associated with this element type
         */
        Type(char symbol)
        {
            this.symbol = symbol;
        }

        /**
         * @return the symbol associated with this element type
         */
        public char getSymbol()
        {
            return this.symbol;
        }
    }

    /**
     * The element index in the previous version.
     */
    private final int previousIndex;

    /**
     * The element index in the next version.
     */
    private final int nextIndex;

    /**
     * The element type.
     */
    private final Type type;

    /**
     * The wrapped element.
     */
    private final E value;

    /**
     * The list of chunks of sub-elements that form this element.
     */
    private List<InlineDiffChunk<F>> chunks;

    /**
     * Creates a new element in a unified diff, that has the same index in both versions. Use
     * {@link #UnifiedDiffElement(int, int, Type, Object)} when the index is not the same, which is the case for the
     * elements that follow an addition or a deletion.
     *
     * @param index the element index
     * @param type the element type
     * @param value the wrapped element
     */
    public UnifiedDiffElement(int index, Type type, E value)
    {
        this(index, index, type, value);
    }

    /**
     * Creates a new element in a unified diff.
     *
     * @param previousIndex the element index in the previous version, see {@link #getPreviousIndex()}
     * @param nextIndex the element index in the next version, see {@link #getNextIndex()}
     * @param type the element type
     * @param value the wrapped element
     * @since 19.0.0RC1
     */
    @Unstable
    public UnifiedDiffElement(int previousIndex, int nextIndex, Type type, E value)
    {
        this.previousIndex = previousIndex;
        this.nextIndex = nextIndex;
        this.type = type;
        this.value = value;
    }

    /**
     * @return the element index in the next version if the element was added, its index in the previous version
     *         otherwise
     * @see #getPreviousIndex()
     * @see #getNextIndex()
     */
    public int getIndex()
    {
        return isAdded() ? this.nextIndex : this.previousIndex;
    }

    /**
     * @return the 0-based index of this element in the previous version; an added element doesn't exist in the previous
     *         version, so for it this is the index of the first element that follows the addition
     * @since 19.0.0RC1
     */
    @Unstable
    public int getPreviousIndex()
    {
        return this.previousIndex;
    }

    /**
     * @return the 0-based index of this element in the next version; a deleted element doesn't exist in the next
     *         version, so for it this is the index of the first element that follows the deletion
     * @since 19.0.0RC1
     */
    @Unstable
    public int getNextIndex()
    {
        return this.nextIndex;
    }

    /**
     * @return the element type
     */
    public Type getType()
    {
        return this.type;
    }

    /**
     * @return the wrapped element
     */
    public E getValue()
    {
        return this.value;
    }

    /**
     * @return the list of chunks of sub-elements that form this element
     */
    public List<InlineDiffChunk<F>> getChunks()
    {
        return this.chunks;
    }

    /**
     * Sets the list of chunks of sub-elements that form this element.
     *
     * @param chunks the list of chunks
     */
    public void setChunks(List<InlineDiffChunk<F>> chunks)
    {
        this.chunks = chunks;
    }

    /**
     * @return {@code true} if this element was added, {@code false} otherwise
     */
    public boolean isAdded()
    {
        return this.type == Type.ADDED;
    }

    /**
     * @return {@code true} if this element was deleted, {@code false} otherwise
     */
    public boolean isDeleted()
    {
        return this.type == Type.DELETED;
    }

    @Override
    public String toString()
    {
        return this.type.getSymbol() + String.valueOf(this.value) + '\n';
    }

    @Override
    public boolean equals(Object o)
    {
        if (this == o) {
            return true;
        }

        if (o == null || getClass() != o.getClass()) {
            return false;
        }

        UnifiedDiffElement<?, ?> that = (UnifiedDiffElement<?, ?>) o;

        return new EqualsBuilder()
            .append(previousIndex, that.previousIndex)
            .append(nextIndex, that.nextIndex)
            .append(type, that.type)
            .append(value, that.value)
            .append(chunks, that.chunks).isEquals();
    }

    @Override
    public int hashCode()
    {
        return new HashCodeBuilder(65, 41)
            .append(previousIndex)
            .append(nextIndex)
            .append(type)
            .append(value)
            .append(chunks)
            .toHashCode();
    }
}
