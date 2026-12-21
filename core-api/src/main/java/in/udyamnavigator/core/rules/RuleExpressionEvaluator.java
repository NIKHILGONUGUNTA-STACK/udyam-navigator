package in.udyamnavigator.core.rules;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Minimal, safe recursive-descent evaluator for YAML rule expressions.
 * Supports: or, and, not, ==, !=, >, >=, <, <=, parentheses, literals
 * (single-quoted strings, booleans, numbers), and bare context identifiers.
 * Intentionally forbids arbitrary method calls or class access.
 */
public final class RuleExpressionEvaluator {
    private RuleExpressionEvaluator() {}

    public static boolean evaluate(String expression, Map<String, Object> context) {
        if (expression == null || expression.isBlank()) {
            return false;
        }
        List<Token> tokens = tokenize(expression);
        Parser parser = new Parser(tokens, context);
        Object result = parser.parseOr();
        if (!parser.atEnd()) {
            throw new IllegalArgumentException("Unexpected token in rule expression: " + parser.peek().value);
        }
        return toBoolean(result);
    }

    private enum TokenType {
        IDENT, STRING, NUMBER, BOOL, OP, LPAREN, RPAREN, EOF
    }

    private record Token(TokenType type, String value) {}

    private static List<Token> tokenize(String expr) {
        List<Token> tokens = new ArrayList<>();
        int i = 0;
        int n = expr.length();
        while (i < n) {
            char c = expr.charAt(i);
            if (Character.isWhitespace(c)) {
                i++;
                continue;
            }
            if (c == '(') {
                tokens.add(new Token(TokenType.LPAREN, "("));
                i++;
            } else if (c == ')') {
                tokens.add(new Token(TokenType.RPAREN, ")"));
                i++;
            } else if (c == '\'') {
                int end = expr.indexOf('\'', i + 1);
                if (end < 0) {
                    throw new IllegalArgumentException("Unterminated string literal in: " + expr);
                }
                tokens.add(new Token(TokenType.STRING, expr.substring(i + 1, end)));
                i = end + 1;
            } else if (i + 1 < n && (expr.startsWith("==", i) || expr.startsWith("!=", i)
                    || expr.startsWith(">=", i) || expr.startsWith("<=", i))) {
                tokens.add(new Token(TokenType.OP, expr.substring(i, i + 2)));
                i += 2;
            } else if (c == '>' || c == '<') {
                tokens.add(new Token(TokenType.OP, String.valueOf(c)));
                i++;
            } else if (Character.isDigit(c) || (c == '-' && i + 1 < n && Character.isDigit(expr.charAt(i + 1)))) {
                int start = i;
                i++;
                while (i < n && (Character.isDigit(expr.charAt(i)) || expr.charAt(i) == '.')) {
                    i++;
                }
                tokens.add(new Token(TokenType.NUMBER, expr.substring(start, i)));
            } else if (Character.isLetter(c) || c == '_') {
                int start = i;
                i++;
                while (i < n && (Character.isLetterOrDigit(expr.charAt(i)) || expr.charAt(i) == '_')) {
                    i++;
                }
                String word = expr.substring(start, i);
                if ("true".equals(word) || "false".equals(word)) {
                    tokens.add(new Token(TokenType.BOOL, word));
                } else if ("and".equals(word) || "or".equals(word) || "not".equals(word)) {
                    tokens.add(new Token(TokenType.OP, word));
                } else {
                    tokens.add(new Token(TokenType.IDENT, word));
                }
            } else {
                throw new IllegalArgumentException("Unexpected character '" + c + "' in rule expression: " + expr);
            }
        }
        tokens.add(new Token(TokenType.EOF, ""));
        return tokens;
    }

    private static final class Parser {
        private final List<Token> tokens;
        private final Map<String, Object> context;
        private int pos = 0;

        Parser(List<Token> tokens, Map<String, Object> context) {
            this.tokens = tokens;
            this.context = context;
        }

        Token peek() {
            return tokens.get(pos);
        }

        Token consume() {
            return tokens.get(pos++);
        }

        boolean atEnd() {
            return peek().type == TokenType.EOF;
        }

        Object parseOr() {
            Object left = parseAnd();
            while (peek().type == TokenType.OP && "or".equals(peek().value)) {
                consume();
                Object right = parseAnd();
                left = toBoolean(left) || toBoolean(right);
            }
            return left;
        }

        Object parseAnd() {
            Object left = parseNot();
            while (peek().type == TokenType.OP && "and".equals(peek().value)) {
                consume();
                Object right = parseNot();
                left = toBoolean(left) && toBoolean(right);
            }
            return left;
        }

        Object parseNot() {
            if (peek().type == TokenType.OP && "not".equals(peek().value)) {
                consume();
                return !toBoolean(parseNot());
            }
            return parseComparison();
        }

        Object parseComparison() {
            Object left = parsePrimary();
            if (peek().type == TokenType.OP && List.of("==", "!=", ">", ">=", "<", "<=").contains(peek().value)) {
                String op = consume().value;
                Object right = parsePrimary();
                return compare(left, op, right);
            }
            return left;
        }

        Object parsePrimary() {
            Token tok = peek();
            return switch (tok.type) {
                case STRING -> {
                    consume();
                    yield tok.value;
                }
                case BOOL -> {
                    consume();
                    yield Boolean.parseBoolean(tok.value);
                }
                case NUMBER -> {
                    consume();
                    yield tok.value.contains(".") ? Double.parseDouble(tok.value) : Long.parseLong(tok.value);
                }
                case IDENT -> {
                    consume();
                    yield context.get(tok.value);
                }
                case LPAREN -> {
                    consume();
                    Object inner = parseOr();
                    if (peek().type != TokenType.RPAREN) {
                        throw new IllegalArgumentException("Missing closing parenthesis in rule expression");
                    }
                    consume();
                    yield inner;
                }
                default -> throw new IllegalArgumentException("Unexpected token: " + tok.value);
            };
        }
    }

    private static boolean toBoolean(Object value) {
        if (value == null) {
            return false;
        }
        if (value instanceof Boolean b) {
            return b;
        }
        return Boolean.parseBoolean(String.valueOf(value));
    }

    private static boolean compare(Object left, String op, Object right) {
        if ("==".equals(op)) {
            return equalsLoose(left, right);
        }
        if ("!=".equals(op)) {
            return !equalsLoose(left, right);
        }
        if (left == null || right == null) {
            return false;
        }
        double l = toDouble(left);
        double r = toDouble(right);
        return switch (op) {
            case ">" -> l > r;
            case ">=" -> l >= r;
            case "<" -> l < r;
            case "<=" -> l <= r;
            default -> throw new IllegalArgumentException("Unsupported operator: " + op);
        };
    }

    private static boolean equalsLoose(Object left, Object right) {
        if (left == null || right == null) {
            return left == right;
        }
        if (left instanceof Number ln && right instanceof Number rn) {
            return Double.compare(ln.doubleValue(), rn.doubleValue()) == 0;
        }
        if (left instanceof Boolean lb && right instanceof Boolean rb) {
            return lb.equals(rb);
        }
        return String.valueOf(left).equalsIgnoreCase(String.valueOf(right));
    }

    private static double toDouble(Object value) {
        if (value instanceof Number n) {
            return n.doubleValue();
        }
        return Double.parseDouble(String.valueOf(value));
    }
}
