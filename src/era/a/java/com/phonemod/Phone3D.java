package com.phonemod;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Zeichnet das Handy erst flach in einen Offscreen-Framebuffer und legt dieses Bild dann als Textur-Raster mit echter
 * 3D-Drehung (Yaw/Pitch/Roll + Perspektive) auf den Bildschirm. Das vermeidet Z-Fighting und Streifen, die entstehen,
 * wenn man die einzelnen Flächen direkt gedreht zeichnet, und erlaubt Transparenz für das ganze Handy.
 */
public final class Phone3D {
	private static TextureTarget rt;
	private static final int GRID = 16;

	private Phone3D() {}

	/** Skalierung, bei der das Handy genau die Fensterhöhe füllt (Basis für den Größen-Regler). */
	public static float fitScale(GuiGraphics g) { return (g.guiHeight() - 12f) / PhoneUi.H; }

	/** cx/cy: Mittelpunkt auf dem Bildschirm in GUI-Einheiten; scale: Handy-Skalierung; Winkel in Grad; alpha 0..1. */
	public static void draw(GuiGraphics g, float cx, float cy, float scale, float yaw, float pitch, float roll, float alpha) {
		Minecraft mc = Minecraft.getInstance();
		int pw = mc.getWindow().getWidth(), ph = mc.getWindow().getHeight();
		if (rt == null) { rt = new TextureTarget(pw, ph, true, Minecraft.ON_OSX); rt.setFilterMode(9729); }
		else if (rt.width != pw || rt.height != ph) rt.resize(pw, ph, Minecraft.ON_OSX);

		int gw = g.guiWidth(), gh = g.guiHeight();
		float fx = (gw - PhoneUi.W * scale) / 2f, fy = (gh - PhoneUi.H * scale) / 2f; // flache Position im Offscreen-Bild

		g.flush();
		rt.setClearColor(0f, 0f, 0f, 0f);
		rt.clear(Minecraft.ON_OSX);
		rt.bindWrite(true);
		PhoneUi.render(g, fx, fy, scale, false);
		g.flush();
		mc.getMainRenderTarget().bindWrite(true);

		float bez = 6 * scale, x0 = fx - bez, y0 = fy - bez, w = PhoneUi.W * scale + 2 * bez, h = PhoneUi.H * scale + 2 * bez;
		float mx = fx + PhoneUi.W * scale / 2f, my = fy + PhoneUi.H * scale / 2f;
		Quaternionf q = new Quaternionf().rotationYXZ((float) Math.toRadians(yaw), (float) Math.toRadians(pitch), (float) Math.toRadians(roll));
		float dist = Math.max(gw, gh) * 1.4f + 300f; // Kameraabstand für die Perspektive
		int c = Math.max(0, Math.min(255, (int) (alpha * 255)));

		RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
		RenderSystem.setShaderTexture(0, rt.getColorTextureId());
		RenderSystem.enableBlend();
		RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
				GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA); // Textur ist vormultipliziert
		RenderSystem.disableDepthTest();
		var b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
		var org = g.pose().last().pose();
		Vector3f v = new Vector3f();
		for (int i = 0; i < GRID; i++) for (int j = 0; j < GRID; j++) {
			int[][] corner = {{i, j + 1}, {i + 1, j + 1}, {i + 1, j}, {i, j}};
			for (int[] k : corner) {
				float px = x0 + w * k[0] / GRID, py = y0 + h * k[1] / GRID;
				v.set(px - mx, py - my, 0).rotate(q);
				float f = dist / Math.max(50f, dist - v.z);
				b.addVertex(org, cx + v.x * f, cy + v.y * f, 0).setUv(px / gw, 1f - py / gh).setColor(c, c, c, c);
			}
		}
		BufferUploader.drawWithShader(b.buildOrThrow());
		RenderSystem.defaultBlendFunc();
		RenderSystem.enableDepthTest();
	}
}
