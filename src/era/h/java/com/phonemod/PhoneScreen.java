package com.phonemod;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Interaktives Handy-Fenster; die Welt läuft dahinter weiter. */
public class PhoneScreen extends Screen {
	public PhoneScreen() { super(Component.literal("Phone")); }

	@Override public boolean isPauseScreen() { return false; }

	@Override public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float delta) { /* Handy schwebt über der Welt */ }

	private long openedAt;

	@Override protected void init() { openedAt = System.currentTimeMillis(); }

	@Override public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		float s = Math.min(2f, (height - 16) / (float) PhoneUi.H);
		float rise = (1 - PhoneUi.ease((System.currentTimeMillis() - openedAt) / 320f)) * height * 0.5f; // Handy fährt von unten hoch
		PhoneUi.mouseX = mx; PhoneUi.mouseY = my;
		PhoneUi.render(g, (width - PhoneUi.W * s) / 2, (height - PhoneUi.H * s) / 2 + rise, s, true);
	}

	@Override public void onFilesDrop(java.util.List<java.nio.file.Path> paths) {
		if (PhoneUi.dropTarget.equals("profile") && !paths.isEmpty()) { ProfilePics.setOwn(paths.get(0)); PhoneUi.dropTarget = "wall"; return; }
		String n = Wallpapers.importFiles(paths);
		if (n == null) { CallManager.toast("PNG/JPG/GIF/BMP only"); return; }
		PhoneConfig.I.wallpaperFile = n;
		PhoneConfig.save();
		CallManager.toast("Wallpaper set");
	}

	@Override public boolean mouseClicked(MouseButtonEvent e, boolean dbl) { double x = e.x(), y = e.y(); int b = e.button(); if (PhoneUi.inWeb(x, y)) { WebView.mouse(PhoneUi.webX(x), PhoneUi.webY(y), b, true); return true; } PhoneUi.mouseDown = true; return b == InputConstants.MOUSE_BUTTON_LEFT && PhoneUi.click(x, y) || super.mouseClicked(e, dbl); }

	@Override public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) { PhoneUi.drag(e.x(), e.y()); return true; }

	@Override public boolean mouseReleased(MouseButtonEvent e) { double x = e.x(), y = e.y(); int b = e.button(); if (PhoneUi.inWeb(x, y)) WebView.mouse(PhoneUi.webX(x), PhoneUi.webY(y), b, false); PhoneUi.mouseDown = false; PhoneConfig.save(); return super.mouseReleased(e); }

	@Override public boolean mouseScrolled(double x, double y, double h, double v) {
		if (PhoneUi.inWeb(x, y)) { WebView.wheel(PhoneUi.webX(x), PhoneUi.webY(y), v * 3); return true; }
		PhoneUi.scroll(v);
		return true;
	}

	@Override public void mouseMoved(double x, double y) { if (PhoneUi.inWeb(x, y)) WebView.mouseMove(PhoneUi.webX(x), PhoneUi.webY(y)); }

	@Override public boolean keyReleased(KeyEvent e) { int key = e.key(), scan = e.keycode(), mods = e.modifiers();
		if (PhoneUi.page == PhoneUi.Page.WEB && WebView.ready() && !PhoneUi.editing && key != InputConstants.KEY_ESCAPE) { WebView.key(key, scan, mods, false); return true; }
		return super.keyReleased(e);
	}

	@Override public void removed() { if (!PhoneConfig.I.docked) WebView.close(); }

	@Override public boolean charTyped(CharacterEvent e) { return PhoneUi.charTyped((char) e.codepoint()) || super.charTyped(e); }

	@Override public boolean keyPressed(KeyEvent e) { int key = e.key(), scan = e.keycode(), mods = e.modifiers();
		if (PhoneUi.page == PhoneUi.Page.WEB && WebView.ready() && !PhoneUi.editing && key != InputConstants.KEY_ESCAPE) { WebView.key(key, scan, mods, true); return true; }
		if (key == InputConstants.KEY_BACKSPACE && PhoneUi.backspace()) return true;
		if ((key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) && PhoneUi.enter()) return true;
		if (key == InputConstants.KEY_ESCAPE && PhoneUi.editing) { PhoneUi.editing = false; return true; }
		boolean typing = PhoneUi.editing || (PhoneUi.page == PhoneUi.Page.PHONE && PhoneUi.keypad);
		if (!typing && PhoneMod.OPEN.matches(e)) { onClose(); return true; }
		if (!typing && PhoneMod.DOCK.matches(e)) { PhoneConfig.I.docked = true; PhoneConfig.save(); onClose(); return true; }
		if (!typing && PhoneMod.MUTE.matches(e)) { if (CallManager.phase == CallManager.Phase.ACTIVE) CallManager.muted = !CallManager.muted; return true; }
		if (!typing && PhoneMod.ANSWER.matches(e)) { CallManager.accept(); return true; }
		if (!typing && PhoneMod.DECLINE.matches(e)) { CallManager.hangup(); return true; }
		return super.keyPressed(e);
	}
}
