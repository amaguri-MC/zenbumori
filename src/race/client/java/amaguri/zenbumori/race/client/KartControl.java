package amaguri.zenbumori.race.client;

import amaguri.zenbumori.client.Sfx;
import amaguri.zenbumori.race.KartEntity;
import amaguri.zenbumori.race.KartPhysics;
import amaguri.zenbumori.race.RaceCtlPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec3;

/**
 * 自分のカートの運転（クライアント）。KartEntity.clientDriver として毎 tick 呼ばれ、
 * WASD・Space を読んで物理を進める。カメラ（三人称の後ろ追い）・右クリック（アイテム）・FOV もここ。
 */
public final class KartControl {
	private KartControl() {}

	static int pendingSpin, pendingBoost;
	static double[] pendingRespawn;
	private static int sentVisual = -1;
	private static CameraType savedCamera = null;
	/** HUD 用：今の速さ（ブロック/秒）とドリフトの段階。 */
	public static double speed;
	public static int driftLevel;
	// カメラ（mixin が使う）
	static float camYaw;
	static boolean camInit;
	static double fovBoost;
	// 勝った後の演出（チビの巨大化）：注目する位置・始まり・巨大化の始まりと長さ・揺れ
	static Vec3 cutTarget;
	static long cutStartMs, growStartMs, growMs = 3500, shakeUntilMs;

	static void cutReset() {
		cutTarget = null;
		growStartMs = 0;
		shakeUntilMs = 0;
	}

	/** 0..1：巨大化の進み。 */
	static float growK() {
		if (growStartMs == 0) return 0;
		return (float) Mth.clamp((System.currentTimeMillis() - growStartMs) / (double) growMs, 0, 1);
	}

	/** 自分がカートに乗っている。 */
	public static KartEntity myKart() {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer p = mc.player;
		return p != null && p.getVehicle() instanceof KartEntity k ? k : null;
	}

	public static boolean cameraActive() {
		return myKart() != null && Minecraft.getInstance().options.getCameraType() == CameraType.THIRD_PERSON_BACK;
	}

