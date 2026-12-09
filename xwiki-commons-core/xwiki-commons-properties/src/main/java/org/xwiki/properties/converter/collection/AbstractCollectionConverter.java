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
package org.xwiki.properties.converter.collection;

import java.io.IOException;
import java.io.StreamTokenizer;
import java.io.StringReader;
import java.lang.reflect.Array;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Collection;

import javax.inject.Inject;

import org.apache.commons.lang3.StringUtils;
import org.xwiki.component.util.ReflectionUtils;
import org.xwiki.properties.ConverterManager;
import org.xwiki.properties.converter.AbstractConverter;
import org.xwiki.properties.converter.ConversionException;

/**
 * Base class for all {@link java.util.Collection} converters.
 *
 * @param <T> the type in which the provided value has to be converted
 * @version $Id$
 * @since 5.2M1
 */
public abstract class AbstractCollectionConverter<T extends Collection> extends AbstractConverter<T>
{
    /**
     * Quote char.
     */
    protected static final char QUOTECHAR = '"';

    /**
     * Quote string.
     */
    protected static final String QUOTESTRING = "\"";

    /**
     * Used to convert collection elements.
     */
    @Inject
    private ConverterManager converterManager;

    /**
     * @see #setDelimiters(String)
     */
    private String delimiters = ", ";

    /**
     * @return the converter manager.
     */
    public ConverterManager getConverterManager()
    {
        return this.converterManager;
    }

    /**
     * Set the delimiter to be used for parsing a delimited String.
     *
     * @param delimiter The delimiter [default ", "] since 3.2M3
     */
    public void setDelimiters(String delimiter)
    {
        this.delimiters = delimiter;
    }

    /**
     * @return the delimiters
     */
    public String getDelimiters()
    {
        return this.delimiters;
    }

    @Override
    protected <G extends T> G convertToType(Type targetType, Object value)
    {
        if (value == null) {
            return null;
        }

        Type elementType = null;
        if (targetType instanceof ParameterizedType parameterizedType) {
            elementType = parameterizedType.getActualTypeArguments()[0];
        }

        if (value instanceof Iterable iterable) {
            return this.<G>fromIterable(targetType, iterable, elementType);
        } else if (value.getClass().isArray()) {
            return this.<G>fromArray(targetType, value, elementType);
        } else {
            return this.<G>parseElements(targetType, value.toString(), elementType);
        }
    }

    /**
     * @param <G> the type in which the provided value has to be converted
     * @param targetType Data type to which this value should be converted.
     * @param values the values to be converted (or not) to the target element type
     * @param elementType the generic type
     * @return List of parsed elements.
     * @throws ConversionException if the syntax of <code>value</code> is not syntactically valid
     * @throws NullPointerException if <code>value</code> is <code>null</code>
     * @since 7.4.6
     * @since 8.4.1
     * @since 9.0RC1
     */
    protected <G extends T> G fromIterable(Type targetType, Iterable<?> values, Type elementType)
    {
        T collection = newCollection(targetType);

        for (Object value : values) {
            collection.add(this.converterManager.convert(elementType, value));
        }

        return (G) collection;
    }

    /**
     * @param <G> the type in which the provided value has to be converted
     * @param targetType Data type to which this value should be converted.
     * @param values the values to be converted (or not) to the target element type
     * @param elementType the generic type
     * @return List of parsed elements.
     * @throws ConversionException if the syntax of <code>value</code> is not syntactically valid
     * @throws NullPointerException if <code>value</code> is <code>null</code>
     * @since 7.4.6
     * @since 8.4.1
     * @since 9.0RC1
     */
    protected <G extends T> G fromArray(Type targetType, Object values, Type elementType)
    {
        T collection = newCollection(targetType);

        for (int i = 0; i < Array.getLength(values); ++i) {
            Object value = Array.get(values, i);

            collection.add(this.converterManager.convert(elementType, value));
        }

        return (G) collection;
    }

    /**
     * <p>
     * Parse an incoming String of the form similar to an array initializer in the Java language into a
     * <code>List</code> individual Strings for each element, according to the following rules.
     * </p>
     * <ul>
     * <li>The string is expected to be a comma-separated list of values.</li>
     * <li>The string may optionally have matching '{' and '}' delimiters around the list.</li>
     * <li>Whitespace before and after each element is stripped.</li>
     * <li>Elements in the list may be delimited by single or double quotes. Within a quoted elements, the normal Java
     * escape sequences are valid.</li>
     * </ul>
     *
     * @param <G> the type in which the provided value has to be converted
     * @param targetType Data type to which this value should be converted.
     * @param value String value to be parsed
     * @param elementType the generic type
     * @return List of parsed elements.
     * @throws ConversionException if the syntax of <code>value</code> is not syntactically valid
     * @throws NullPointerException if <code>value</code> is <code>null</code>
     */
    protected <G extends T> G parseElements(Type targetType, String value, Type elementType)
    {
        String cleanedValue = cleanValue(value);

        try {
            // Set up a StreamTokenizer on the characters in this String
            StreamTokenizer st = createStreamTokenizer(cleanedValue);

            // Split comma-delimited tokens into a List
            T collection = newCollection(targetType);
            while (true) {
                int ttype = st.nextToken();
                if (ttype == StreamTokenizer.TT_WORD || ttype > 0) {
                    if (st.sval != null) {
                        Object objValue = st.sval;
                        if (elementType != null && elementType != String.class) {
                            objValue = this.converterManager.convert(elementType, objValue);
                        }

                        collection.add(objValue);
                    }
                } else if (ttype == StreamTokenizer.TT_EOF) {
                    break;
                } else {
                    throw new ConversionException("Encountered token of type " + ttype + " parsing elements.");
                }
            }

            // Return the completed list
            return (G) collection;
        } catch (IOException e) {
            throw new ConversionException("Error converting from String: " + e.getMessage(), e);
        }
    }

