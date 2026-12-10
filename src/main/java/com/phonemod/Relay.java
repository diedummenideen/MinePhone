package com.phonemod;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;

/** WebSocket-Verbindung zum Relay: Signalisierung (JSON) und Medien (binär). Bleibt über Serverwechsel bestehen. */
public final class Relay {
	public enum S { OFF, CONNECTING, ONLINE }
	public record User(String uuid, String name, String number) {}

	public static volatile S state = S.OFF;
	public static volatile String myNumber = "";
	public static volatile List<User> users = List.of();
	/** Nur für Sonderkonten (vom Relay vergeben): alle bekannten Spieler, auch offline. */
	public static volatile boolean vip;
	public static volatile List<PhoneConfig.Contact> known = List.of();
	public static volatile String lastError = "";

	private static final HttpClient HTTP = HttpClient.newHttpClient();
	private static volatile WebSocket ws;
	private static volatile boolean want;
	private static CompletableFuture<?> sendChain = CompletableFuture.completedFuture(null);

	private Relay() {}

	public static void start() {
		want = true;
		if (state != S.OFF) return;
		state = S.CONNECTING;
		lastError = "";
		try {
			HTTP.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(8))
					.buildAsync(URI.create(PhoneConfig.I.relayUrl.trim()), new Listener())
					.whenComplete((w, e) -> {
						if (e != null) { lastError = String.valueOf(e.getCause() != null ? e.getCause().getMessage() : e.getMessage()); dropped(); }
						else ws = w;
					});
		} catch (Exception e) { // bad URL
			lastError = e.getMessage();
			state = S.OFF;
			want = false;
		}
	}

	public static void stop() {
		want = false;
		WebSocket w = ws;
		if (w != null) w.sendClose(WebSocket.NORMAL_CLOSURE, "bye");
		ws = null;
		state = S.OFF;
		users = List.of();
	}

	public static void restart() { stop(); start(); }

	private static void dropped() {
		ws = null;
		state = S.OFF;
		users = List.of();
		Minecraft.getInstance().execute(CallManager::onRelayLost);
		if (want) CompletableFuture.delayedExecutor(5, TimeUnit.SECONDS).execute(() -> { if (want) start(); });
	}

	public static synchronized void send(JsonObject o) {
		WebSocket w = ws;
		if (w != null) sendChain = sendChain.thenCompose(x -> w.sendText(o.toString(), true)).exceptionally(e -> null);
	}

	private static final java.util.concurrent.atomic.AtomicInteger queued = new java.util.concurrent.atomic.AtomicInteger();

	/** Medienframes werden verworfen, wenn die Leitung hinterherhinkt (sonst wächst die Warteschlange bis zum Absturz). */
	public static synchronized void sendBinary(byte[] b) {
		WebSocket w = ws;
		if (w == null || state != S.ONLINE) return;
		if (queued.get() >= (b[0] == 3 ? 1 : 25)) return;
		queued.incrementAndGet();
		sendChain = sendChain.thenCompose(x -> w.sendBinary(ByteBuffer.wrap(b), true)).exceptionally(e -> null).whenComplete((r, e) -> queued.decrementAndGet());
	}

	public static JsonObject msg(String type) {
		JsonObject o = new JsonObject();
		o.addProperty("t", type);
		return o;
	}

	public static void refreshUsers() { if (state == S.ONLINE) send(msg("who")); }

	private static final class Listener implements WebSocket.Listener {
		private final StringBuilder text = new StringBuilder();
		private final ByteArrayOutputStream bin = new ByteArrayOutputStream();

		@Override public void onOpen(WebSocket w) { ws = w; w.request(1); }

		@Override public CompletionStage<?> onText(WebSocket w, CharSequence d, boolean last) {
			text.append(d);
			w.request(1);
			if (last) {
				String m = text.toString();
				text.setLength(0);
				try { handle(JsonParser.parseString(m).getAsJsonObject()); } catch (Exception e) { PhoneMod.LOG.warn("Bad relay message", e); }
			}
			return null;
		}

		@Override public CompletionStage<?> onBinary(WebSocket w, ByteBuffer d, boolean last) {
			byte[] b = new byte[d.remaining()];
			d.get(b);
			bin.write(b, 0, b.length);
			w.request(1);
			if (last) { byte[] all = bin.toByteArray(); bin.reset(); CallManager.onBinary(all); }
			return null;
		}

		@Override public CompletionStage<?> onClose(WebSocket w, int code, String reason) { dropped(); return null; }
		@Override public void onError(WebSocket w, Throwable e) { lastError = String.valueOf(e.getMessage()); dropped(); }

		private void handle(JsonObject m) {
			switch (m.get("t").getAsString()) {
				case "hello" -> CompletableFuture.runAsync(() -> authenticate(m.get("nonce").getAsString()));
				case "ready" -> { myNumber = m.get("number").getAsString(); vip = m.has("vip") && m.get("vip").getAsBoolean(); state = S.ONLINE; refreshUsers(); ProfilePics.upload(); }
				case "pic" -> { String id = m.get("uuid").getAsString(), d = m.get("data").getAsString(); Minecraft.getInstance().execute(() -> ProfilePics.put(id, d)); }
				case "users" -> {
					List<User> l = new ArrayList<>();
					JsonArray a = m.getAsJsonArray("list");
					for (JsonElement e : a) {
						JsonObject u = e.getAsJsonObject();
						l.add(new User(u.get("uuid").getAsString(), u.get("name").getAsString(), u.get("number").getAsString()));
					}
					users = l;
					if (m.has("known")) {
						List<PhoneConfig.Contact> k = new ArrayList<>();
						for (JsonElement e : m.getAsJsonArray("known")) k.add(new PhoneConfig.Contact(e.getAsJsonObject().get("name").getAsString(), e.getAsJsonObject().get("uuid").getAsString()));
						known = k;
					}
				}
				case "msg" -> Minecraft.getInstance().execute(() -> Messages.onIncoming(m));
				case "msgfail" -> CallManager.toast("Not delivered: recipient offline");
				case "error" -> lastError = m.get("msg").getAsString();
				default -> Minecraft.getInstance().execute(() -> CallManager.onRelay(m));
			}
		}

		private void authenticate(String nonce) {
			Minecraft mc = Minecraft.getInstance();
			net.minecraft.client.User u = mc.getUser();
			try { // Mojang-Session: das Relay prüft per hasJoined, dass wir wirklich diese UUID sind
				Gfx.joinServer(mc, nonce);
			} catch (Exception e) { PhoneMod.LOG.warn("joinServer failed (offline account?): {}", e.toString()); }
			JsonObject o = msg("auth");
			o.addProperty("uuid", u.getProfileId().toString());
			o.addProperty("name", u.getName());
			send(o);
		}
	}
}
