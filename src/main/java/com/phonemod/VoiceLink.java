package com.phonemod;

/** Brücke zu Simple Voice Chat, ohne dass CallManager dessen Klassen laden muss (SVC ist optional). */
public interface VoiceLink {
	VoiceLink[] IMPL = new VoiceLink[1];

	/** Opus-Frame des Gegenübers abspielen. */
	void play(byte[] opus);
	/** Anruf-Audiokanal verwerfen. */
	void reset();

	static boolean available() { return IMPL[0] != null; }
}
