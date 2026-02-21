import java.io.*;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.*;


public class ShamirSecret {

    public static void main(String[] args) {
        try {
            String filePath = (args.length > 0) ? args[0] : "input.json";
            System.out.println("Reading shares from: " + filePath);

            String jsonContent = new String(Files.readAllBytes(Paths.get(filePath)));
            Map<String, Object> obj = parseJsonToMap(jsonContent);

            if (obj == null) {
                System.err.println("Failed to parse JSON.");
                return;
            }

            @SuppressWarnings("unchecked")
            Map<String, Object> keysObj = (Map<String, Object>) obj.get("keys");
            int k = ((Number) keysObj.get("k")).intValue();

            List<BigInteger[]> bigPoints = new ArrayList<>();

            for (Map.Entry<String, Object> entry : obj.entrySet()) {
                String key = entry.getKey();
                if (key.equals("keys")) continue;

                int xInt;
                try {
                    xInt = Integer.parseInt(key);
                } catch (NumberFormatException e) {
                    continue;
                }

                @SuppressWarnings("unchecked")
                Map<String, Object> shareObj = (Map<String, Object>) entry.getValue();
                int base = Integer.parseInt(shareObj.get("base").toString());
                String valueStr = shareObj.get("value").toString();

                BigInteger x = BigInteger.valueOf(xInt);
                BigInteger y = new BigInteger(valueStr, base);
                bigPoints.add(new BigInteger[]{x, y});
            }

            bigPoints.sort(Comparator.comparing(p -> p[0]));

            System.out.println("Total shares found : " + bigPoints.size());
            System.out.println("Shares needed (k)  : " + k);
            System.out.println();

            if (bigPoints.size() < k) {
                System.err.println("ERROR: Not enough shares (" + bigPoints.size() + " < " + k + ")");
                return;
            }

            Map<BigInteger, Integer> voteMap = new LinkedHashMap<>();
            int[] indices = new int[k];
            int n = bigPoints.size();

            for (int i = 0; i < k; i++) indices[i] = i;

            int totalCombos = 0;
            while (true) {
                List<BigInteger[]> subset = new ArrayList<>();
                for (int idx : indices) subset.add(bigPoints.get(idx));

                BigInteger secret = lagrangeExact(subset);
                if (secret != null) {
                    voteMap.merge(secret, 1, Integer::sum);
                }
                totalCombos++;

                int i = k - 1;
                while (i >= 0 && indices[i] == n - k + i) i--;
                if (i < 0) break;
                indices[i]++;
                for (int j = i + 1; j < k; j++) indices[j] = indices[j - 1] + 1;
            }

            System.out.println("Evaluated " + totalCombos + " combination(s).");

            if (voteMap.isEmpty()) {
                System.err.println("No valid integer secret found across any combination.");
                return;
            }

            BigInteger secret = null;
            int maxVotes = 0;
            for (Map.Entry<BigInteger, Integer> e : voteMap.entrySet()) {
                if (e.getValue() > maxVotes) {
                    maxVotes = e.getValue();
                    secret = e.getKey();
                }
            }

            System.out.println("Winning secret appeared in " + maxVotes + "/" + totalCombos + " combinations.");
            System.out.println();
            System.out.println("=== RECONSTRUCTED SECRET ===");
            System.out.println("Decimal : " + secret);
            System.out.println("Hex     : " + secret.toString(16));
            System.out.println("Binary  : " + secret.toString(2));

        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private static BigInteger lagrangeExact(List<BigInteger[]> points) {
        int k = points.size();

        BigInteger resNum = BigInteger.ZERO;
        BigInteger resDen = BigInteger.ONE;

        for (int i = 0; i < k; i++) {
            BigInteger xi = points.get(i)[0];
            BigInteger yi = points.get(i)[1];

            BigInteger termNum = yi;
            BigInteger termDen = BigInteger.ONE;

            for (int j = 0; j < k; j++) {
                if (i == j) continue;
                BigInteger xj = points.get(j)[0];
                termNum = termNum.multiply(xj.negate());
                termDen = termDen.multiply(xi.subtract(xj));
            }

            resNum = resNum.multiply(termDen).add(termNum.multiply(resDen));
            resDen = resDen.multiply(termDen);

            BigInteger g = resNum.gcd(resDen);
            if (!g.equals(BigInteger.ZERO)) {
                resNum = resNum.divide(g);
                resDen = resDen.divide(g);
            }
        }

        if (resDen.signum() < 0) {
            resNum = resNum.negate();
            resDen = resDen.negate();
        }

        return resDen.equals(BigInteger.ONE) ? resNum : null;
    }

    private static Map<String, Object> parseJsonToMap(String s) throws IOException {
        return new JsonParser(s).parse();
    }

    private static class JsonParser {
        private final String s;
        private int pos = 0;

        JsonParser(String s) { this.s = s; }

        Map<String, Object> parse() throws IOException {
            skipWS();
            Object v = value();
            if (v instanceof Map) {
                @SuppressWarnings("unchecked")
                Map<String, Object> m = (Map<String, Object>) v;
                return m;
            }
            throw new IOException("Root element is not a JSON object");
        }

        private Object value() throws IOException {
            skipWS();
            char c = peek();
            if (c == '{') return object();
            if (c == '"') return string();
            if (c == '-' || Character.isDigit(c)) return number();
            throw new IOException("Unexpected char '" + c + "' at pos " + pos);
        }

        private Map<String, Object> object() throws IOException {
            expect('{');
            Map<String, Object> map = new LinkedHashMap<>();
            skipWS();
            if (peek() == '}') { pos++; return map; }
            while (true) {
                skipWS();
                String key = string();
                skipWS(); expect(':'); skipWS();
                map.put(key, value());
                skipWS();
                if (peek() == ',') { pos++; continue; }
                if (peek() == '}') { pos++; break; }
                throw new IOException("Expected ',' or '}' at pos " + pos);
            }
            return map;
        }

        private String string() throws IOException {
            expect('"');
            StringBuilder sb = new StringBuilder();
            while (true) {
                if (pos >= s.length()) throw new IOException("Unterminated string");
                char c = s.charAt(pos++);
                if (c == '\\') {
                    char e = s.charAt(pos++);
                    switch (e) {
                        case '"': sb.append('"'); break;
                        case '\\': sb.append('\\'); break;
                        case 'n': sb.append('\n'); break;
                        case 'r': sb.append('\r'); break;
                        case 't': sb.append('\t'); break;
                        case 'u':
                            sb.append((char) Integer.parseInt(s.substring(pos, pos + 4), 16));
                            pos += 4; break;
                        default: sb.append(e);
                    }
                } else if (c == '"') {
                    break;
                } else {
                    sb.append(c);
                }
            }
            return sb.toString();
        }

        private Number number() throws IOException {
            int start = pos;
            if (peek() == '-') pos++;
            while (pos < s.length() && Character.isDigit(s.charAt(pos))) pos++;
            boolean isFloat = (pos < s.length() && s.charAt(pos) == '.');
            if (isFloat) {
                pos++;
                while (pos < s.length() && Character.isDigit(s.charAt(pos))) pos++;
            }
            String num = s.substring(start, pos);
            if (isFloat) return Double.parseDouble(num);
            try { return Long.parseLong(num); }
            catch (NumberFormatException e) { return new BigInteger(num); }
        }

        private void skipWS() {
            while (pos < s.length() && Character.isWhitespace(s.charAt(pos))) pos++;
        }

        private char peek() throws IOException {
            if (pos >= s.length()) throw new IOException("Unexpected end of input");
            return s.charAt(pos);
        }

        private void expect(char c) throws IOException {
            char found = peek();
            if (found != c)
                throw new IOException("Expected '" + c + "' but found '" + found + "' at pos " + pos);
            pos++;
        }
    }
}