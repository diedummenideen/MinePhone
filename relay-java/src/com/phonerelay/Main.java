package com.phonerelay;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * Phone-Relay als einzelne JAR: WebSocket (Anrufe, Port 45590) + Website/App-Store (Port 80, auch auf 45590 erreichbar).
 * Start: java -jar phone-relay.jar   [--port 45590] [--web-port 80] [--insecure] [--data ordner]
 */
public final class Main {
	static final class Call {
		String peer; // Hauptgegenüber (Signalisierung)
		final Set<String> others = new java.util.LinkedHashSet<>(); // weitere Teilnehmer eines Gruppenanrufs
		boolean invite; // zu einem laufenden Anruf eingeladen
		String state; // out | in | active
		ScheduledFuture<?> timer;
		Call(String peer, String state) { this.peer = peer; this.state = state; }
	}

	static final class User {
		final String uuid, name, number;
		final Ws ws;
		Call call;
		User(String uuid, String name, String number, Ws ws) { this.uuid = uuid; this.name = name; this.number = number; this.ws = ws; }
	}

	// Sonderkonten, die ALLE Spieler (auch offline) als Kontakte sehen: 2Raptrix, Raptrix_
	static final Set<String> VIP = Set.of("0b1792ef-4291-452e-b7b7-6489dd7d1d77", "ac61b63c-d367-4514-9483-7e8e5b2a2436");
	private static final Pattern UUID_RE = Pattern.compile("^[0-9a-fA-F-]{36}$"), NAME_RE = Pattern.compile("^\\w{1,16}$"), B64 = Pattern.compile("^[A-Za-z0-9+/=]*$");
	private static final long RING_MS = 45000;

	private final boolean insecure;
	private final Path dir;
	final Store store;
	private final Map<String, User> users = new HashMap<>();
	private final Map<String, String> pics = new HashMap<>();
	private final Map<String, Object> numbers, known;
	private final ScheduledExecutorService timers = Executors.newSingleThreadScheduledExecutor(r -> { Thread t = new Thread(r, "timers"); t.setDaemon(true); return t; });
	private final SecureRandom rnd = new SecureRandom();
	private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
	private final List<ServerSocket> sockets = new ArrayList<>();

	Main(Path dir, boolean insecure) throws IOException {
		this.dir = dir;
		this.insecure = insecure;
		Files.createDirectories(dir);
		this.store = new Store(dir);
		this.numbers = load("numbers.json");
		this.known = load("known_users.json");
	}

	private Map<String, Object> load(String f) {
		try { Map<String, Object> m = Json.obj(Json.parse(Files.readString(dir.resolve(f)))); if (m != null) return m; } catch (Exception ignored) { /* first start */ }
		return new LinkedHashMap<>();
	}

	private void save(String f, Map<String, Object> m) {
		try { Files.writeString(dir.resolve(f), Json.str(m)); } catch (IOException e) { System.err.println("cannot save " + f + ": " + e); }
	}

	public static void main(String[] a) throws Exception {
		int port = env("PORT", 45590), web = env("WEB_PORT", 80);
		boolean insecure = "1".equals(System.getenv("INSECURE"));
		Path dir = Path.of(".");
		for (int i = 0; i < a.length; i++) switch (a[i]) {
			case "--port" -> port = Integer.parseInt(a[++i]);
			case "--web-port" -> web = Integer.parseInt(a[++i]);
			case "--insecure" -> insecure = true;
			case "--data" -> dir = Path.of(a[++i]);
			default -> { System.err.println("unknown option " + a[i]); System.exit(2); }
		}
		Main m = new Main(dir, insecure);
		m.listen(port, true);
		if (web > 0 && web != port) m.listen(web, false);
		System.out.println("Admin page: /admin   Admin token: " + m.store.adminToken());
		if (insecure) System.out.println("WARNING: --insecure: logins are NOT verified with Mojang (tests / offline accounts only).");
	}

