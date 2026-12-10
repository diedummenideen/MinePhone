package com.phonemod;

import com.cinemamod.mcef.MCEF;
import com.cinemamod.mcef.MCEFBrowser;
import net.minecraft.client.gui.GuiGraphics;
import org.cef.browser.CefBrowser;
import org.cef.browser.CefFrame;
import org.cef.handler.CefLifeSpanHandlerAdapter;
import org.cef.handler.CefRequestHandlerAdapter;
import org.cef.network.CefRequest;

import java.net.URI;

/** Chromium-Ansicht (MCEF) für YouTube/Twitch/TikTok. Navigation ist auf diese Seiten beschränkt. */
final class WebViewImpl {
	private static MCEFBrowser browser;
	private static int bw, bh;
	private static boolean handlers;

	private WebViewImpl() {}

	static boolean allowed(String url) {
		try {
			URI u = new URI(url);
			if (!("https".equals(u.getScheme()) || "http".equals(u.getScheme())) || u.getHost() == null) return false;
			return true; // only http(s): file:, javascript:, data:, chrome: etc. are blocked
		} catch (Exception ignored) { /* invalid url -> blocked */ }
		return false;
	}

	static boolean ready() { return MCEF.isInitialized(); }

	static void open(String url, int w, int h) {
		if (!MCEF.isInitialized() || !allowed(url)) return;
		if (!handlers) {
			handlers = true;
			var client = MCEF.getClient().getHandle();
			client.addRequestHandler(new CefRequestHandlerAdapter() {
				@Override public boolean onBeforeBrowse(CefBrowser b, CefFrame f, CefRequest r, boolean gesture, boolean redirect) { return !allowed(r.getURL()); }
			});
			client.addLifeSpanHandler(new CefLifeSpanHandlerAdapter() {
				@Override public boolean onBeforePopup(CefBrowser b, CefFrame f, String target, String name) {
					if (allowed(target)) b.loadURL(target); // Pop-ups im selben Fenster, nie neue Fenster
					return true;
				}
			});
		}
		if (browser == null) {
			browser = MCEF.createBrowser(url, false, w, h);
			bw = w; bh = h;
		} else if (w != bw || h != bh) { browser.resize(w, h); bw = w; bh = h; }
		browser.setFocus(true);
	}

	static void draw(GuiGraphics g, int x, int y, int w, int h) {
		if (browser == null) return;
		g.flush();
		Gfx.glQuad(g, browser.getRenderer().getTextureID(), x, y, w, h);
	}

	static void load(String url) { if (browser != null && allowed(url)) browser.loadURL(url); }
	static String url() { return browser == null ? "" : browser.getURL(); }
	/** Deletes all cookies (= signs out of every site). Cookies live only in this game folder (mcef-cache), never on a server. */
	static void clearCookies() { org.cef.network.CefCookieManager.getGlobalManager().deleteCookies("", ""); }

	static void close() { if (browser != null) { browser.close(); browser = null; } }
	static void back() { if (browser != null) browser.goBack(); }
	static void reload(String home) { if (browser != null) { if (home != null && allowed(home)) browser.loadURL(home); else browser.reload(); } }
	static void move(int x, int y) { if (browser != null) browser.sendMouseMove(x, y); }
	static void press(int x, int y, int button, boolean down) {
		if (browser == null) return;
		browser.setFocus(true);
		if (down) browser.sendMousePress(x, y, button); else browser.sendMouseRelease(x, y, button);
	}
	static void wheel(int x, int y, double d) { if (browser != null) browser.sendMouseWheel(x, y, d, 0); }
	static void key(int key, int scan, int mods, boolean down) { if (browser != null) { if (down) browser.sendKeyPress(key, scan, mods); else browser.sendKeyRelease(key, scan, mods); } }
	static void typed(char c, int mods) { if (browser != null) browser.sendKeyTyped(c, mods); }
}