    /**
     * @param <G> the type of the collection to create
     * @param targetType the type of the collection to create
     * @return the modifiable {@link Collection} to fill
     */
    protected <G extends T> T newCollection(Type targetType)
    {
        Class<G> targetClass = ReflectionUtils.getTypeClass(targetType);
        if (targetClass.isAssignableFrom(ArrayList.class)) {
            return (G) new ArrayList();
        } else {
            try {
                return targetClass.newInstance();
            } catch (Exception e) {
                throw new ConversionException("Failed to create new instance of target type [" + targetType + "]", e);
            }
        }
    }

    /**
     * Removes the braces wrapping the whole value, only when the opening brace at the start is still open at the end,
     * so that {@code {foo, bar}} gives {@code foo, bar} while {@code {foo},{bar}} is kept as it is.
     *
     * @param value the string to cleanup
     * @return the trimmed string, without the braces wrapping it
     */
    private String cleanValue(String value)
    {
        String text = value.trim();
        if (text.startsWith("{") && text.endsWith("}")) {
            String content = text.substring(1, text.length() - 1);
            if (!closesOpeningBrace(content)) {
                return content;
            }
        }

        return text;
    }

    /**
     * @param content the string found between a starting opening brace and an ending closing brace
     * @return whether a closing brace closes the starting opening brace, the braces inside quoted values being ignored
     */
    private boolean closesOpeningBrace(String content)
    {
        // Read the content the way it is parsed afterwards, so that the same values are seen as quoted.
        StreamTokenizer tokenizer = createStreamTokenizer(content);
        int depth = 0;
        try {
            while (tokenizer.nextToken() != StreamTokenizer.TT_EOF) {
                String word = tokenizer.ttype == StreamTokenizer.TT_WORD ? tokenizer.sval : "";
                for (char character : word.toCharArray()) {
                    if (character == '{') {
                        depth++;
                    } else if (character == '}' && --depth < 0) {
                        return true;
                    }
                }
            }
        } catch (IOException e) {
            throw new ConversionException("Failed to read the braces of [" + content + "]", e);
        }

        return false;
    }

    /**
     * Create and initialize a {@link StreamTokenizer} to parse the value.
     *
     * @param value the string to parse
     * @return the {@link StreamTokenizer} used to parse the string
     */
    protected StreamTokenizer createStreamTokenizer(String value)
    {
        // Set up a StreamTokenizer on the characters in this String
        StreamTokenizer st = new StreamTokenizer(new StringReader(value));

        // Everything is word
        st.ordinaryChars(0, 255);
        st.wordChars(0, 255);

        // Except quote chars
        st.quoteChar('"');
        st.quoteChar('\'');

        // And delimiters
        for (char c : getDelimiters().toCharArray()) {
            st.whitespaceChars(c, c);
        }

        return st;
    }

    @Override
    public <G> G convert(Type targetType, Object sourceValue)
    {
        if (targetType == String.class && sourceValue.getClass().isArray()) {
            return (G) convertArrayToString(sourceValue);
        }

        return super.convert(targetType, sourceValue);
    }

    protected void convertToString(Object element, StringBuilder sb)
    {
        if (!sb.isEmpty()) {
            sb.append(getDelimiters());
        }

        String elementString = getConverterManager().convert(String.class, element);

        if (elementString != null) {
            boolean containsDelimiter = StringUtils.containsAny(elementString, getDelimiters());

            if (containsDelimiter) {
                sb.append(QUOTESTRING);
            }
            sb.append(elementString.replace("\\", "\\\\").replace(QUOTESTRING, "\\\"").replace("'", "\\'"));
            if (containsDelimiter) {
                sb.append(QUOTESTRING);
            }
        }
    }

    private String convertArrayToString(Object value)
    {
        StringBuilder sb = new StringBuilder();

        int lenght = Array.getLength(value);
        for (int i = 0; i < lenght; ++i) {
            convertToString(Array.get(value, i), sb);
        }

        return sb.toString();
    }

    @Override
    protected String convertToString(T value)
    {
        StringBuilder sb = new StringBuilder();

        for (Object element : value) {
            convertToString(element, sb);
        }

        return sb.toString();
    }
}
