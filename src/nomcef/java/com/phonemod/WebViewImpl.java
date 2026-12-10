package com.phonemod;

import net.minecraft.client.gui.GuiGraphics;

/** Platzhalter für Versionen ohne MCEF: WebView.installed() ist dort immer false, diese Methoden werden nie aufgerufen. */
final class WebViewImpl {
	private WebViewImpl() {}
	static void stub() {}
	static boolean ready() { return false; }
	static void open(String url, int w, int h) {}
	static void draw(GuiGraphics g, int x, int y, int w, int h) {}
	static void load(String url) {}
	static String url() { return ""; }
	static void clearCookies() {}
	static void close() {}
	static void back() {}
	static void reload(String home) {}
	static void move(int x, int y) {}
	static void press(int x, int y, int button, boolean down) {}
	static void wheel(int x, int y, double d) {}
	static void key(int key, int scan, int mods, boolean down) {}
	static void typed(char c, int mods) {}
}
