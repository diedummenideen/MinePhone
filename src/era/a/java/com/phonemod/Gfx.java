package com.phonemod;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.File;
import java.util.UUID;

/** Alles, was sich zwischen Minecraft-Versionen ändert (Variante: 1.21 – 1.21.1). */
public final class Gfx {
	private Gfx() {}

	public static void push(GuiGraphics g) { g.pose().pushPose(); }
	public static void pop(GuiGraphics g) { g.pose().popPose(); }
	public static void translate(GuiGraphics g, float x, float y) { g.pose().translate(x, y, 0); }
	public static void scale(GuiGraphics g, float x, float y) { g.pose().scale(x, y, 1f); }
	public static void rotate(GuiGraphics g, float deg) { g.pose().mulPose(Axis.ZP.rotationDegrees(deg)); }
	/** Hebt alles danach über die Avatar-Ansichten (die bei z=50 rendern). */
	public static void front(GuiGraphics g) { g.pose().translate(0, 0, 300); }

	public static Tex tex(String path) { return new Tex(ResourceLocation.fromNamespaceAndPath("phone", path)); }

	/** Volle Textur (tw x th) auf x,y,w,h; tint = ARGB-Farbe. */
	public static void blit(GuiGraphics g, Tex t, int x, int y, int w, int h, int tw, int th, int tint) {
		g.setColor(((tint >> 16) & 255) / 255f, ((tint >> 8) & 255) / 255f, (tint & 255) / 255f, ((tint >>> 24) & 255) / 255f);
		g.blit((ResourceLocation) t.id(), x, y, w, h, 0, 0, tw, th, tw, th);
		g.setColor(1f, 1f, 1f, 1f);
	}

	/** Neue dynamische Textur aus ARGB-Pixeln, bilinear gefiltert. */
	public static Tex register(String path, int w, int h, int[] argb) {
		NativeImage ni = new NativeImage(w, h, false);
		for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
			int c = argb[y * w + x];
			ni.setPixelRGBA(x, y, (c & 0xFF00FF00) | ((c & 0xFF) << 16) | ((c >> 16) & 0xFF)); // ARGB -> ABGR
		}
		DynamicTexture t = new DynamicTexture(ni);
		t.setFilter(true, false);
		ResourceLocation rl = ResourceLocation.fromNamespaceAndPath("phone", path);
		Minecraft.getInstance().getTextureManager().register(rl, t);
		return new Tex(rl);
	}

	public static void face(GuiGraphics g, Avatar a, UUID id, int x, int y, int size) {
		PlayerSkin sk = a != null ? a.getSkin() : DefaultPlayerSkin.get(id);
		PlayerFaceRenderer.draw(g, sk, x, y, size);
	}

	public static void entity(GuiGraphics g, Avatar a, float cx, float cy, int sc) {
		InventoryScreen.renderEntityInInventory(g, cx, cy, sc, new Vector3f(0, a.getBbHeight() / 2f, 0), new Quaternionf().rotateZ((float) Math.PI), null, a);
	}

	public static void openUri(String u) { Util.getPlatform().openUri(u); }
	public static void openFile(File f) { Util.getPlatform().openFile(f); }

	/** Zeichnet eine rohe GL-Textur (z. B. MCEF-Browser) als Rechteck. */
	public static void glQuad(GuiGraphics g, int glTex, int x, int y, int w, int h) {
		RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
		RenderSystem.setShaderTexture(0, glTex);
		RenderSystem.enableBlend();
		var m = g.pose().last().pose();
		var b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
		b.addVertex(m, x, y + h, 0).setUv(0, 1).setColor(255, 255, 255, 255);
		b.addVertex(m, x + w, y + h, 0).setUv(1, 1).setColor(255, 255, 255, 255);
		b.addVertex(m, x + w, y, 0).setUv(1, 0).setColor(255, 255, 255, 255);
		b.addVertex(m, x, y, 0).setUv(0, 0).setColor(255, 255, 255, 255);
		BufferUploader.drawWithShader(b.buildOrThrow());
	}

	public static String profileId(com.mojang.authlib.GameProfile p) { return p.getId().toString(); }
	public static String profileName(com.mojang.authlib.GameProfile p) { return p.getName(); }
	/** Meldet den Spieler bei Mojang an, damit das Relay die UUID per hasJoined prüfen kann. */
	public static void joinServer(Minecraft mc, String nonce) throws Exception {
		net.minecraft.client.User u = mc.getUser();
		mc.getMinecraftSessionService().joinServer(u.getProfileId(), u.getAccessToken(), nonce);
	}
	public static void text(GuiGraphics g, net.minecraft.client.gui.Font f, String s, int x, int y, int color) { g.drawString(f, s, x, y, color); }
	public static void text(GuiGraphics g, net.minecraft.client.gui.Font f, net.minecraft.util.FormattedCharSequence s, int x, int y, int color) { g.drawString(f, s, x, y, color); }
	public static long dayTime(net.minecraft.world.level.Level l) { return l.getDayTime(); }
	/** Clip-Rechteck: ax = absolute Bildschirmkoordinaten (ältere Versionen), lx = lokale Koordinaten (neuere Versionen). */
	public static void scissor(GuiGraphics g, int ax1, int ay1, int ax2, int ay2, int lx, int ly, int lw, int lh) { g.enableScissor(ax1, ay1, ax2, ay2); }
	public static void release(Tex t) { Minecraft.getInstance().getTextureManager().release((ResourceLocation) t.id()); }
	/** Screenshot des aktuellen Spielbilds (Hauptframebuffer). */
	public static void capture(java.util.function.Consumer<Shot> cb) {
		NativeImage ni = net.minecraft.client.Screenshot.takeScreenshot(Minecraft.getInstance().getMainRenderTarget());
		NativeImage cp = new NativeImage(ni.getWidth(), ni.getHeight(), false);
		cp.copyFrom(ni);
		ni.close();
		cb.accept(new Shot(cp.getWidth(), cp.getHeight(), (x, y) -> { int c = cp.getPixelRGBA(x, y); return (c & 0xFF00FF00) | ((c & 0xFF) << 16) | ((c >> 16) & 0xFF); }, cp::close));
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
