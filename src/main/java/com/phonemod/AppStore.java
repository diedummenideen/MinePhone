package com.phonemod;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;

/** Store-Client: lädt App-Liste und Apps (nur JSON-Daten, max 64 KB) vom Relay und verwaltet installierte Apps. */
public final class AppStore {
	public record Entry(String id, String name, String author, String desc, int version) {}

	private static final Path DIR = FabricLoader.getInstance().getConfigDir().resolve("phone").resolve("apps");
	private static final Pattern ID = Pattern.compile("^[a-f0-9]{16}$");
	private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(6)).followRedirects(HttpClient.Redirect.NEVER).build();
	private static final Map<String, MiniApp> INSTALLED = new HashMap<>();
	private static boolean loaded;

	public static volatile List<Entry> entries = List.of();
	public static volatile String status = "";

	private AppStore() {}

	/** Basis-URL der Website: ws://h:p -> http://h:p. */
	public static String baseUrl() {
		String u = PhoneConfig.I.relayUrl.trim();
		u = u.startsWith("wss://") ? "https://" + u.substring(6) : u.startsWith("ws://") ? "http://" + u.substring(5) : u;
		return u.endsWith("/") ? u.substring(0, u.length() - 1) : u;
	}

	private static String get(String path) throws Exception {
		HttpResponse<InputStream> r = HTTP.send(HttpRequest.newBuilder(URI.create(baseUrl() + path)).timeout(Duration.ofSeconds(8)).build(), HttpResponse.BodyHandlers.ofInputStream());
		try (InputStream in = r.body()) {
			if (r.statusCode() != 200) throw new IllegalStateException("HTTP " + r.statusCode());
			byte[] b = in.readNBytes(65536 + 1);
			if (b.length > 65536) throw new IllegalStateException("too large");
			return new String(b, StandardCharsets.UTF_8);
		}
	}

	public static void refresh() {
		status = "Loading…";
		CompletableFuture.runAsync(() -> {
			try {
				List<Entry> l = new ArrayList<>();
				JsonArray a = JsonParser.parseString(get("/api/apps")).getAsJsonArray();
				for (JsonElement e : a) {
					JsonObject o = e.getAsJsonObject();
					String id = o.get("id").getAsString();
					if (!ID.matcher(id).matches()) continue;
					l.add(new Entry(id, clip(o.get("name").getAsString(), 20), clip(o.get("author").getAsString(), 20), clip(o.get("desc").getAsString(), 120), o.get("version").getAsInt()));
				}
				entries = l;
				status = l.isEmpty() ? "No apps in the store yet" : "";
			} catch (Exception e) { status = "Store unreachable"; }
		});
	}

	private static String clip(String s, int n) { return (s.length() > n ? s.substring(0, n) : s).replace('§', ' '); }

	public static void install(String id) {
		if (!ID.matcher(id).matches()) return;
		CompletableFuture.runAsync(() -> {
			try {
				JsonObject o = JsonParser.parseString(get("/api/apps/" + id)).getAsJsonObject();
				MiniApp app = MiniApp.parse(id, o); // Client prüft selbst, egal was der Server behauptet
				Files.createDirectories(DIR);
				Files.writeString(DIR.resolve(id + ".json"), o.toString());
				Minecraft.getInstance().execute(() -> { INSTALLED.put(id, app); CallManager.toast(app.name() + " installed"); });
			} catch (Exception e) {
				PhoneMod.LOG.warn("install {} failed: {}", id, e.toString());
				Minecraft.getInstance().execute(() -> CallManager.toast("Install failed"));
			}
		});
	}

	public static void remove(String id) {
		if (!ID.matcher(id).matches()) return;
		try { Files.deleteIfExists(DIR.resolve(id + ".json")); } catch (Exception ignored) { /* already gone */ }
		INSTALLED.remove(id);
	}

	public static synchronized List<MiniApp> installed() {
		if (!loaded) {
			loaded = true;
			try (var s = Files.isDirectory(DIR) ? Files.list(DIR) : java.util.stream.Stream.<Path>empty()) {
				s.forEach(p -> {
					String f = p.getFileName().toString();
					if (!f.endsWith(".json") || !ID.matcher(f.substring(0, f.length() - 5)).matches()) return;
					try {
						String id = f.substring(0, f.length() - 5);
						INSTALLED.put(id, MiniApp.parse(id, JsonParser.parseString(Files.readString(p)).getAsJsonObject()));
					} catch (Exception e) { PhoneMod.LOG.warn("ignoring invalid app file {}", f); }
				});
			} catch (Exception ignored) { /* no apps yet */ }
		}
		return new ArrayList<>(INSTALLED.values());
	}

	public static boolean isInstalled(String id) { installed(); return INSTALLED.containsKey(id); }
	public static MiniApp app(String id) { installed(); return INSTALLED.get(id); }
}
