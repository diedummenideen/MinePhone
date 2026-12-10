package com.phonemod;

import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.util.UUID;

/** Anruf-Zustandsautomat: Signalisierung über das Relay, Audio über Simple Voice Chat, Video als Avatar-Pose. */
public final class CallManager {
	public enum Phase { IDLE, OUTGOING, INCOMING, ACTIVE }
	/** Pose des Gegenübers (FaceTime-"Video"). */
	public record Remote(float rel, float pitch, float health, boolean sneak, String[] items, long at) {}

	public static final String[] RINGTONES = {"Bell", "Chime", "Harp", "Pling", "Bit"};
	private static final SoundEvent[] RING_SOUNDS = {SoundEvents.NOTE_BLOCK_BELL.value(), SoundEvents.NOTE_BLOCK_CHIME.value(),
			SoundEvents.NOTE_BLOCK_HARP.value(), SoundEvents.NOTE_BLOCK_PLING.value(), SoundEvents.NOTE_BLOCK_BIT.value()};
	private static final float[] ARP = {1.0f, 1.26f, 1.5f};

	public static Phase phase = Phase.IDLE;
	public static String peerUuid = "", peerName = "";
	public static boolean video, muted, camOn, flip, incoming;
	public static long connectedAt, endedUntil;
	public static String endText = "";
	public static volatile Remote remote;
	/** Namen aller Teilnehmer bei einem Gruppenanruf (leer = normaler Anruf). */
	public static volatile java.util.List<String> group = java.util.List.of();
	public static String toast = "";
	public static long toastUntil;
	private static int ticks;

	private CallManager() {}

	public static void toast(String s) { toast = s; toastUntil = System.currentTimeMillis() + 3000; }

	public static boolean inCall() { return phase != Phase.IDLE; }

	// ---- Aktionen des Spielers ----

	public static void call(String uuid, String name, boolean withVideo) {
		if (phase != Phase.IDLE) { toast("Already in a call"); return; }
		if (Relay.state != Relay.S.ONLINE) { toast("Relay not connected"); return; }
		JsonObject o = Relay.msg("call");
		o.addProperty("to", uuid);
		o.addProperty("video", withVideo);
		Relay.send(o);
		begin(Phase.OUTGOING, uuid, name, withVideo, false);
	}

	/** Weitere Person zum laufenden Anruf einladen (Gruppenanruf, nur Sprache). */
	public static void invite(String uuid) {
		if (phase != Phase.ACTIVE) return;
		JsonObject o = Relay.msg("add");
		o.addProperty("to", uuid);
		Relay.send(o);
		toast("Calling…");
	}

	public static void accept() {
		if (phase == Phase.INCOMING) Relay.send(Relay.msg("accept"));
	}

	/** Ablehnen (eingehend), Abbrechen (ausgehend) oder Auflegen (aktiv). */
	public static void hangup() {
		if (phase == Phase.IDLE) return;
		boolean ringingIn = phase == Phase.INCOMING;
		Relay.send(Relay.msg(ringingIn ? "decline" : "end"));
		finish(ringingIn ? "Declined" : "Call Ended");
	}

	// ---- Relay-Ereignisse (Hauptthread) ----

	static void onRelay(JsonObject m) {
		switch (m.get("t").getAsString()) {
			case "incoming" -> {
				String uuid = m.get("from").getAsString(), name = m.get("name").getAsString();
				boolean v = m.get("video").getAsBoolean();
				if (phase != Phase.IDLE || PhoneConfig.I.dnd) {
					JsonObject d = Relay.msg("decline");
					d.addProperty("reason", "dnd");
					Relay.send(d);
					if (phase == Phase.IDLE) PhoneConfig.I.addRecent(new PhoneConfig.Recent(name, uuid, "missed", System.currentTimeMillis(), 0, v));
					return;
				}
				begin(Phase.INCOMING, uuid, name, v, true);
				if (m.has("group")) toast("Group call");
			}
			case "group" -> {
				java.util.List<String> l = new java.util.ArrayList<>();
				for (var e : m.getAsJsonArray("names")) l.add(e.getAsString());
				group = l;
				if (!l.isEmpty()) { video = false; camOn = false; }
			}
			case "left" -> toast(m.get("name").getAsString() + " left");
			case "invite_end" -> toast(m.get("name").getAsString() + ": no answer");
			case "connected" -> {
				if (phase == Phase.IDLE) return;
				phase = Phase.ACTIVE;
				PhoneAudio.start();
				connectedAt = System.currentTimeMillis();
				camOn = video && PhoneConfig.I.videoDefault;
			}
			case "end" -> {
				if (phase == Phase.IDLE) return;
				String r = m.has("reason") ? m.get("reason").getAsString() : "";
				finish(switch (r) {
					case "offline" -> "Not available";
					case "busy" -> "Busy";
					case "dnd" -> "Do Not Disturb";
					case "declined" -> "Declined";
					case "missed" -> "No Answer";
					default -> "Call Ended";
				});
			}
			default -> { }
		}
	}

