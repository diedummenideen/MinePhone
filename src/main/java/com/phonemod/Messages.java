package com.phonemod;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.reflect.TypeToken;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Textnachrichten über das Relay; Verlauf lokal in config/phone-messages.json. Gegenüber muss online sein (keine Zwischenspeicherung). */
public final class Messages {
	public record Msg(boolean mine, String text, long at) {}
	public record Thread(String name, List<Msg> list) {}

	static final int MAX_LEN = 300, MAX_KEEP = 200;
	private static final Gson GSON = new Gson();
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("phone-messages.json");
	static final Map<String, Thread> threads = load();
	static final Set<String> unread = new HashSet<>();

	private Messages() {}

	private static Map<String, Thread> load() {
		try {
			Map<String, Thread> m = GSON.fromJson(Files.readString(FILE), new TypeToken<LinkedHashMap<String, Thread>>() {}.getType());
			if (m != null) return m;
		} catch (Exception ignored) { /* first start or corrupt file */ }
		return new LinkedHashMap<>();
	}

	private static void save() {
		try { Files.writeString(FILE, GSON.toJson(threads)); } catch (Exception e) { PhoneMod.LOG.warn("Cannot save messages", e); }
	}

	private static void add(String uuid, String name, Msg m) {
		Thread t = threads.computeIfAbsent(uuid, k -> new Thread(name, new ArrayList<>()));
		t.list().add(m);
		if (t.list().size() > MAX_KEEP) t.list().remove(0);
		threads.remove(uuid);
		threads.put(uuid, t); // zuletzt benutzt ans Ende
		save();
	}

	static void send(String uuid, String name, String text) {
		text = text.trim();
		if (text.isEmpty() || text.length() > MAX_LEN) return;
		JsonObject o = Relay.msg("msg");
		o.addProperty("to", uuid);
		o.addProperty("text", text);
		Relay.send(o);
		add(uuid, name, new Msg(true, text, System.currentTimeMillis()));
	}

	/** Vom Relay-Thread aufgerufen, läuft hier im Hauptthread. */
	static void onIncoming(JsonObject m) {
		String from = m.get("from").getAsString(), name = m.get("name").getAsString(), text = m.get("text").getAsString();
		if (text.length() > MAX_LEN) text = text.substring(0, MAX_LEN);
		add(from, name, new Msg(false, text, System.currentTimeMillis()));
		if (!(PhoneUi.page == PhoneUi.Page.CHAT && from.equals(PhoneUi.chatUuid))) {
			unread.add(from);
			if (!PhoneConfig.I.dnd) CallManager.toast(name + ": " + (text.length() > 30 ? text.substring(0, 30) + "…" : text));
		}
	}
}
