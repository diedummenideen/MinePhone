package com.phonerelay;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/** Eine WebSocket-Verbindung (RFC 6455, Server-Seite) ohne Erweiterungen. */
final class Ws {
	static final int MAX = 262144;
	record Msg(boolean binary, byte[] data) {}

	private final Socket sock;
	private final DataInputStream in;
	private final OutputStream out;

	Ws(Socket sock, InputStream in, OutputStream out) {
		this.sock = sock;
		this.in = new DataInputStream(in);
		this.out = out;
	}

	synchronized void send(int op, byte[] p) throws IOException {
		ByteArrayOutputStream h = new ByteArrayOutputStream(10);
		h.write(0x80 | op);
		if (p.length < 126) h.write(p.length);
		else if (p.length < 65536) { h.write(126); h.write(p.length >> 8); h.write(p.length); }
		else { h.write(127); for (int i = 7; i >= 0; i--) h.write((int) ((long) p.length >> (8 * i))); }
		out.write(h.toByteArray());
		out.write(p);
		out.flush();
	}

	void text(String s) { try { send(1, s.getBytes(StandardCharsets.UTF_8)); } catch (IOException e) { close(); } }
	void binary(byte[] b) { try { send(2, b); } catch (IOException e) { close(); } }

	void close() {
		try { send(8, new byte[] {0x03, (byte) 0xE8}); } catch (IOException ignored) { /* already closed */ }
		try { sock.close(); } catch (IOException ignored) { /* already closed */ }
	}

	/** Nächste vollständige Nachricht; null bei Close/Fehler. Pings werden beantwortet. */
	Msg read() throws IOException {
		ByteArrayOutputStream acc = null;
		boolean bin = false;
		while (true) {
			int b0 = in.read(), b1 = in.read();
			if (b1 < 0) return null;
			boolean fin = (b0 & 0x80) != 0;
			int op = b0 & 15;
			if ((b1 & 0x80) == 0) return null; // Clients müssen maskieren
			long len = b1 & 0x7f;
			if (len == 126) len = in.readUnsignedShort();
			else if (len == 127) len = in.readLong();
			if (len < 0 || len > MAX) return null;
			byte[] mask = new byte[4];
			in.readFully(mask);
			byte[] d = new byte[(int) len];
			in.readFully(d);
			for (int i = 0; i < d.length; i++) d[i] ^= mask[i & 3];
			if (op == 8) return null;
			if (op == 9) { send(10, d); continue; }
			if (op == 10) continue;
			if (op == 1 || op == 2) { acc = new ByteArrayOutputStream(); bin = op == 2; }
			else if (op != 0 || acc == null) return null;
			acc.write(d);
			if (acc.size() > MAX) return null;
			if (fin) return new Msg(bin, acc.toByteArray());
		}
	}
}
