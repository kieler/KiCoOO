package de.cau.cs.kieler.kicooo.utilities.java;

import java.util.regex.Pattern;

import de.cau.cs.kieler.kicooo.Utils;

public final class ExpressionTransformation {

    private ExpressionTransformation() {
        // private constructor to prevent instantiation
    }

    private static final Pattern STATIC_REFERENCE_PATTERN = Pattern.compile("scchart\\(([^)]+)\\)");

    private static final Pattern MIN_EQUAL_PATTERN = Pattern.compile("([\\w\\-\\_.\\[\\]]+)\\s+min=\\s*([^;]+)");
    private static final Pattern MAX_EQUAL_PATTERN = Pattern.compile("([\\w\\-\\_.\\[\\]]+)\\s+max=\\s*([^;]+)");

    public static String cleanUpExpression(String expression) {
        if (expression == null) {
            return null;
        }
        expression = handleHostCodeExpressions(expression);
        expression = handleStaticReferences(expression);
        // TODO: maybe we should also try to remove the pre() calls, but this could be a
        // bit tricky. Should check if there can be arbitrary expressions in the pre()
        // calls, or if they are always just variable names.
        // expression = removePre(expression);
        expression = handleMinMaxEqualInfixEffects(expression);
        return expression;
    }

    private static String handleHostCodeExpressions(String expression) {
        return expression.replace("`", "");
    }

    private static String handleStaticReferences(String expression) {
        // replace expressions like `scchart(ClassName).foo` with `ClassName.foo`
        expression = STATIC_REFERENCE_PATTERN.matcher(expression).replaceAll(
                (result) -> Utils.formatClassName(result.group(1).strip()));
        return expression;
    }

    private static String handleMinMaxEqualInfixEffects(String expression) {
        // replace expressions like `a min= <expression>` with `a = Math.min(a,
        // (<expression>))`
        // Shorthand: an expression is everything until the next semicolon or the end of
        // the string.
        // This is a little bit of a hack, but it should work for most cases.
        expression = MIN_EQUAL_PATTERN.matcher(expression).replaceAll("$1 = Math.min($1, ($2))");
        expression = MAX_EQUAL_PATTERN.matcher(expression).replaceAll("$1 = Math.max($1, ($2))");
        return expression;
    }
}
