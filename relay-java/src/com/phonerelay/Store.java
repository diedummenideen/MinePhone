package com.phonerelay;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * App-Store: Apps sind reine DATEN (JSON), nie Code. Streng gegen ein festes Schema geprüft (unbekannte Felder werden
 * abgelehnt), in kanonischer Form gespeichert und erst nach Admin-Freigabe sichtbar.
 */
final class Store {
	record Resp(int code, String type, byte[] body) {
		static Resp json(int code, Object o) { return new Resp(code, "application/json", Json.str(o).getBytes(StandardCharsets.UTF_8)); }
	}

	static final Set<String> ICONS = Set.of("letter", "handset", "camera", "person", "gear", "clock", "mic", "speaker", "flip", "plus", "back");
	private static final int MAX_BYTES = 40000, MAX_PAGES = 12, MAX_ITEMS = 40;
	private static final Pattern ID = Pattern.compile("^[a-f0-9]{16}$"), PAGE = Pattern.compile("^[a-z0-9_]{1,16}$"), COLOR = Pattern.compile("^#[0-9a-fA-F]{6}$"),
			BAD = Pattern.compile("[\\u0000-\\u001f\\u007f-\\u009f\\u202a-\\u202e\\u2066-\\u2069§]");
	private static final Map<String, String> STATIC = Map.of("/", "index.html", "/admin", "admin.html", "/style.css", "style.css", "/app.js", "app.js", "/admin.js", "admin.js", "/clock.js", "clock.js");
	private static final Map<String, String> TYPES = Map.of("html", "text/html", "css", "text/css", "js", "text/javascript");

	private final Path pending, approved;
	private final String adminToken;
	private final Map<String, Deque<Long>> uploads = new HashMap<>();
	private final SecureRandom rnd = new SecureRandom();

	Store(Path dir) throws IOException {
		pending = dir.resolve("apps").resolve("pending");
		approved = dir.resolve("apps").resolve("approved");
		Files.createDirectories(pending);
		Files.createDirectories(approved);
		String t = System.getenv("ADMIN_TOKEN");
		Path tf = dir.resolve("admin_token.txt");
		if (t == null || t.isBlank()) {
			if (Files.exists(tf)) t = Files.readString(tf).trim();
			else { t = HexFormat.of().formatHex(rnd.generateSeed(16)); Files.writeString(tf, t); }
		}
		adminToken = t;
	}

	String adminToken() { return adminToken; }

	// ---------- Validierung ----------

	static final class Invalid extends RuntimeException { Invalid(String m) { super(m); } }

	private static void only(Map<String, Object> o, Set<String> keys, String where) {
		for (String k : o.keySet()) if (!keys.contains(k)) throw new Invalid(where + ": unknown field \"" + k + "\"");
	}

	private static String str(Map<String, Object> o, String k, int min, int max, String where) {
		if (!(o.get(k) instanceof String v)) throw new Invalid(where + "." + k + " is missing or not text");
		String s = java.text.Normalizer.normalize(v, java.text.Normalizer.Form.NFC).trim();
		int len = s.codePointCount(0, s.length());
		if (len < min || len > max) throw new Invalid(where + "." + k + ": " + min + "-" + max + " characters allowed");
		if (BAD.matcher(s).find()) throw new Invalid(where + "." + k + ": control/format characters not allowed");
		return s;
	}

	static String url(Object v, String where) {
		if (!(v instanceof String s) || s.length() > 200) throw new Invalid(where + ": invalid URL");
		try {
			URI u = new URI(s);
			String h = u.getHost();
			if (!"https".equals(u.getScheme()) || u.getUserInfo() != null || u.getPort() != -1) throw new Invalid(where + ": only https links without login/port");
			if (h == null || !h.contains(".") || h.matches("[\\d.]+") || h.contains(":") || h.equals("localhost") || h.endsWith(".local") || h.endsWith(".internal")
					|| h.startsWith("xn--") || h.contains(".xn--")) throw new Invalid(where + ": domain not allowed");
			if (BAD.matcher(s).find() || s.chars().anyMatch(Character::isWhitespace)) throw new Invalid(where + ": invalid URL");
			return u.toASCIIString();
		} catch (java.net.URISyntaxException e) { throw new Invalid(where + ": invalid URL"); }
	}

