package com.wfm.integrated.bpmndefinition;

import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Tiny condition evaluator for BPMN sequence-flow expressions used by exclusive gateways.
 * Supports {@code ${var}}, {@code ${var == 'x'}}, {@code ${var == true}}, {@code ${!var}}.
 */
public final class BpmnConditionEvaluator {

    private static final Pattern EQ =
            Pattern.compile("^!?\\s*([A-Za-z_][A-Za-z0-9_]*)\\s*(==|!=)\\s*(.+)$");
    private static final Pattern BARE = Pattern.compile("^!?\\s*([A-Za-z_][A-Za-z0-9_]*)$");

    private BpmnConditionEvaluator() {}

    public static boolean matches(String rawCondition, Map<String, Object> variables) {
        if (rawCondition == null || rawCondition.isBlank()) {
            return true;
        }
        String expr = unwrap(rawCondition);
        if (expr.isBlank()) {
            return true;
        }
        Map<String, Object> vars = variables != null ? variables : Map.of();

        Matcher eq = EQ.matcher(expr);
        if (eq.matches()) {
            String name = eq.group(1);
            String op = eq.group(2);
            String expected = stripQuotes(eq.group(3).trim());
            String actual = stringify(lookup(vars, name));
            boolean equal = actual.equalsIgnoreCase(expected) || booleanEquals(actual, expected);
            return "==".equals(op) == equal;
        }
        Matcher bare = BARE.matcher(expr);
        if (bare.matches()) {
            boolean negated = expr.trim().startsWith("!");
            boolean truthy = isTruthy(lookup(vars, bare.group(1)));
            return negated != truthy;
        }
        return false;
    }

    private static String unwrap(String raw) {
        String trimmed = raw.trim();
        if (trimmed.startsWith("${") && trimmed.endsWith("}")) {
            return trimmed.substring(2, trimmed.length() - 1).trim();
        }
        if (trimmed.startsWith("#{") && trimmed.endsWith("}")) {
            return trimmed.substring(2, trimmed.length() - 1).trim();
        }
        return trimmed;
    }

    private static Object lookup(Map<String, Object> vars, String name) {
        if (vars.containsKey(name)) {
            return vars.get(name);
        }
        for (Map.Entry<String, Object> e : vars.entrySet()) {
            if (e.getKey() != null && e.getKey().equalsIgnoreCase(name)) {
                return e.getValue();
            }
            String snake = name.replaceAll("([A-Z])", "_$1").toLowerCase(Locale.ROOT);
            if (e.getKey() != null && e.getKey().equalsIgnoreCase(snake)) {
                return e.getValue();
            }
        }
        return null;
    }

    private static boolean isTruthy(Object value) {
        if (value == null) {
            return false;
        }
        if (value instanceof Boolean b) {
            return b;
        }
        String text = String.valueOf(value).trim().toLowerCase(Locale.ROOT);
        return text.equals("true") || text.equals("yes") || text.equals("1") || text.equals("pass");
    }

    private static boolean booleanEquals(String actual, String expected) {
        return isTruthy(actual) == isTruthy(expected)
                && (isBooleanish(actual) || isBooleanish(expected));
    }

    private static boolean isBooleanish(String value) {
        if (value == null) {
            return false;
        }
        String t = value.toLowerCase(Locale.ROOT);
        return t.equals("true") || t.equals("false") || t.equals("yes") || t.equals("no") || t.equals("1")
                || t.equals("0");
    }

    private static String stringify(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private static String stripQuotes(String value) {
        if (value.length() >= 2
                && ((value.startsWith("'") && value.endsWith("'"))
                        || (value.startsWith("\"") && value.endsWith("\"")))) {
            return value.substring(1, value.length() - 1);
        }
        return value;
    }
}
