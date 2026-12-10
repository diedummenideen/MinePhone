package com.phonemod;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class PhoneMod implements ClientModInitializer {
	public static final Logger LOG = LoggerFactory.getLogger("phone");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("phone", "main"));
	public static final KeyMapping OPEN = key("open", GLFW.GLFW_KEY_P);
	public static final KeyMapping ANSWER = key("answer", GLFW.GLFW_KEY_K);
	public static final KeyMapping DECLINE = key("decline", GLFW.GLFW_KEY_J);
	public static final KeyMapping DOCK = key("dock", GLFW.GLFW_KEY_O);
	public static final KeyMapping MUTE = key("mute", GLFW.GLFW_KEY_M);

	private static KeyMapping key(String id, int code) {
		return KeyBindingHelper.registerKeyBinding(new KeyMapping("key.phone." + id, InputConstants.Type.KEYSYM, code, CATEGORY));
	}

	@Override public void onInitializeClient() {
		ClientLifecycleEvents.CLIENT_STARTED.register(mc -> ProfilePics.loadOwn());
		// Relay bleibt über Serverwechsel verbunden, damit Anrufe "serverübergreifend" funktionieren
		ClientPlayConnectionEvents.JOIN.register((h, s, mc) -> { if (PhoneConfig.I.autoConnect) Relay.start(); });
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			CallManager.tick();
			while (ANSWER.consumeClick()) CallManager.accept();
			while (DECLINE.consumeClick()) CallManager.hangup();
			while (MUTE.consumeClick()) if (CallManager.phase == CallManager.Phase.ACTIVE) CallManager.muted = !CallManager.muted;
			while (DOCK.consumeClick()) if (mc.screen == null) { PhoneConfig.I.docked = !PhoneConfig.I.docked; PhoneConfig.save(); }
			while (OPEN.consumeClick()) if (mc.screen == null && mc.level != null) mc.setScreen(new PhoneScreen());
		});
		HudRenderCallback.EVENT.register((g, delta) -> PhoneUi.renderHud(g));
	}
}
