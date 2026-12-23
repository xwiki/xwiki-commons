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
package org.xwiki.tool.checkstyle;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.commons.lang3.StringUtils;

import com.puppycrawl.tools.checkstyle.api.DetailAST;
import com.puppycrawl.tools.checkstyle.api.FullIdent;
import com.puppycrawl.tools.checkstyle.api.TextBlock;
import com.puppycrawl.tools.checkstyle.api.TokenTypes;
import com.puppycrawl.tools.checkstyle.utils.AnnotationUtil;
import com.puppycrawl.tools.checkstyle.utils.TokenUtil;

/**
 * Verify that the format of the versions is correct in the {@code @since} javadoc tag and in the {@code since} member
 * of the {@code @Deprecated} annotation, i.e. that they obey
 * <a href="http://dev.xwiki.org/xwiki/bin/view/Community/JavaCodeStyle#HUseone40sinceperversion">this rule</a>. The
 * former holds a single version, and the latter can hold several ones, separated by commas.
 *
 * @version $Id$
 * @since 8.3
 */
public class SinceFormatCheck extends AbstractAPIElementCheck
{
    private static final Pattern VALID_VERSION_FORMAT = Pattern.compile("\\d+\\.\\d+\\.\\d+(RC\\d)?");

    private static final Pattern MAJOR_VERSION = Pattern.compile("(\\d{1,9})(\\D.*)?");

    /**
     * A tag is located at the start of a javadoc line. Anywhere else, it's only mentioned in the text.
     */
    private static final Pattern SINCE_TAG = Pattern.compile("[\\s/*]*@since(?!\\w)(?<version>.*)");

    private String packageName;

    @Override
    public void visitToken(DetailAST ast)
    {
        if (ast.getType() == TokenTypes.PACKAGE_DEF) {
            // Save the package
            FullIdent ident = FullIdent.createFullIdent(ast.getLastChild().getPreviousSibling());
            this.packageName = ident.getText();
        } else {
            checkSinceTags(ast);
            checkDeprecatedAnnotation(ast);
        }
    }

    private void checkSinceTags(DetailAST ast)
    {
        TextBlock javadoc = getFileContents().getJavadocBefore(ast.getLineNo());

        if (javadoc != null) {
            for (String javadocLine : javadoc.getText()) {
                Matcher matcher = SINCE_TAG.matcher(javadocLine);
                if (matcher.matches()) {
                    String version = StringUtils.removeEnd(matcher.group("version"), "*/").trim();

                    if (checkOnlyOneVersion(version, ast)) {
                        checkVersionFormat(version, ast, ast);
                    }
                }
            }
        }
    }

    private void checkDeprecatedAnnotation(DetailAST ast)
    {
        DetailAST annotation = AnnotationUtil.getAnnotation(ast, "Deprecated");

        if (annotation != null) {
            TokenUtil.forEachChild(annotation, TokenTypes.ANNOTATION_MEMBER_VALUE_PAIR, member -> {
                DetailAST value = member.findFirstToken(TokenTypes.EXPR).getFirstChild();
                // The value can also be a constant or a concatenation, which can't be resolved here.
                if ("since".equals(getName(member)) && value.getType() == TokenTypes.STRING_LITERAL) {
                    for (String version : StringUtils.splitPreserveAllTokens(StringUtils.strip(value.getText(), "\""),
                        ','))
                    {
                        checkVersionFormat(version.trim(), annotation, ast);
                    }
                }
            });
        }
    }

    private void checkVersionFormat(String version, DetailAST location, DetailAST element)
    {
        // Only check the format for 16+ versions
        Matcher matcher = MAJOR_VERSION.matcher(version);
        boolean isOldVersion = matcher.matches() && Integer.parseInt(matcher.group(1)) < 16;
        if (!isOldVersion && !VALID_VERSION_FORMAT.matcher(version).matches()) {
            log(location.getLineNo(), location.getColumnNo(),
                String.format("The format of the version is <major>.<minor>.<bugfix>[RC<rc index>] for [%s]. Got [%s].",
                    computeElementName(element), version));
        }
    }

    private boolean checkOnlyOneVersion(String text, DetailAST ast)
    {
        if (StringUtils.containsAny(text, ',', '/', '\\', ';', ':', '+')) {
            log(ast.getLineNo(), ast.getColumnNo(),
                String.format("There must be only a single version per @since tag for [%s]. Got [%s].",
                    computeElementName(ast), text));
            return false;
        }

        return true;
    }

    private String computeElementName(DetailAST element)
    {
        StringBuilder name = new StringBuilder(getName(element));
        if (TokenUtil.isOfType(element, TokenTypes.METHOD_DEF, TokenTypes.CTOR_DEF, TokenTypes.COMPACT_CTOR_DEF)) {
            name.append("()");
        }
        for (DetailAST parent = element.getParent(); parent != null; parent = parent.getParent()) {
            if (TokenUtil.isTypeDeclaration(parent.getType())) {
                name.insert(0, getName(parent) + '.');
            }
        }

        return String.format("%s.%s", this.packageName, name);
    }

    private String getName(DetailAST ast)
    {
        return ast.findFirstToken(TokenTypes.IDENT).getText();
    }
}
