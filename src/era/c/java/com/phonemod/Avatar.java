package com.phonemod;

import com.mojang.authlib.GameProfile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.SkullBlockEntity;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Nicht in die Welt eingefügte Spielerfigur, die in der FaceTime-Ansicht gerendert wird. */
public final class Avatar extends RemotePlayer {
	private static final Map<UUID, Avatar> CACHE = new HashMap<>();
	private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
			EquipmentSlot.FEET, EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND};

	private volatile PlayerSkin skin;

	private Avatar(ClientLevel level, GameProfile profile) {
		super(level, profile);
		this.skin = DefaultPlayerSkin.get(profile.getId());
	}

	@Override public PlayerSkin getSkin() { return skin; }

	/** Avatar für diese UUID; wird pro Welt neu erzeugt. Null, wenn gerade keine Welt geladen ist. */
	public static Avatar of(UUID id, String name) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return null;
		Avatar a = CACHE.get(id);
		if (a != null && a.level() == mc.level) return a;
		a = new Avatar(mc.level, new GameProfile(id, name));
		CACHE.put(id, a);
		Avatar fa = a;
		PlayerInfo info = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(id);
		if (info != null) a.skin = info.getSkin();
		else SkullBlockEntity.fetchGameProfile(id).thenAccept(o -> o.ifPresent(p ->
				mc.execute(() -> fa.skin = mc.getSkinManager().getInsecureSkin(p))));
		return a;
	}

	/** Frontale Kamera-Pose: Körper zur Kamera, Kopf um rel Grad gedreht. */
	public void pose(float rel, float pitch, boolean sneak, String[] items) {
		float head = 180f + Math.max(-60f, Math.min(60f, rel));
		yBodyRot = yBodyRotO = 180f;
		setYRot(head);
		yRotO = head;
		yHeadRot = yHeadRotO = head;
		setXRot(pitch);
		xRotO = pitch;
		setPose(sneak ? Pose.CROUCHING : Pose.STANDING);
		for (int i = 0; i < SLOTS.length; i++) setItemSlot(SLOTS[i], stack(items[i]));
	}

	private static ItemStack stack(String id) {
		ResourceLocation rl = id == null || id.isEmpty() ? null : ResourceLocation.tryParse(id);
		return rl == null ? ItemStack.EMPTY : BuiltInRegistries.ITEM.getValue(rl).getDefaultInstance();
	}

	public static String[] itemsOf(net.minecraft.world.entity.LivingEntity e) {
		String[] s = new String[SLOTS.length];
		for (int i = 0; i < s.length; i++) {
			ItemStack st = e.getItemBySlot(SLOTS[i]);
			s[i] = st.isEmpty() ? "" : BuiltInRegistries.ITEM.getKey(st.getItem()).toString();
		}
		return s;
	}
}
