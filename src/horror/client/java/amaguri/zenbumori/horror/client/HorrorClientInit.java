package amaguri.zenbumori.horror.client;

import amaguri.zenbumori.ActorEntity;
import amaguri.zenbumori.Actors;
import amaguri.zenbumori.client.ClientEffects;
import amaguri.zenbumori.client.ClientState;
import amaguri.zenbumori.client.Draw;
import amaguri.zenbumori.client.Sfx;
import amaguri.zenbumori.client.SkinPortrait;
import amaguri.zenbumori.horror.Sight;
import java.time.LocalTime;
import java.util.Random;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;

/**
 * 担当: horror（クライアント）。入口（シグネチャは変えない）。
 * 章が HORROR の間だけ：ビデオテープ風フィルター（周辺減光・走査線・ノイズ・横走りの帯・● REC と時刻）、
 * バニラ HUD はホットバーだけ、心音（霊が近いほど速い）、ジャンプスケア、暗転。
 */
public final class HorrorClientInit {
	private static long scareStart = -1;
	private static long blackStart = -1;
	private static long blackMs = 2500;
	/** 霊までの距離（ブロック。無ければ -1）と、追われているか。 */
	private static double ghostDist = -1;
	private static boolean chased = false;
	private static long clientTick = 0;
	private static long nextBeat = 0;
	private static long secondBeat = -1;

	private HorrorClientInit() {}

	private static boolean horror() {
		return "HORROR".equals(ClientState.chapter);
	}