	private static int env(String k, int def) { String v = System.getenv(k); return v == null || v.isBlank() ? def : Integer.parseInt(v.trim()); }

	/** Startet einen Listener; auf Port 80 fehlen unter Linux oft Rechte, dann läuft der Rest trotzdem weiter. */
	void listen(int port, boolean required) throws IOException {
		try {
			ServerSocket ss = new ServerSocket(port, 100, null);
			sockets.add(ss);
			Thread t = new Thread(() -> {
				while (!ss.isClosed()) {
					try { Socket s = ss.accept(); Thread c = new Thread(() -> connection(s), "conn"); c.setDaemon(true); c.start(); }
					catch (IOException e) { if (!ss.isClosed()) System.err.println("accept: " + e); }
				}
			}, "accept-" + port);
			t.setDaemon(false);
			t.start();
			System.out.println((required ? "Relay + website listening on :" : "Website listening on :") + port);
		} catch (IOException e) {
			if (required) throw e;
			System.err.println("Cannot open port " + port + " (" + e.getMessage() + "). On Linux ports below 1024 need root or: sudo setcap cap_net_bind_service=+ep $(readlink -f $(which java)). The website stays available on the relay port.");
		}
	}

	void stop() { for (ServerSocket s : sockets) try { s.close(); } catch (IOException ignored) { /* closing */ } }

	// ---------- HTTP / WebSocket-Eingang ----------

	private static String line(InputStream in, int max) throws IOException {
		StringBuilder b = new StringBuilder();
		int c;
		while ((c = in.read()) != -1) {
			if (c == '\n') return b.toString();
			if (c != '\r') b.append((char) c);
			if (b.length() > max) throw new IOException("line too long");
		}
		return null;
	}

