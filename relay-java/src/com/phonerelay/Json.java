package com.phonerelay;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Minimaler JSON-Parser/-Writer (keine Abhängigkeiten). Objekte = Map, Arrays = List, Zahlen = Long/Double. */
final class Json {
	private Json() {}

	static Object parse(String s) {
		P p = new P(s);
		p.ws();
		Object v = p.val(0);
		p.ws();
		if (p.i != s.length()) throw new IllegalArgumentException("trailing data");
		return v;
	}

	@SuppressWarnings("unchecked")
	static Map<String, Object> obj(Object o) { return o instanceof Map<?, ?> ? (Map<String, Object>) o : null; }

	static String str(Object o) {
		StringBuilder b = new StringBuilder();
		write(b, o);
		return b.toString();
	}

	static void write(StringBuilder b, Object o) {
		if (o == null) b.append("null");
		else if (o instanceof String s) {
			b.append('"');
			for (int i = 0; i < s.length(); i++) {
				char c = s.charAt(i);
				switch (c) {
					case '"' -> b.append("\\\"");
					case '\\' -> b.append("\\\\");
					case '\n' -> b.append("\\n");
					case '\r' -> b.append("\\r");
					case '\t' -> b.append("\\t");
					default -> { if (c < 0x20) b.append(String.format("\\u%04x", (int) c)); else b.append(c); }
				}
			}
			b.append('"');
		} else if (o instanceof Map<?, ?> m) {
			b.append('{');
			boolean first = true;
			for (var e : m.entrySet()) { if (!first) b.append(','); first = false; write(b, String.valueOf(e.getKey())); b.append(':'); write(b, e.getValue()); }
			b.append('}');
		} else if (o instanceof List<?> l) {
			b.append('[');
			for (int i = 0; i < l.size(); i++) { if (i > 0) b.append(','); write(b, l.get(i)); }
			b.append(']');
		} else b.append(o); // Number / Boolean
	}

	/** Kleine Map-Hilfe: map("t","end","reason","busy"). */
	static Map<String, Object> map(Object... kv) {
		Map<String, Object> m = new LinkedHashMap<>();
		for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
		return m;
	}

	private static final class P {
		final String s;
		int i;
		P(String s) { this.s = s; }

		void ws() { while (i < s.length() && " \t\r\n".indexOf(s.charAt(i)) >= 0) i++; }

		char peek() { if (i >= s.length()) throw new IllegalArgumentException("unexpected end"); return s.charAt(i); }

		Object val(int depth) {
			if (depth > 24) throw new IllegalArgumentException("too deep");
			char c = peek();
			if (c == '{') {
				i++;
				Map<String, Object> m = new LinkedHashMap<>();
				ws();
				if (peek() == '}') { i++; return m; }
				while (true) {
					ws();
					if (peek() != '"') throw new IllegalArgumentException("key expected");
					String k = string();
					ws();
					if (peek() != ':') throw new IllegalArgumentException(": expected");
					i++;
					ws();
					m.put(k, val(depth + 1));
					ws();
					char d = peek();
					i++;
					if (d == '}') return m;
					if (d != ',') throw new IllegalArgumentException(", expected");
				}
			}
			if (c == '[') {
				i++;
				List<Object> l = new ArrayList<>();
				ws();
				if (peek() == ']') { i++; return l; }
				while (true) {
					ws();
					l.add(val(depth + 1));
					ws();
					char d = peek();
					i++;
					if (d == ']') return l;
					if (d != ',') throw new IllegalArgumentException(", expected");
				}
			}
			if (c == '"') return string();
			if (s.startsWith("true", i)) { i += 4; return Boolean.TRUE; }
			if (s.startsWith("false", i)) { i += 5; return Boolean.FALSE; }
			if (s.startsWith("null", i)) { i += 4; return null; }
			int st = i;
			while (i < s.length() && "+-0123456789.eE".indexOf(s.charAt(i)) >= 0) i++;
			String n = s.substring(st, i);
			if (n.isEmpty()) throw new IllegalArgumentException("bad value");
			try { return n.matches("-?\\d{1,18}") ? (Object) Long.parseLong(n) : (Object) Double.parseDouble(n); }
			catch (NumberFormatException e) { throw new IllegalArgumentException("bad number"); }
		}

		String string() {
			i++; // "
			StringBuilder b = new StringBuilder();
			while (true) {
				char c = peek();
				i++;
				if (c == '"') return b.toString();
				if (c < 0x20) throw new IllegalArgumentException("control char in string");
				if (c != '\\') { b.append(c); continue; }
				char e = peek();
				i++;
				switch (e) {
					case '"', '\\', '/' -> b.append(e);
					case 'n' -> b.append('\n');
					case 'r' -> b.append('\r');
					case 't' -> b.append('\t');
					case 'b' -> b.append('\b');
					case 'f' -> b.append('\f');
					case 'u' -> {
						if (i + 4 > s.length()) throw new IllegalArgumentException("bad escape");
						b.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
						i += 4;
					}
					default -> throw new IllegalArgumentException("bad escape");
				}
			}
		}
	}
}
