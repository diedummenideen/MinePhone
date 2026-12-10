package com.phonemod;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphics;

/** Optionale Brücke zum MCEF-Chromium. Alle MCEF-Klassen stecken in WebViewImpl und werden nur bei geladenem Mod angefasst. */
public final class WebView {
	/** Browser-Pixel pro Handy-Logikeinheit (schärfere Seiten). */
	public static final int PPU = 3;
	private static final boolean MOD = FabricLoader.getInstance().isModLoaded("mcef") && !isStub();

	private WebView() {}

	/** True in builds without a MCEF release for that Minecraft version (WebViewImpl is then an empty stub). */
	private static boolean isStub() {
		try { WebViewImpl.class.getDeclaredMethod("stub"); return true; } catch (NoSuchMethodException e) { return false; }
	}

	public static boolean installed() { return MOD; }
	public static boolean ready() { return MOD && WebViewImpl.ready(); }
	public static void open(String url, int w, int h) { if (MOD) WebViewImpl.open(url, w * PPU, h * PPU); }
	public static void draw(GuiGraphics g, int x, int y, int w, int h) { if (MOD) WebViewImpl.draw(g, x, y, w, h); }
	public static void load(String url) { if (MOD) WebViewImpl.load(url); }
	public static String url() { return MOD ? WebViewImpl.url() : ""; }
	public static void clearCookies() { if (MOD) WebViewImpl.clearCookies(); }
	public static void close() { if (MOD) WebViewImpl.close(); }
	public static void back() { if (MOD) WebViewImpl.back(); }
	public static void reload(String home) { if (MOD) WebViewImpl.reload(home); }
	public static void mouseMove(double x, double y) { if (MOD) WebViewImpl.move((int) (x * PPU), (int) (y * PPU)); }
	public static void mouse(double x, double y, int button, boolean down) { if (MOD) WebViewImpl.press((int) (x * PPU), (int) (y * PPU), button, down); }
	public static void wheel(double x, double y, double d) { if (MOD) WebViewImpl.wheel((int) (x * PPU), (int) (y * PPU), d); }
	public static void key(int key, int scan, int mods, boolean down) { if (MOD) WebViewImpl.key(key, scan, mods, down); }
	public static void typed(char c, int mods) { if (MOD) WebViewImpl.typed(c, mods); }
}