	public static void init() {
		ClientEffects.register("horror.jumpscare", a -> {
			scareStart = System.currentTimeMillis();
			playSound("entity.ghast.scream", 0.7f, 1.0f);
			playSound("entity.enderman.scream", 0.5f, 1.0f);
		});
		ClientEffects.register("horror.blackout", a -> {
			try {
				blackMs = Math.max(500, Long.parseLong(a.trim()) * 50L);
			} catch (NumberFormatException e) {
				blackMs = 2500;
			}
			blackStart = System.currentTimeMillis();
		});
		ClientEffects.register("horror.ghost", a -> {
			String[] t = a.split(";");
			try {
				ghostDist = Long.parseLong(t[0].trim()) / 10.0;
				chased = t.length > 1 && t[1].trim().equals("1");
			} catch (NumberFormatException e) {
				ghostDist = -1;
				chased = false;
			}
		});

		// バニラの HUD はホットバー（と照準）だけ残す
		Identifier[] hide = {VanillaHudElements.HEALTH_BAR, VanillaHudElements.ARMOR_BAR, VanillaHudElements.FOOD_BAR, VanillaHudElements.AIR_BAR,
			VanillaHudElements.MOUNT_HEALTH, VanillaHudElements.INFO_BAR, VanillaHudElements.EXPERIENCE_LEVEL, VanillaHudElements.MOB_EFFECTS,
			VanillaHudElements.HELD_ITEM_TOOLTIP};
		for (Identifier id : hide) {
			HudElementRegistry.replaceElement(id, prev -> (HudElement) (g, delta) -> {
				if (!horror()) prev.extractRenderState(g, delta);
			});
		}
		HudElementRegistry.attachElementAfter(VanillaHudElements.MISC_OVERLAYS, Identifier.fromNamespaceAndPath("zenbumori", "horror_filter"), (g, delta) -> {
			if (horror()) drawFilter(g, Minecraft.getInstance().font);
		});
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("zenbumori", "horror_scare"), (g, delta) -> {
			if (horror()) drawScare(g);
			else if (scareActor != null) removeScareActor();
		});
		ClientTickEvents.END_CLIENT_TICK.register(mc -> tick());
	}

	private static void playSound(String id, float pitch, float vol) {
		SoundEvent ev = BuiltInRegistries.SOUND_EVENT.getValue(Identifier.parse(id));
		Sfx.play(ev, pitch, vol);
	}

	// ---------------------------------------------------------------- 心音

	private static void tick() {
		clientTick++;
		if (!horror() || Minecraft.getInstance().player == null) {
			ghostDist = -1;
			return;
		}
		if (secondBeat >= 0 && clientTick >= secondBeat) {
			secondBeat = -1;
			playSound("block.note_block.basedrum", 0.42f, beatVolume());
		}
		if (ghostDist < 0 || ghostDist > 30) return;
		if (clientTick >= nextBeat) {
			int iv = Sight.beatInterval(ghostDist);
			nextBeat = clientTick + iv;
			playSound("block.note_block.basedrum", 0.5f, beatVolume());
			secondBeat = clientTick + Math.max(3, iv / 4);
		}
	}

	private static float beatVolume() {
		return (float) Mth.clamp(1.2 - ghostDist / 30.0, 0.3, 1.2);
	}

	// ---------------------------------------------------------------- フィルター

	private static void drawFilter(GuiGraphicsExtractor g, Font font) {
		int w = g.guiWidth(), h = g.guiHeight();
		long ms = System.currentTimeMillis();

		// 全体を暗く（緑がかった古いテープの色）
		g.fill(0, 0, w, h, 0x66040A08);
		// 追われているときは赤く脈打つ
		if (chased || (ghostDist >= 0 && ghostDist < 6)) {
			double pulse = 0.5 + 0.5 * Math.sin(ms / 140.0);
			int a = (int) (0x18 + 0x28 * pulse);
			g.fill(0, 0, w, h, (a << 24) | 0xB00000);
		}
		// 周辺減光
		int bh = (int) (h * 0.34);
		g.fillGradient(0, 0, w, bh, 0xD0000000, 0x00000000);
		g.fillGradient(0, h - bh, w, h, 0x00000000, 0xD0000000);
		int steps = 18;
		double sw = w * 0.24 / steps;
		for (int k = 0; k < steps; k++) {
			double f = 1.0 - k / (double) steps;
			int a = (int) (0xB8 * f * f);
			int x1 = (int) (k * sw), x2 = (int) ((k + 1) * sw);
			g.fill(x1, 0, x2, h, a << 24);
			g.fill(w - x2, 0, w - x1, h, a << 24);
		}
		// 走査線
		for (int y = 0; y < h; y += 3) g.fill(0, y, w, y + 1, 0x26000000);
		// ざらざらのノイズ
		Random r = new Random(ms / 55);
		for (int i = 0; i < 240; i++) {
			int x = r.nextInt(w), y = r.nextInt(h), s = 1 + r.nextInt(2);
			int a = 0x14 + r.nextInt(0x3C);
			int gray = 0x90 + r.nextInt(0x70);
			g.fill(x, y, x + s + r.nextInt(3), y + s, (a << 24) | (gray << 16) | (gray << 8) | gray);
		}
		// ときどき横に走るノイズの帯
		long cyc = ms % 5300;
		if (cyc < 520) {
			int y = (int) (h * (cyc / 520.0));
			int bandH = 8 + (int) (ms / 40 % 9);
			g.fill(0, y, w, y + bandH, 0x2EFFFFFF);
			Random rb = new Random(ms / 50);
			for (int i = 0; i < 14; i++) {
				int x = rb.nextInt(w), len = 8 + rb.nextInt(w / 4);
				g.fill(x, y + rb.nextInt(bandH), Math.min(w, x + len), y + 1 + rb.nextInt(bandH), 0x70E8F0F0);
			}
		}
		long cyc2 = (ms + 2100) % 11300;
		if (cyc2 < 240) {
			int y = (int) (h * (1.0 - cyc2 / 240.0));
			g.fill(0, y, w, y + 14, 0x24FFFFFF);
			g.fill(0, y + 14, w, y + 16, 0x50000000);
		}
		// まれに画面が白くちらつく
		if ((ms / 90) % 29 == 0) g.fill(0, 0, w, h, 0x14FFFFFF);

		// ● REC と時刻
		LocalTime t = LocalTime.now();
		String clock = String.format("%02d:%02d:%02d", t.getHour(), t.getMinute(), t.getSecond());
		boolean blink = (ms / 600) % 2 == 0;
		String rec = "● REC";
		int rw = (int) (font.width(rec) * 1.5f);
		Draw.text(g, font, rec, w - rw - 8, 7, blink ? 0xFFFF2A2A : 0xFF6A1010, 1.5f);
		Draw.text(g, font, clock, w - font.width(clock) * 1.2f - 8, 22, 0xFFE8EEE8, 1.2f);
		Draw.text(g, font, "SP", w - font.width("SP") * 1.0f - 8, 34, 0xCCE8EEE8, 1.0f);
	}


	// ---------------------------------------------------------------- 3D のジャンプスケア（クライアント専用の実体）

	private static ActorEntity scareActor = null;

	private static void updateScareActor(long age) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null) return;
		if (scareActor == null) {
			ActorEntity a = Actors.ACTOR.create(mc.level, EntitySpawnReason.COMMAND);
			if (a == null) return;
			a.setId(-900000 - (int) (System.nanoTime() & 0xFFFF));
			a.setSkin("heroine_ghost");
			a.setActorPose(ActorEntity.POSE_ARMS_UP);
			a.setNoGravity(true);
			a.setSilent(true);
			mc.level.addEntity(a);
			scareActor = a;
		}
		var p = mc.player;
		double t = Math.min(1.0, age / 600.0);
		double dist = 2.5 - 2.1 * t * t; // 0.6 秒で目の前（0.4）まで突進
		double yaw = Math.toRadians(p.getYRot());
		double dx = -Math.sin(yaw), dz = Math.cos(yaw);
		var eye = p.getEyePosition();
		double sh = age > 600 ? 0.03 : 0.0;
		Random r = new Random(age / 25);
		float face = p.getYRot() + 180f + (float) Math.sin(age / 35.0) * 22f;
		scareActor.snapTo(eye.x + dx * dist + (r.nextDouble() - 0.5) * sh, eye.y - 1.62 + Math.sin(age / 50.0) * 0.05, eye.z + dz * dist + (r.nextDouble() - 0.5) * sh, face, 0f);
		scareActor.setYHeadRot(face + (float) Math.sin(age / 28.0) * 25f);
		scareActor.setYBodyRot(face);
		// 視点を揺らす
		p.setYRot(p.getYRot() + (float) (r.nextDouble() - 0.5) * 2.4f);
		p.setXRot(p.getXRot() + (float) (r.nextDouble() - 0.5) * 1.6f);
	}

	private static void removeScareActor() {
		if (scareActor != null) {
			Minecraft mc = Minecraft.getInstance();
			if (mc.level != null) mc.level.removeEntity(scareActor.getId(), Entity.RemovalReason.DISCARDED);
			scareActor = null;
		}
	}

	// ---------------------------------------------------------------- ジャンプスケア・暗転

	private static void drawScare(GuiGraphicsExtractor g) {
		int w = g.guiWidth(), h = g.guiHeight();
		long now = System.currentTimeMillis();
		if (scareStart >= 0) {
			long age = now - scareStart;
			if (age > 1200) {
				scareStart = -1;
				removeScareActor();
			} else {
				updateScareActor(age);
				Random rr = new Random(age / 30);
				double e = Math.min(1.0, age / 1200.0);
				int ra = (int) (0x30 + 0x30 * Math.abs(Math.sin(age / 60.0)));
				g.fill(0, 0, w, h, (ra << 24) | 0xC00000);
				for (int i = 0; i < 160; i++) {
					int nx = rr.nextInt(w), ny = rr.nextInt(h), nw = 2 + rr.nextInt(40), nh = 1 + rr.nextInt(3);
					g.fill(nx, ny, nx + nw, ny + nh, rr.nextBoolean() ? 0x60FFFFFF : 0x80000000);
				}
				if (age < 130) g.fill(0, 0, w, h, 0xB0FFFFFF);
				for (int y = 0; y < h; y += 3) g.fill(0, y, w, y + 1, 0x30000000);
				// 終盤は暗くなる
				if (e > 0.8) g.fill(0, 0, w, h, ((int) ((e - 0.8) / 0.2 * 200) << 24));
			}
		}
		if (blackStart >= 0) {
			long age = now - blackStart;
			if (age > blackMs) {
				blackStart = -1;
			} else {
				double hold = blackMs * 0.45;
				double a = age < hold ? 1.0 : 1.0 - (age - hold) / (blackMs - hold);
				g.fill(0, 0, w, h, ((int) (Mth.clamp(a, 0.0, 1.0) * 255) << 24));
			}
		}
	}
}