	/** Prüft und normalisiert eine App-Definition (nur bekannte Felder werden übernommen). */
	static Map<String, Object> validate(Object input) {
		Map<String, Object> a = Json.obj(input);
		if (a == null) throw new Invalid("App must be a JSON object");
		only(a, Set.of("name", "author", "desc", "color", "icon", "version", "start", "pages"), "app");
		Map<String, Object> out = new LinkedHashMap<>();
		out.put("name", str(a, "name", 1, 20, "app"));
		out.put("author", str(a, "author", 1, 20, "app"));
		out.put("desc", str(a, "desc", 0, 120, "app"));
		if (!(a.get("color") instanceof String c) || !COLOR.matcher(c).matches()) throw new Invalid("app.color must look like #RRGGBB");
		out.put("color", c.toLowerCase());
		if (!(a.get("icon") instanceof String ic) || !ICONS.contains(ic)) throw new Invalid("app.icon must be one of: " + String.join(", ", new java.util.TreeSet<>(ICONS)));
		out.put("icon", ic);
		if (!(a.get("version") instanceof Long ver) || ver < 1 || ver > 999) throw new Invalid("app.version: integer 1-999");
		out.put("version", ver);
		Map<String, Object> pages = Json.obj(a.get("pages"));
		if (pages == null) throw new Invalid("app.pages missing");
		if (pages.isEmpty() || pages.size() > MAX_PAGES) throw new Invalid("1-" + MAX_PAGES + " pages allowed");
		for (String n : pages.keySet()) if (!PAGE.matcher(n).matches()) throw new Invalid("Page name \"" + n + "\": only a-z, 0-9, _ (max 16)");
		if (!(a.get("start") instanceof String st) || !pages.containsKey(st)) throw new Invalid("app.start must be an existing page");
		out.put("start", st);
		Map<String, Object> outPages = new LinkedHashMap<>();
		for (var e : pages.entrySet()) {
			String n = e.getKey();
			Map<String, Object> p = Json.obj(e.getValue());
			if (p == null) throw new Invalid("Page " + n + " invalid");
			only(p, Set.of("title", "items"), "pages." + n);
			if (!(p.get("items") instanceof List<?> items) || items.size() > MAX_ITEMS) throw new Invalid("pages." + n + ".items: list with at most " + MAX_ITEMS + " entries");
			List<Object> outItems = new ArrayList<>();
			for (int i = 0; i < items.size(); i++) {
				String w = "pages." + n + ".items[" + i + "]";
				Map<String, Object> it = Json.obj(items.get(i));
				if (it == null) throw new Invalid(w + " invalid");
				String type = it.get("type") instanceof String t ? t : "";
				switch (type) {
					case "heading" -> { only(it, Set.of("type", "text"), w); outItems.add(Json.map("type", "heading", "text", str(it, "text", 1, 40, w))); }
					case "text" -> { only(it, Set.of("type", "text"), w); outItems.add(Json.map("type", "text", "text", str(it, "text", 1, 200, w))); }
					case "divider" -> { only(it, Set.of("type"), w); outItems.add(Json.map("type", "divider")); }
					case "counter" -> { only(it, Set.of("type", "text"), w); outItems.add(Json.map("type", "counter", "text", str(it, "text", 1, 30, w))); }
					case "button" -> {
						only(it, Set.of("type", "text", "goto"), w);
						if (!(it.get("goto") instanceof String g) || !pages.containsKey(g)) throw new Invalid(w + ".goto: unknown page");
						outItems.add(Json.map("type", "button", "text", str(it, "text", 1, 30, w), "goto", g));
					}
					case "link" -> { only(it, Set.of("type", "text", "url"), w); outItems.add(Json.map("type", "link", "text", str(it, "text", 1, 30, w), "url", url(it.get("url"), w + ".url"))); }
					default -> throw new Invalid(w + ".type must be heading, text, button, link, counter or divider");
				}
			}
			outPages.put(n, Json.map("title", str(p, "title", 1, 24, "pages." + n), "items", outItems));
		}
		out.put("pages", outPages);
		if (Json.str(out).getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) throw new Invalid("App too large (max 40 KB)");
		return out;
	}

	// ---------- Speicher ----------

	private List<String> ids(Path dir) throws IOException {
		try (Stream<Path> s = Files.list(dir)) {
			return s.map(p -> p.getFileName().toString()).filter(f -> f.endsWith(".json")).map(f -> f.substring(0, f.length() - 5)).filter(i -> ID.matcher(i).matches()).sorted().toList();
		}
	}

	private Map<String, Object> read(Path dir, String id) throws IOException { return Json.obj(Json.parse(Files.readString(dir.resolve(id + ".json")))); }