	private void connection(Socket s) {
		try (s) {
			s.setSoTimeout(15000);
			InputStream in = new BufferedInputStream(s.getInputStream());
			OutputStream out = s.getOutputStream();
			String req = line(in, 4096);
			if (req == null) return;
			String[] rl = req.split(" ");
			if (rl.length != 3) return;
			Map<String, String> h = new HashMap<>();
			for (int i = 0; i < 64; i++) {
				String l = line(in, 8192);
				if (l == null) return;
				if (l.isEmpty()) break;
				int c = l.indexOf(':');
				if (c > 0) h.put(l.substring(0, c).trim().toLowerCase(), l.substring(c + 1).trim());
			}
			String path = rl[1].split("\\?")[0];
			String ip = s.getInetAddress().getHostAddress();
			if ("websocket".equalsIgnoreCase(h.get("upgrade")) && h.containsKey("sec-websocket-key")) {
				String acc = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1").digest((h.get("sec-websocket-key") + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").getBytes(StandardCharsets.US_ASCII)));
				out.write(("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: " + acc + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
				out.flush();
				s.setSoTimeout(120000); // der Mod fragt alle 5 s die Nutzerliste ab
				session(new Ws(s, in, out));
				return;
			}
			byte[] body = new byte[0];
			if (rl[0].equals("POST")) {
				int len;
				try { len = Integer.parseInt(h.getOrDefault("content-length", "-1")); } catch (NumberFormatException e) { len = -1; }
				if (len < 0 || len > 60000) { write(out, new Store.Resp(413, "application/json", "{\"error\":\"too large\"}".getBytes(StandardCharsets.UTF_8))); return; }
				body = in.readNBytes(len);
			}
			write(out, store.handle(rl[0], path, h, body, ip));
		} catch (Exception ignored) { /* Verbindung verworfen */ }
	}

	private static void write(OutputStream out, Store.Resp r) throws IOException {
		String head = "HTTP/1.1 " + r.code() + " " + (r.code() == 200 ? "OK" : "Error") + "\r\nContent-Type: " + r.type() + "; charset=utf-8\r\nContent-Length: " + r.body().length
				+ "\r\nX-Content-Type-Options: nosniff\r\nCache-Control: no-store\r\nContent-Security-Policy: default-src 'self'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'\r\nConnection: close\r\n\r\n";
		out.write(head.getBytes(StandardCharsets.US_ASCII));
		out.write(r.body());
		out.flush();
	}

	// ---------- Relay-Logik ----------

	private void send(User u, Map<String, Object> m) { u.ws.text(Json.str(m)); }

	private void session(Ws ws) throws IOException {
		String nonce = HexFormat.of().formatHex(rnd.generateSeed(8));
		ws.text(Json.str(Json.map("t", "hello", "nonce", nonce)));
		User u = null;
		try {
			Ws.Msg msg;
			while ((msg = ws.read()) != null) {
				if (msg.binary()) { forward(u, msg.data()); continue; }
				Map<String, Object> m;
				try { m = Json.obj(Json.parse(new String(msg.data(), StandardCharsets.UTF_8))); } catch (RuntimeException e) { continue; }
				if (m == null || !(m.get("t") instanceof String t)) continue;
				if (t.equals("auth")) {
					if (u != null) continue;
					u = auth(ws, m, nonce);
					if (u == null) return;
					continue;
				}
				if (u != null) message(u, t, m);
			}
		} finally {
			if (u != null) {
				synchronized (this) { if (users.get(u.uuid) == u) { endCall(u, "ended"); users.remove(u.uuid); } }
			}
			ws.close();
		}
	}

	private User auth(Ws ws, Map<String, Object> m, String nonce) {
		if (!(m.get("uuid") instanceof String uuid) || !UUID_RE.matcher(uuid).matches() || !(m.get("name") instanceof String name) || !NAME_RE.matcher(name).matches()) return null;
		uuid = uuid.toLowerCase();
		if (!verify(name, nonce, uuid)) { ws.text(Json.str(Json.map("t", "error", "msg", "Mojang verification failed"))); return null; }
		synchronized (this) {
			User old = users.get(uuid);
			if (old != null) { endCall(old, "ended"); old.ws.close(); }
			String number = numberOf(uuid);
			User u = new User(uuid, name, number, ws);
			users.put(uuid, u);
			if (!name.equals(known.get(uuid))) { known.put(uuid, name); save("known_users.json", known); }
			send(u, Json.map("t", "ready", "number", number, "vip", VIP.contains(uuid)));
			return u;
		}
	}

	private boolean verify(String name, String nonce, String uuid) {
		if (insecure) return true;
		try {
			HttpResponse<String> r = http.send(HttpRequest.newBuilder(URI.create("https://sessionserver.mojang.com/session/minecraft/hasJoined?username=" + URLEncoder.encode(name, StandardCharsets.UTF_8) + "&serverId=" + nonce))
					.timeout(Duration.ofSeconds(8)).build(), HttpResponse.BodyHandlers.ofString());
			Map<String, Object> j = r.statusCode() == 200 ? Json.obj(Json.parse(r.body())) : null;
			return j != null && uuid.replace("-", "").equals(j.get("id"));
		} catch (Exception e) { return false; }
	}

	/** Jeder Spieler bekommt einmalig eine zufällige, eindeutige Nummer NNN-NNN-NNNN (numbers.json). */
	private String numberOf(String uuid) {
		if (numbers.get(uuid) instanceof String n) return n;
		Set<Object> used = new java.util.HashSet<>(numbers.values());
		String n;
		do { String d = String.valueOf(1_000_000_000L + (rnd.nextLong() & Long.MAX_VALUE) % 9_000_000_000L); n = d.substring(0, 3) + "-" + d.substring(3, 6) + "-" + d.substring(6); } while (used.contains(n));
		numbers.put(uuid, n);
		save("numbers.json", numbers);
		return n;
	}

	private void forward(User u, byte[] data) {
		if (u == null || data.length == 0 || data.length > (data[0] == 3 ? 200000 : 4096)) return; // Typ 3 = Video (JPEG)
		List<User> to = new ArrayList<>();
		synchronized (this) {
			if (u.call == null || !u.call.state.equals("active")) return;
			boolean group = !u.call.others.isEmpty();
			if (group && data[0] != 4) return; // Gruppenanrufe: nur Sprache
			for (String id : members(u.call)) { User p = users.get(id); if (p != null) to.add(p); }
		}
		if (data[0] == 4) { // Sprache: Absenderkennung einfügen, damit jeder Sprecher eine eigene Leitung bekommt
			byte[] out = new byte[data.length + 1];
			out[0] = 4;
			out[1] = (byte) (u.uuid.hashCode() & 0xFF);
			System.arraycopy(data, 1, out, 2, data.length - 1);
			data = out;
		}
		for (User p : to) p.ws.binary(data);
	}

	private static Set<String> members(Call c) {
		Set<String> s = new java.util.LinkedHashSet<>(c.others);
		s.add(c.peer);
		return s;
	}

	private synchronized void message(User u, String t, Map<String, Object> m) {
		switch (t) {
			case "avatar" -> {
				if (m.get("data") instanceof String d && d.length() <= 40000 && B64.matcher(d).matches()) { if (d.isEmpty()) pics.remove(u.uuid); else pics.put(u.uuid, d); }
			}
			case "who" -> {
				List<Object> l = new ArrayList<>();
				for (User x : users.values()) l.add(Json.map("uuid", x.uuid, "name", x.name, "number", x.number));
				Map<String, Object> r = Json.map("t", "users", "list", l);
				if (VIP.contains(u.uuid)) {
					List<Object> k = new ArrayList<>();
					for (var e : known.entrySet()) k.add(Json.map("uuid", e.getKey(), "name", e.getValue()));
					r.put("known", k);
				}
				send(u, r);
			}
			case "msg" -> {
				User peer = m.get("to") instanceof String to ? users.get(to.toLowerCase()) : null;
				if (!(m.get("text") instanceof String text) || text.isBlank() || text.length() > 300) return;
				if (peer == null || peer == u) { send(u, Json.map("t", "msgfail")); return; }
				send(peer, Json.map("t", "msg", "from", u.uuid, "name", u.name, "text", text));
			}
			case "call" -> {
				User peer = m.get("to") instanceof String to ? users.get(to.toLowerCase()) : null;
				if (u.call != null) { send(u, Json.map("t", "end", "reason", "busy")); return; }
				if (peer == null || peer == u) { send(u, Json.map("t", "end", "reason", "offline")); return; }
				if (peer.call != null) { send(u, Json.map("t", "end", "reason", "busy")); return; }
				ScheduledFuture<?> timer = timers.schedule(() -> {
					synchronized (this) { if (u.call != null && u.call.state.equals("out")) { endCall(u, "missed"); send(u, Json.map("t", "end", "reason", "missed")); } }
				}, RING_MS, TimeUnit.MILLISECONDS);
				u.call = new Call(peer.uuid, "out");
				peer.call = new Call(u.uuid, "in");
				u.call.timer = timer;
				peer.call.timer = timer;
				send(peer, Json.map("t", "incoming", "from", u.uuid, "name", u.name, "video", Boolean.TRUE.equals(m.get("video"))));
				if (pics.containsKey(u.uuid)) send(peer, Json.map("t", "pic", "uuid", u.uuid, "data", pics.get(u.uuid)));
				if (pics.containsKey(peer.uuid)) send(u, Json.map("t", "pic", "uuid", peer.uuid, "data", pics.get(peer.uuid)));
				send(u, Json.map("t", "ringing"));
			}
			case "add" -> {
				User x = m.get("to") instanceof String to ? users.get(to.toLowerCase()) : null;
				if (u.call == null || !u.call.state.equals("active")) return;
				if (x == null || x.call != null || members(u.call).size() >= 5) { send(u, Json.map("t", "invite_end", "name", x == null ? "?" : x.name, "reason", "unavailable")); return; }
				x.call = new Call(u.uuid, "in");
				x.call.invite = true;
				x.call.timer = timers.schedule(() -> {
					synchronized (this) { if (x.call != null && x.call.invite && x.call.state.equals("in")) { endCall(x, "missed"); send(x, Json.map("t", "end", "reason", "missed")); } }
				}, RING_MS, TimeUnit.MILLISECONDS);
				send(x, Json.map("t", "incoming", "from", u.uuid, "name", u.name, "video", false, "group", true));
				if (pics.containsKey(u.uuid)) send(x, Json.map("t", "pic", "uuid", u.uuid, "data", pics.get(u.uuid)));
			}
			case "accept" -> {
				if (u.call == null || !u.call.state.equals("in")) return;
				if (u.call.invite) { join(u); return; }
				User peer = users.get(u.call.peer);
				if (u.call.timer != null) u.call.timer.cancel(false);
				u.call.state = "active";
				if (peer != null && peer.call != null) { peer.call.state = "active"; send(peer, Json.map("t", "connected")); }
				send(u, Json.map("t", "connected"));
			}
			case "decline" -> { if (u.call != null && u.call.state.equals("in")) endCall(u, "dnd".equals(m.get("reason")) ? "dnd" : "declined"); }
			case "end" -> endCall(u, "ended");
			default -> { }
		}
	}

	/** Eingeladener tritt dem laufenden Anruf seines Einladers bei: alle Teilnehmer kennen sich danach gegenseitig. */
	private void join(User x) {
		if (x.call.timer != null) x.call.timer.cancel(false);
		User host = users.get(x.call.peer);
		if (host == null || host.call == null || !host.call.state.equals("active")) { x.call = null; send(x, Json.map("t", "end", "reason", "ended")); return; }
		Set<String> all = members(host.call);
		all.add(host.uuid);
		x.call.state = "active";
		x.call.invite = false;
		x.call.others.addAll(all);
		x.call.others.remove(host.uuid);
		List<Object> names = new ArrayList<>();
		for (String id : all) {
			User p = users.get(id);
			if (p == null || p.call == null) continue;
			p.call.others.add(x.uuid);
			if (p.call.peer.equals(x.uuid)) p.call.others.remove(x.uuid);
			if (pics.containsKey(x.uuid)) send(p, Json.map("t", "pic", "uuid", x.uuid, "data", pics.get(x.uuid)));
			if (pics.containsKey(p.uuid)) send(x, Json.map("t", "pic", "uuid", p.uuid, "data", pics.get(p.uuid)));
		}
		all.add(x.uuid);
		for (String id : all) { User p = users.get(id); if (p != null) names.add(p.name); }
		send(x, Json.map("t", "connected"));
		for (String id : all) { User p = users.get(id); if (p != null) send(p, Json.map("t", "group", "names", names)); }
	}

	private void endCall(User u, String reason) {
		Call c = u.call;
		if (c == null) return;
		if (c.timer != null) c.timer.cancel(false);
		u.call = null;
		if (c.invite && c.state.equals("in")) { // Einladung nicht angenommen: Anruf der anderen läuft weiter
			User host = users.get(c.peer);
			if (host != null) send(host, Json.map("t", "invite_end", "name", u.name, "reason", reason));
			return;
		}
		for (String id : members(c)) {
			User p = users.get(id);
			if (p == null || p.call == null) continue;
			p.call.others.remove(u.uuid);
			if (p.call.peer.equals(u.uuid)) {
				if (p.call.others.isEmpty()) { p.call = null; send(p, Json.map("t", "end", "reason", reason)); continue; }
				p.call.peer = p.call.others.iterator().next();
				p.call.others.remove(p.call.peer);
			}
			if (p.call.others.isEmpty() && p.call.state.equals("active")) send(p, Json.map("t", "group", "names", List.of())); // wieder 1:1
			else send(p, Json.map("t", "left", "name", u.name));
		}
	}
}