	static void onRelayLost() { if (phase != Phase.IDLE) finish("Connection Lost"); }

	/** Binärframes vom Gegenüber (Relay-Thread): 1 = Opus-Audio (veraltet), 2 = Pose, 3 = Video (JPEG), 4 = Sprache (µ-law). */
	static void onBinary(byte[] b) {
		if (b.length < 2 || phase != Phase.ACTIVE) return;
		if (b[0] == 4) {
			PhoneAudio.play(b);
		} else if (b[0] == 1) {
			byte[] opus = new byte[b.length - 1];
			System.arraycopy(b, 1, opus, 0, opus.length);
			VoiceLink v = VoiceLink.IMPL[0];
			if (v != null) v.play(opus);
		} else if (b[0] == 3) {
			VideoFeed.onFrame(b);
		} else if (b[0] == 2) {
			try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(b, 1, b.length - 1))) {
				float rel = in.readFloat(), pitch = in.readFloat(), health = in.readFloat();
				boolean sneak = (in.readByte() & 1) != 0;
				String[] items = new String[6];
				for (int i = 0; i < 6; i++) items[i] = in.readUTF();
				if (Float.isFinite(rel) && Float.isFinite(pitch) && Float.isFinite(health))
					remote = new Remote(rel, Mth.clamp(pitch, -90, 90), health, sneak, items, System.currentTimeMillis());
			} catch (Exception ignored) { /* malformed frame from peer: drop it */ }
		}
	}

	/** Mikrofon-Frame (Opus) von SVC; sendet an das Gegenüber, wenn wir im Gespräch und nicht stumm sind. */
	public static void sendAudio(byte[] opus) {
		byte[] b = new byte[opus.length + 1];
		b[0] = 1;
		System.arraycopy(opus, 0, b, 1, opus.length);
		Relay.sendBinary(b);
	}

	public static boolean sendingAudio() { return phase == Phase.ACTIVE && !muted; }

	// ---- intern ----

	private static void begin(Phase p, String uuid, String name, boolean v, boolean in) {
		phase = p; peerUuid = uuid; peerName = name; video = v; incoming = in;
		group = java.util.List.of(); muted = false; flip = false; camOn = false; remote = null; ticks = 0;
	}

	private static void finish(String text) {
		boolean was = phase == Phase.ACTIVE;
		String dir = !incoming ? "out" : was ? "in" : "missed";
		int secs = was ? (int) ((System.currentTimeMillis() - connectedAt) / 1000) : 0;
		PhoneConfig.I.addRecent(new PhoneConfig.Recent(peerName, peerUuid, dir, System.currentTimeMillis(), secs, video));
		phase = Phase.IDLE;
		endText = text;
		endedUntil = System.currentTimeMillis() + 2500;
		remote = null;
		PhoneAudio.stop();
		VideoFeed.reset();
		VoiceLink v = VoiceLink.IMPL[0];
		if (v != null) v.reset();
	}

	static void tick() {
		Minecraft mc = Minecraft.getInstance();
		ticks++;
		VideoFeed.tick(ticks);
		if (ticks % 100 == 0) Relay.refreshUsers();
		if (phase == Phase.INCOMING && PhoneConfig.I.ringtoneOn) {
			int t = ticks % 40;
			if (t % 4 == 0 && t / 4 < ARP.length)
				mc.getSoundManager().play(SimpleSoundInstance.forUI(RING_SOUNDS[Mth.clamp(PhoneConfig.I.ringtone, 0, 4)], ARP[t / 4], PhoneConfig.I.ringVolume / 100f));
		} else if (phase == Phase.OUTGOING && ticks % 60 == 0) {
			mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING.value(), 0.6f, 0.3f));
		} else if (phase == Phase.ACTIVE && camOn && ticks % 2 == 0 && mc.player != null) {
			Relay.sendBinary(poseFrame(mc.player));
		}
	}

	public static float relYaw(LocalPlayer p) { return Mth.wrapDegrees(p.getYHeadRot() - p.yBodyRot); }

	private static byte[] poseFrame(LocalPlayer p) {
		ByteArrayOutputStream bo = new ByteArrayOutputStream(128);
		try (DataOutputStream o = new DataOutputStream(bo)) {
			o.writeByte(2);
			o.writeFloat(relYaw(p));
			o.writeFloat(p.getXRot());
			o.writeFloat(p.getHealth());
			o.writeByte(p.isCrouching() ? 1 : 0);
			for (String s : Avatar.itemsOf(p)) o.writeUTF(s);
		} catch (Exception e) { throw new IllegalStateException(e); }
		return bo.toByteArray();
	}

	public static UUID peerId() { return UUID.fromString(peerUuid); }
}