	/** KartEntity.clientDriver。 */
	static void drive(KartEntity k) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer p = mc.player;
		if (p == null || k.getControllingPassenger() != p) {
			k.drive(false, false, 0, false);
			return;
		}
		KartPhysics ph = k.phys;
		if (pendingRespawn != null) {
			double[] r = pendingRespawn;
			pendingRespawn = null;
			k.snapTo(r[0], r[1], r[2], (float) r[3], 0f);
			ph.speed = 0;
			ph.vx = ph.vz = 0;
			camInit = false;
		}
		if (pendingSpin > 0) {
			ph.yaw = k.getYRot();
			ph.spin(pendingSpin);
			pendingSpin = 0;
			Sfx.play(SoundEvents.PLAYER_HURT_SWEET_BERRY_BUSH, 1.4f);
		}
		if (pendingBoost > 0) {
			ph.boost(pendingBoost, KartPhysics.MUSHROOM_POWER);
			pendingBoost = 0;
		}
		Input in = p.input.keyPresses;
		boolean screen = mc.gui.screen() != null;
		boolean gas = !screen && in.forward();
		boolean brake = !screen && in.backward();
		double steer = screen ? 0 : (in.right() ? 1 : 0) - (in.left() ? 1 : 0);
		boolean drift = !screen && in.jump();
		k.lastSteer = steer;
		k.drive(gas, brake, steer, drift);
		// 効果音
		if (ph.startedDrift) Sfx.play(SoundEvents.NOTE_BLOCK_HAT, 0.6f);
		if (ph.firedTurbo > 0) Sfx.play(SoundEvents.FIREWORK_ROCKET_LAUNCH, 0.8f + ph.firedTurbo * 0.2f);
		int lv = ph.driftLevel();
		if (lv > driftLevel && lv > 0) Sfx.play(SoundEvents.NOTE_BLOCK_CHIME, 0.9f + lv * 0.25f);
		driftLevel = lv;
		if (k.bumped) Sfx.play(SoundEvents.ZOMBIE_ATTACK_WOODEN_DOOR, 1.7f, 0.35f);
		speed = ph.speedPerSecond();
		// 見た目を他の人へ
		int v = KartEntity.packVisual(ph, steer);
		if (v != sentVisual) {
			sentVisual = v;
			ClientPlayNetworking.send(new RaceCtlPayload(RaceCtlPayload.VISUAL, v));
		}
	}

	/** tick の始め：右クリックをアイテムに使う（バニラより先に消費する）。 */
	static void startTick(Minecraft mc) {
		// 遊び方：Space（または右クリック）で閉じる
		if ("intro".equals(RaceHud.st) && RaceHud.tries == 0 && !RaceHud.readySent && mc.gui.screen() == null && mc.player != null) {
			boolean press = mc.options.keyJump.isDown();
			while (mc.options.keyUse.consumeClick()) press = true;
			if (press) {
				RaceHud.readySent = true;
				Sfx.play(SoundEvents.UI_BUTTON_CLICK, 1.0f);
				ClientPlayNetworking.send(new RaceCtlPayload(RaceCtlPayload.READY, 0));
			}
		}
		if (myKart() == null) return;
		boolean used = false;
		while (mc.options.keyUse.consumeClick()) used = true;
		if (used && mc.gui.screen() == null) ClientPlayNetworking.send(new RaceCtlPayload(RaceCtlPayload.USE, 0));
	}

	/** tick の終わり：カメラの切り替え・体の向き。 */
	static void endTick(Minecraft mc) {
		KartEntity k = myKart();
		if (k != null) {
			if (savedCamera == null) {
				savedCamera = mc.options.getCameraType();
				camInit = false;
			}
			if (mc.options.getCameraType() != CameraType.THIRD_PERSON_BACK) mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			// 体と視線をカートの向きへ（mixin が無くても後ろから追うカメラになる）
			LocalPlayer p = mc.player;
			float want = k.getYRot();
			float cur = p.getYRot();
			float next = cur + Mth.wrapDegrees(want - cur) * 0.35f;
			p.setYRot(next);
			p.yRotO = next;
			p.setYHeadRot(next);
			p.setXRot(14f);
			p.xRotO = 14f;
			double target = Math.max(0, (speed - 14) / 14);
			fovBoost += (target - fovBoost) * 0.15;
		} else {
			if (savedCamera != null) {
				mc.options.setCameraType(savedCamera);
				savedCamera = null;
			}
			speed = 0;
			driftLevel = 0;
			sentVisual = -1;
			fovBoost *= 0.8;
		}
	}

	/** FOV の倍率（速いほど広く）。 */
	public static float fovFactor() {
		return 1f + (float) Math.min(0.18, fovBoost * 0.12);
	}

	/** mixin のカメラ：カートの後ろ上から滑らかに追う。戻り値 {x, y, z, yaw, pitch}。 */
	public static double[] camera(float partialTick) {
		KartEntity k = myKart();
		if (k == null) return null;
		Vec3 pos = k.getPosition(partialTick);
		float yaw = k.getYRot(partialTick);
		if (!camInit) {
			camYaw = yaw;
			camInit = true;
		}
		camYaw += Mth.wrapDegrees(yaw - camYaw) * 0.12f;
		double r = Math.toRadians(camYaw);
		double dist = 5.0 + Math.min(1.2, speed / 22.0);
		double x = pos.x + Math.sin(r) * dist;
		double z = pos.z - Math.cos(r) * dist;
		double y = pos.y + 2.3;
		double lookY = pos.y + 0.9;
		float pitch = (float) Math.toDegrees(Math.atan2(y - lookY, dist));
		if (cutTarget != null) return cutCamera(pos);
		return new double[] {x, y, z, camYaw, pitch};
	}

	/** 演出のカメラ：カートの側からチビを見る。巨大化が進むほど引いて上を見る。揺れつき。 */
	private static double[] cutCamera(Vec3 kart) {
		Vec3 t = cutTarget;
		long now = System.currentTimeMillis();
		float intro = (float) Mth.clamp((now - cutStartMs) / 1200.0, 0, 1);
		float g = growK();
		double dx = kart.x - t.x, dz = kart.z - t.z;
		double l = Math.hypot(dx, dz);
		if (l < 1e-3) {
			dx = 1;
			dz = 0;
			l = 1;
		}
		dx /= l;
		dz /= l;
		// 近づいて（4.5）から、巨大化で大きく引く（〜16）
		double dist = 9 - 4.5 * intro + 11.5 * g * g;
		double h = 1.2 + 6.5 * g;
		double cx = t.x + dx * dist, cz = t.z + dz * dist, cy = t.y + h;
		double lookY = t.y + 0.5 + 7.0 * g * g;
		if (now < shakeUntilMs) {
			double amp = 0.25 * (shakeUntilMs - now) / 600.0;
			cx += (Math.random() - 0.5) * amp;
			cy += (Math.random() - 0.5) * amp;
			cz += (Math.random() - 0.5) * amp;
		}
		double ddx = t.x - cx, ddz = t.z - cz;
		float yaw = (float) Math.toDegrees(Math.atan2(-ddx, ddz));
		float pitch = (float) Math.toDegrees(Math.atan2(cy - lookY, Math.hypot(ddx, ddz)));
		camYaw = yaw;
		return new double[] {cx, cy, cz, yaw, pitch};
	}
}
