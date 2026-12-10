package com.phonemod;

import de.maxhenkel.voicechat.api.VoicechatApi;
import de.maxhenkel.voicechat.api.VoicechatClientApi;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.audiochannel.ClientStaticAudioChannel;
import de.maxhenkel.voicechat.api.events.ClientSoundEvent;
import de.maxhenkel.voicechat.api.events.ClientVoicechatInitializationEvent;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.opus.OpusDecoder;
import de.maxhenkel.voicechat.api.opus.OpusEncoder;

import java.util.UUID;

/** Simple-Voice-Chat-Plugin: holt das Mikrofon in den Anruf und spielt die Stimme des Gegenübers ab. */
public class VoicePlugin implements VoicechatPlugin, VoiceLink {
	private static final int FRAME = 960; // 20 ms @ 48 kHz, wie SVC intern

	private VoicechatClientApi api;
	private OpusEncoder encoder;
	private OpusDecoder decoder;
	private ClientStaticAudioChannel channel;

	@Override public String getPluginId() { return "phone"; }

	@Override public void registerEvents(EventRegistration reg) {
		reg.registerEvent(ClientVoicechatInitializationEvent.class, e -> { api = e.getVoicechat(); VoiceLink.IMPL[0] = this; });
		reg.registerEvent(ClientSoundEvent.class, this::onMic);
	}

	private void onMic(ClientSoundEvent e) {
		if (!CallManager.sendingAudio()) return;
		short[] raw = e.getRawAudio();
		if (raw.length != FRAME) return;
		if (encoder == null || encoder.isClosed()) encoder = api.createEncoder();
		short[] pcm = gain(raw, PhoneConfig.I.micGain / 100f);
		CallManager.sendAudio(encoder.encode(pcm));
		if (PhoneConfig.I.muteProximity) e.setRawAudio(new short[FRAME]); // Telefonat soll nicht im Server-Voicechat landen
	}

	@Override public synchronized void play(byte[] opus) {
		if (api == null) return;
		if (channel == null) channel = api.createStaticAudioChannel(UUID.randomUUID());
		if (decoder == null || decoder.isClosed()) decoder = api.createDecoder();
		if (channel == null) return;
		channel.play(gain(decoder.decode(opus), PhoneConfig.I.speaker ? 1.4f : 0.8f));
	}

	@Override public synchronized void reset() {
		channel = null;
		if (decoder != null) decoder.close();
		if (encoder != null) encoder.close();
		decoder = null;
		encoder = null;
	}

	private static short[] gain(short[] in, float g) {
		short[] out = new short[in.length];
		for (int i = 0; i < in.length; i++) out[i] = (short) Math.max(-32768, Math.min(32767, Math.round(in[i] * g)));
		return out;
	}
}
