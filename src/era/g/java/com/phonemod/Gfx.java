package com.phonemod;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.util.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.resources.Identifier;

import java.io.File;
import java.util.UUID;

/** Alles, was sich zwischen Minecraft-Versionen ändert (Variante: 1.21 – 1.21.1). */
public final class Gfx {
	private Gfx() {}

	public static void push(GuiGraphicsExtractor g) { g.pose().pushMatrix(); }
	public static void pop(GuiGraphicsExtractor g) { g.pose().popMatrix(); }
	public static void translate(GuiGraphicsExtractor g, float x, float y) { g.pose().translate(x, y); }
	public static void scale(GuiGraphicsExtractor g, float x, float y) { g.pose().scale(x, y); }
	/** Allgemeine 2D-Matrix (Spalten a,b | c,d) auf das aktuelle Koordinatensystem. */
	public static void affine(GuiGraphicsExtractor g, float a, float b, float c, float d) { g.pose().mul(new org.joml.Matrix3x2f(a, b, c, d, 0, 0)); }
	public static void rotate(GuiGraphicsExtractor g, float deg) { g.pose().rotate((float) Math.toRadians(deg)); }
	/** Hebt alles danach über die Avatar-Ansichten (die bei z=50 rendern). */
	public static void front(GuiGraphicsExtractor g) { /* 2D-Stack: Reihenfolge = Zeichenreihenfolge */ }

	public static Tex tex(String path) { return new Tex(Identifier.fromNamespaceAndPath("phone", path)); }

	/** Volle Textur (tw x th) auf x,y,w,h; tint = ARGB-Farbe. */
	public static void blit(GuiGraphicsExtractor g, Tex t, int x, int y, int w, int h, int tw, int th, int tint) {
		g.blit(RenderPipelines.GUI_TEXTURED, (Identifier) t.id(), x, y, 0f, 0f, w, h, tw, th, tw, th, tint);
	}

	/** Neue dynamische Textur aus ARGB-Pixeln, bilinear gefiltert. */
	public static Tex register(String path, int w, int h, int[] argb) {
		NativeImage ni = new NativeImage(w, h, false);
		for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
			ni.setPixel(x, y, argb[y * w + x]);
		}
		DynamicTexture t = new DynamicTexture(() -> path, ni);
		Identifier rl = Identifier.fromNamespaceAndPath("phone", path);
		Minecraft.getInstance().getTextureManager().register(rl, t);
		return new Tex(rl);
	}

	public static void face(GuiGraphicsExtractor g, Avatar a, UUID id, int x, int y, int size) {
		PlayerSkin sk = a != null ? a.getSkin() : DefaultPlayerSkin.get(id);
		PlayerFaceExtractor.extractRenderState(g, sk, x, y, size);
	}

	public static void entity(GuiGraphicsExtractor g, Avatar a, float cx, float cy, int sc) {
		// FollowsMouse überschreibt die Körperdrehung aus der Mausposition: daraus wird die gewünschte Kopfdrehung/-neigung codiert.
		float rel = Math.max(-60f, Math.min(60f, a.getYRot() - 180f)), pit = a.getXRot();
		float mx = (float) (cx - 40 * Math.tan(rel / 40.0)), my = (float) (cy - sc - 40 * Math.tan(-pit / 20.0));
		InventoryScreen.extractEntityInInventoryFollowsMouse(g, (int) (cx - sc), (int) (cy - 2 * sc), (int) (cx + sc), (int) cy, sc, 0.0625f, mx, my, a);
	}

	public static void openUri(String u) { Util.getPlatform().openUri(u); }
	public static void openFile(File f) { Util.getPlatform().openFile(f); }

	public static String profileId(com.mojang.authlib.GameProfile p) { return p.id().toString(); }
	public static String profileName(com.mojang.authlib.GameProfile p) { return p.name(); }
	/** Meldet den Spieler bei Mojang an, damit das Relay die UUID per hasJoined prüfen kann. */
	public static void joinServer(Minecraft mc, String nonce) throws Exception {
		net.minecraft.client.User u = mc.getUser();
		mc.services().sessionService().joinServer(u.getProfileId(), u.getAccessToken(), nonce);
	}
	public static void text(GuiGraphicsExtractor g, net.minecraft.client.gui.Font f, String s, int x, int y, int color) { g.text(f, s, x, y, color); }
	public static void text(GuiGraphicsExtractor g, net.minecraft.client.gui.Font f, net.minecraft.util.FormattedCharSequence s, int x, int y, int color) { g.text(f, s, x, y, color); }
	public static long dayTime(net.minecraft.world.level.Level l) { return l.getOverworldClockTime(); }
	/** Clip-Rechteck: ax = absolute Bildschirmkoordinaten (ältere Versionen), lx = lokale Koordinaten (neuere Versionen). */
	public static void scissor(GuiGraphicsExtractor g, int ax1, int ay1, int ax2, int ay2, int lx, int ly, int lw, int lh) { g.enableScissor(lx, ly, lx + lw, ly + lh); /* ab 1.21.6 transformiert Minecraft das Rechteck selbst mit der aktuellen Matrix */ }
	public static void release(Tex t) { Minecraft.getInstance().getTextureManager().release((Identifier) t.id()); }
	public static void capture(java.util.function.Consumer<Shot> cb) {
		net.minecraft.client.Screenshot.takeScreenshot(Minecraft.getInstance().getMainRenderTarget(), ni -> {
			NativeImage cp = new NativeImage(ni.getWidth(), ni.getHeight(), false);
			cp.copyFrom(ni);
			ni.close();
			cb.accept(new Shot(cp.getWidth(), cp.getHeight(), cp::getPixel, cp::close));
		});
	}

	public static net.minecraft.client.gui.screens.Screen screen() { return Minecraft.getInstance().screen; }
	public static void show(net.minecraft.client.gui.screens.Screen s) { Minecraft.getInstance().setScreen(s); }
	public static boolean hudHidden() { return Minecraft.getInstance().options.hideGui; }
	/** Systemdialog zur Bildauswahl (asynchron, Callback im Hauptthread). */
	public static void pickImage(java.util.function.Consumer<java.nio.file.Path> cb) {
		java.util.concurrent.CompletableFuture.supplyAsync(() -> {
			try (org.lwjgl.system.MemoryStack st = org.lwjgl.system.MemoryStack.stackPush()) {
				org.lwjgl.PointerBuffer f = st.mallocPointer(4);
				f.put(st.UTF8("*.png")).put(st.UTF8("*.jpg")).put(st.UTF8("*.jpeg")).put(st.UTF8("*.gif")).flip();
				return org.lwjgl.util.tinyfd.TinyFileDialogs.tinyfd_openFileDialog("Choose image", "", f, "Images", false);
			} catch (Throwable e) { return null; }
		}).thenAccept(r -> { if (r != null) Minecraft.getInstance().execute(() -> cb.accept(java.nio.file.Path.of(r))); });
	}
}
