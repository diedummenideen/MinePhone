package com.phonemod;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;

/** Normales Vanilla-UI zum Platzieren des angedockten Handys: Ziehen = verschieben, Rechtsklick-Ziehen = drehen (3D). */
public class PhoneLayoutScreen extends Screen {
	public PhoneLayoutScreen() { super(Component.literal("Phone layout")); }

	@Override public boolean isPauseScreen() { return false; }

	@Override protected void init() {
		PhoneConfig c = PhoneConfig.I;
		int w = 82, gap = 4, x = (width - (5 * w + 4 * gap)) / 2, y = height - 52;
		addRenderableWidget(new Sl(x, y, w, "Size", 20, 100, c.dockScale, v -> c.dockScale = Math.round(v)));
		addRenderableWidget(new Sl(x + (w + gap), y, w, "Yaw", -80, 80, c.dockYaw, v -> c.dockYaw = Math.round(v)));
		addRenderableWidget(new Sl(x + 2 * (w + gap), y, w, "Pitch", -60, 60, c.dockPitch, v -> c.dockPitch = Math.round(v)));
		addRenderableWidget(new Sl(x + 3 * (w + gap), y, w, "Roll", -90, 90, c.dockRoll, v -> c.dockRoll = Math.round(v)));
		addRenderableWidget(new Sl(x + 4 * (w + gap), y, w, "Opacity", 20, 100, c.dockOpacity, v -> c.dockOpacity = Math.round(v)));
		addRenderableWidget(Button.builder(Component.literal("Reset"), b -> {
			PhoneConfig d = new PhoneConfig();
			c.dockX = d.dockX; c.dockY = d.dockY; c.dockScale = d.dockScale; c.dockYaw = d.dockYaw; c.dockPitch = d.dockPitch; c.dockRoll = d.dockRoll; c.dockOpacity = d.dockOpacity;
			rebuildWidgets();
		}).bounds(width / 2 - 104, height - 28, 100, 20).build());
		addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose()).bounds(width / 2 + 4, height - 28, 100, 20).build());
	}

	@Override public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float delta) { /* Welt bleibt sichtbar */ }

	@Override public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		super.extractRenderState(g, mx, my, delta);
		g.centeredText(font, "Drag: move   Right-drag: rotate   Middle-drag / Q,E: roll   Wheel: size", width / 2, height - 70, 0xFFFFFFFF);
	}

	@Override public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
		if (super.mouseDragged(e, dx, dy)) return true;
		int b = e.button();
		PhoneConfig c = PhoneConfig.I;
		if (b == InputConstants.MOUSE_BUTTON_LEFT) { c.dockX = clamp(c.dockX + (float) (dx / width), -0.3f, 1.3f); c.dockY = clamp(c.dockY + (float) (dy / height), -0.3f, 1.3f); }
		else if (b == InputConstants.MOUSE_BUTTON_RIGHT) { c.dockYaw = Math.round(clamp(c.dockYaw + (float) dx * 0.5f, -80, 80)); c.dockPitch = Math.round(clamp(c.dockPitch - (float) dy * 0.5f, -60, 60)); }
		else if (b == 2) c.dockRoll = Math.round(clamp(c.dockRoll + (float) dx * 0.5f, -90, 90));
		return true;
	}

	@Override public boolean mouseReleased(MouseButtonEvent e) { rebuildWidgets(); return super.mouseReleased(e); }

	@Override public boolean mouseScrolled(double x, double y, double h, double v) {
		PhoneConfig.I.dockScale = Math.round(clamp(PhoneConfig.I.dockScale + (float) v * 3, 20, 100));
		rebuildWidgets();
		return true;
	}

	@Override public boolean keyPressed(KeyEvent e) {
		int key = e.key();
		if (key == InputConstants.KEY_Q) { PhoneConfig.I.dockRoll = Math.round(clamp(PhoneConfig.I.dockRoll - 3, -90, 90)); rebuildWidgets(); return true; }
		if (key == InputConstants.KEY_E) { PhoneConfig.I.dockRoll = Math.round(clamp(PhoneConfig.I.dockRoll + 3, -90, 90)); rebuildWidgets(); return true; }
		return super.keyPressed(e);
	}

	@Override public void onClose() { PhoneConfig.save(); super.onClose(); }

	private static float clamp(float v, float lo, float hi) { return Math.max(lo, Math.min(hi, v)); }

	private static final class Sl extends AbstractSliderButton {
		private final String name;
		private final float min, max;
		private final Consumer<Float> set;

		Sl(int x, int y, int w, String name, float min, float max, float cur, Consumer<Float> set) {
			super(x, y, w, 20, Component.empty(), (cur - min) / (max - min));
			this.name = name; this.min = min; this.max = max; this.set = set;
			updateMessage();
		}

		@Override protected void updateMessage() { setMessage(Component.literal(name + ": " + Math.round(min + value * (max - min)))); }
		@Override protected void applyValue() { set.accept(min + (float) value * (max - min)); }
	}
}
