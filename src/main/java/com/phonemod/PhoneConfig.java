package com.phonemod;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Persistente Handy-Einstellungen, Kontakte und Anrufliste (config/phone.json). */
public final class PhoneConfig {
	public record Contact(String name, String uuid) {}
	/** dir: in | out | missed */
	public record Recent(String name, String uuid, String dir, long time, int secs, boolean video) {}

	public static final String DEFAULT_RELAY = "ws://5.231.54.117:45590";
	public String relayUrl = DEFAULT_RELAY;
	public boolean autoConnect = true, dnd = false, ringtoneOn = true, muteProximity = true,
			videoDefault = true, hudOverlay = true, speaker = true;
	public int ringtone = 0, ringVolume = 70, micGain = 100, caseColor = 0, wallpaper = 0;
	/** Leer = eingebauter Hintergrund (wallpaper), sonst Dateiname in config/phone/wallpapers. */
	public String wallpaperFile = "";
	/** Angedocktes Handy: kleine Dauer-Anzeige am Bildschirmrand, Spiel läuft ungestört weiter. */
	public boolean docked = false;
	/** Position des angedockten Handys (Bruchteil der Bildschirmgröße), Größe in % der Fensterhöhe, Drehung in Grad, Deckkraft in %. */
	public float dockX = 0.12f, dockY = 0.82f;
	public int dockScale = 70, dockYaw = 20, dockPitch = 0, dockRoll = 4, dockOpacity = 100;
	public List<Contact> contacts = new ArrayList<>();
	public List<Recent> recents = new ArrayList<>();

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("phone.json");
	public static final PhoneConfig I = load();

	private static PhoneConfig load() {
		try {
			PhoneConfig c = GSON.fromJson(Files.readString(FILE), PhoneConfig.class);
			if (c != null) {
				if (c.relayUrl == null || c.relayUrl.isBlank() || c.relayUrl.equals("ws://localhost:8765")) c.relayUrl = DEFAULT_RELAY; // alter Standard
				return c;
			}
		} catch (Exception ignored) { /* first start or corrupt file: use defaults */ }
		return new PhoneConfig();
	}

	public static void save() {
		try { Files.writeString(FILE, GSON.toJson(I)); } catch (Exception e) { PhoneMod.LOG.warn("Cannot save phone.json", e); }
	}

	public Contact contact(String uuid) {
		for (Contact c : contacts) if (c.uuid().equals(uuid)) return c;
		return null;
	}

	public void addRecent(Recent r) {
		recents.add(0, r);
		if (recents.size() > 40) recents.remove(recents.size() - 1);
		save();
	}
}