	private Map<String, Object> meta(String id, Map<String, Object> a) {
		return Json.map("id", id, "name", a.get("name"), "author", a.get("author"), "desc", a.get("desc"), "color", a.get("color"), "icon", a.get("icon"), "version", a.get("version"));
	}

	private synchronized boolean rateOk(String ip) {
		long now = System.currentTimeMillis();
		Deque<Long> l = uploads.computeIfAbsent(ip, k -> new ArrayDeque<>());
		while (!l.isEmpty() && now - l.peekFirst() > 3600000) l.pollFirst();
		if (l.size() >= 5) return false;
		l.add(now);
		return true;
	}

	private boolean isAdmin(Map<String, String> headers) {
		return MessageDigest.isEqual(headers.getOrDefault("x-admin-token", "").getBytes(StandardCharsets.UTF_8), adminToken.getBytes(StandardCharsets.UTF_8));
	}

	private static byte[] resource(String name) throws IOException {
		try (InputStream in = Store.class.getResourceAsStream("/public/" + name)) {
			if (in == null) throw new IOException("missing resource " + name);
			return in.readAllBytes();
		}
	}

	// ---------- HTTP-Routen ----------

	Resp handle(String method, String path, Map<String, String> headers, byte[] body, String ip) {
		try {
			if (method.equals("GET") && STATIC.containsKey(path)) {
				String f = STATIC.get(path);
				return new Resp(200, TYPES.get(f.substring(f.lastIndexOf('.') + 1)), resource(f));
			}
			if (method.equals("GET") && path.equals("/api/apps")) {
				List<Object> l = new ArrayList<>();
				for (String id : ids(approved)) l.add(meta(id, read(approved, id)));
				return Resp.json(200, l);
			}
			if (method.equals("GET") && path.startsWith("/api/apps/")) {
				String id = path.substring("/api/apps/".length());
				if (ID.matcher(id).matches() && Files.exists(approved.resolve(id + ".json"))) {
					Map<String, Object> m = new LinkedHashMap<>();
					m.put("id", id);
					m.putAll(read(approved, id));
					return Resp.json(200, m);
				}
			}
			if (method.equals("POST") && (path.equals("/api/validate") || path.equals("/api/upload"))) {
				Map<String, Object> app = validate(parseBody(body));
				if (path.equals("/api/validate")) return Resp.json(200, Json.map("ok", true));
				if (!rateOk(ip)) return Resp.json(429, Json.map("error", "Too many uploads, try again later"));
				if (ids(pending).size() >= 200) return Resp.json(503, Json.map("error", "Queue full"));
				String id = HexFormat.of().formatHex(rnd.generateSeed(8));
				Files.writeString(pending.resolve(id + ".json"), Json.str(app));
				return Resp.json(200, Json.map("ok", true, "msg", "Submitted! It becomes visible after admin approval."));
			}
			if (path.startsWith("/api/admin/")) {
				if (!isAdmin(headers)) return Resp.json(403, Json.map("error", "Wrong admin token"));
				if (method.equals("GET") && path.equals("/api/admin/pending")) {
					List<Object> l = new ArrayList<>();
					for (String id : ids(pending)) l.add(Json.map("id", id, "app", read(pending, id)));
					return Resp.json(200, l);
				}
				if (method.equals("GET") && path.equals("/api/admin/approved")) {
					List<Object> l = new ArrayList<>();
					for (String id : ids(approved)) l.add(meta(id, read(approved, id)));
					return Resp.json(200, l);
				}
				String[] p = path.split("/");
				if (method.equals("POST") && p.length == 5 && Set.of("approve", "reject", "remove").contains(p[3]) && ID.matcher(p[4]).matches()) {
					Path dir = p[3].equals("remove") ? approved : pending, f = dir.resolve(p[4] + ".json");
					if (!Files.exists(f)) return Resp.json(404, Json.map("error", "not found"));
					if (p[3].equals("approve")) Files.writeString(approved.resolve(p[4] + ".json"), Json.str(validate(read(pending, p[4])))); // erneut prüfen
					Files.delete(f);
					return Resp.json(200, Json.map("ok", true));
				}
			}
			return Resp.json(404, Json.map("error", "not found"));
		} catch (Invalid e) {
			return Resp.json(400, Json.map("error", e.getMessage()));
		} catch (Exception e) {
			return Resp.json(500, Json.map("error", "server error"));
		}
	}

	private static Object parseBody(byte[] b) {
		try { return Json.parse(new String(b, StandardCharsets.UTF_8)); } catch (RuntimeException e) { throw new Invalid("not valid JSON"); }
	}
}
