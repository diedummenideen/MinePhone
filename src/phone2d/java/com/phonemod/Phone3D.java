package com.phonemod;

import net.minecraft.client.gui.GuiGraphics;

/**
 * Für Minecraft-Versionen, deren GUI nur noch 2D-Matrizen kennt (und ohne Offscreen-Rendering): Das Handy wird mit einer
 * affinen Näherung gedreht (Yaw/Pitch = Stauchung + Scherung für Tiefeneindruck, Roll = echte Drehung).
 */
public final class Phone3D {
	private Phone3D() {}

	public static float fitScale(GuiGraphics g) { return (g.guiHeight() - 12f) / PhoneUi.H; }

	public static void draw(GuiGraphics g, float cx, float cy, float scale, float yaw, float pitch, float roll, float alpha) {
		double ry = Math.toRadians(yaw), rp = Math.toRadians(pitch);
		float sx = (float) Math.cos(ry), sy = (float) Math.cos(rp);
		float shy = (float) Math.sin(ry) * 0.22f, shx = (float) -Math.sin(rp) * 0.22f;
		Gfx.push(g);
		Gfx.translate(g, cx, cy);
		Gfx.rotate(g, roll);
		Gfx.affine(g, sx, shy, shx, sy);
		Gfx.translate(g, -PhoneUi.W * scale / 2f, -PhoneUi.H * scale / 2f);
		PhoneUi.render(g, 0, 0, scale, false);
		Gfx.pop(g);
	}
}
