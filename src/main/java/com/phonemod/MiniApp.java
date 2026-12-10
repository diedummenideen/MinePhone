package com.phonemod;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Mini-App: reine Daten (Seiten mit Text/Buttons/Links), niemals Code. Der Parser ist absichtlich streng und
 * prüft auch dann nochmal, wenn der Server schon geprüft hat: unbekannte Felder, Steuerzeichen, Limits, nur https-Links.
 */
public record MiniApp(String id, String name, String author, String desc, int color, String icon, int version,
                      String start, Map<String, Page> pages) {
	public record Page(String title, List<Item> items) {}
	/** type: heading|text|divider|counter|button|link; arg = Seite (button) bzw. URL (link). */
	public record Item(String type, String text, String arg) {}

	static final Set<String> ICONS = Set.of("letter", "handset", "camera", "person", "gear", "clock", "mic", "speaker", "flip", "plus", "back");
	private static final Pattern PAGE = Pattern.compile("^[a-z0-9_]{1,16}$"), COLOR = Pattern.compile("^#[0-9a-fA-F]{6}$"),
			BAD_CHARS = Pattern.compile("[\\u0000-\\u001f\\u007f-\\u009f\\u202a-\\u202e\\u2066-\\u2069§]");

	public static MiniApp parse(String id, JsonObject o) {
		only(o, Set.of("id", "name", "author", "desc", "color", "icon", "version", "start", "pages"), "app");
		String icon = str(o, "icon", 1, 12);
		if (!ICONS.contains(icon)) throw new IllegalArgumentException("icon");
		String color = str(o, "color", 7, 7);
		if (!COLOR.matcher(color).matches()) throw new IllegalArgumentException("color");
		int version = o.get("version").getAsInt();
		if (version < 1 || version > 999) throw new IllegalArgumentException("version");
		if (!o.has("pages") || !o.get("pages").isJsonObject()) throw new IllegalArgumentException("pages");
		JsonObject po = o.getAsJsonObject("pages");
		if (po.size() < 1 || po.size() > 12) throw new IllegalArgumentException("pages count");
		for (String n : po.keySet()) if (!PAGE.matcher(n).matches()) throw new IllegalArgumentException("page name");
		String start = str(o, "start", 1, 16);
		if (!po.has(start)) throw new IllegalArgumentException("start");
		Map<String, Page> pages = new LinkedHashMap<>();
		for (var e : po.entrySet()) {
			JsonObject p = e.getValue().getAsJsonObject();
			only(p, Set.of("title", "items"), "page");
			JsonArray arr = p.getAsJsonArray("items");
			if (arr.size() > 40) throw new IllegalArgumentException("items");
			List<Item> items = new ArrayList<>();
			for (JsonElement el : arr) {
				JsonObject it = el.getAsJsonObject();
				switch (str(it, "type", 1, 10)) {
					case "heading" -> { only(it, Set.of("type", "text"), "item"); items.add(new Item("heading", str(it, "text", 1, 40), "")); }
					case "text" -> { only(it, Set.of("type", "text"), "item"); items.add(new Item("text", str(it, "text", 1, 200), "")); }
					case "divider" -> { only(it, Set.of("type"), "item"); items.add(new Item("divider", "", "")); }
					case "counter" -> { only(it, Set.of("type", "text"), "item"); items.add(new Item("counter", str(it, "text", 1, 30), "")); }
					case "button" -> {
						only(it, Set.of("type", "text", "goto"), "item");
						String g = str(it, "goto", 1, 16);
						if (!po.has(g)) throw new IllegalArgumentException("goto");
						items.add(new Item("button", str(it, "text", 1, 30), g));
					}
					case "link" -> {
						only(it, Set.of("type", "text", "url"), "item");
						items.add(new Item("link", str(it, "text", 1, 30), checkUrl(str(it, "url", 1, 200))));
					}
					default -> throw new IllegalArgumentException("item type");
				}
			}
			pages.put(e.getKey(), new Page(str(p, "title", 1, 24), List.copyOf(items)));
		}
		return new MiniApp(id, str(o, "name", 1, 20), str(o, "author", 1, 20), o.has("desc") ? str(o, "desc", 0, 120) : "",
				Integer.parseInt(color.substring(1), 16) | 0xFF000000, icon, version, start, Map.copyOf(pages));
	}

	/** Nur https, keine Zugangsdaten/Ports/IP-Adressen/lokale Namen. Wird auch vor dem Öffnen eines Links nochmals geprüft. */
	public static String checkUrl(String v) {
		try {
			URI u = new URI(v);
			String h = u.getHost();
			if (!"https".equals(u.getScheme()) || u.getUserInfo() != null || u.getPort() != -1 || h == null || v.length() > 200
					|| !h.contains(".") || h.matches("[\\d.]+") || h.contains(":") || h.equals("localhost") || h.endsWith(".local")
					|| h.endsWith(".internal") || h.startsWith("xn--") || h.contains(".xn--") || BAD_CHARS.matcher(v).find() || v.chars().anyMatch(Character::isWhitespace))
				throw new IllegalArgumentException("url");
			return u.toASCIIString();
		} catch (java.net.URISyntaxException e) { throw new IllegalArgumentException("url"); }
	}

	private static String str(JsonObject o, String k, int min, int max) {
		if (!o.has(k) || !o.get(k).isJsonPrimitive() || !o.get(k).getAsJsonPrimitive().isString()) throw new IllegalArgumentException(k);
		String s = o.get(k).getAsString().trim();
		int len = s.codePointCount(0, s.length());
		if (len < min || len > max || BAD_CHARS.matcher(s).find()) throw new IllegalArgumentException(k);
		return s;
	}

	private static void only(JsonObject o, Set<String> keys, String where) {
		for (String k : o.keySet()) if (!keys.contains(k)) throw new IllegalArgumentException(where + "." + k);
	}
}
