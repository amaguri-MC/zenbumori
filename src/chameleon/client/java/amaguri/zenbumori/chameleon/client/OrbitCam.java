package amaguri.zenbumori.chameleon.client;

import amaguri.zenbumori.ActorEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/**
 * お絵描きの間のカメラ：自分のマネキンのまわりを回る三人称（右ドラッグ・A/D/W/S で回る、ホイールで寄る・引く）。
 * 位置と向きは CameraMixin が Camera.alignWithEntity の後に上書きする。壁の中に入らないよう、マネキン→カメラの間の壁で止める。
 */
public final class OrbitCam {
	static boolean active = false;
	static float yaw = 0, pitch = 12, dist = 3.0f;

	public static boolean isActive() {
		return active;
	}

	public static float yaw() {
		return yaw;
	}

	public static float pitch() {
		return pitch;
	}
	static ActorEntity body;

	private OrbitCam() {}

	/** 開いた時：マネキンの正面から見る。 */
	static void begin() {
		active = true;
		body = findBody();
		yaw = body != null ? body.yBodyRot + 180f : (Minecraft.getInstance().player != null ? Minecraft.getInstance().player.getYRot() : 0);
		pitch = 12;
		dist = 3.0f;
	}

	static void end() {
		active = false;
		body = null;
	}

	/** 自分のマネキン（skin が paint:<自分の UUID>）。 */
	static ActorEntity findBody() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null) return null;
		String want = "paint:" + mc.player.getUUID();
		ActorEntity best = null;
		for (Entity e : mc.level.entitiesForRendering()) {
			if (e instanceof ActorEntity a && want.equals(a.skin()) && a.isAlive()) {
				if (best == null || a.distanceToSqr(mc.player) < best.distanceToSqr(mc.player)) best = a;
			}
		}
		return best;
	}

	static void tick() {
		if (!active) return;
		if (body == null || body.isRemoved()) body = findBody();
	}

	/** 回る中心（マネキンの胸のあたり）。 */
	static Vec3 center(float partial) {
		Minecraft mc = Minecraft.getInstance();
		if (body != null) return body.getPosition(partial).add(0, 1.05 * body.getScale(), 0);
		return mc.player != null ? mc.player.getPosition(partial).add(0, 1.05, 0) : Vec3.ZERO;
	}

	static Vec3 forward() {
		double y = Math.toRadians(yaw), p = Math.toRadians(pitch);
		return new Vec3(-Math.sin(y) * Math.cos(p), -Math.sin(p), Math.cos(y) * Math.cos(p));
	}

	/** カメラの位置（壁があれば手前で止める）。 */
	public static Vec3 position(float partial) {
		Minecraft mc = Minecraft.getInstance();
		Vec3 c = center(partial);
		Vec3 want = c.subtract(forward().scale(dist));
		if (mc.level == null) return want;
		BlockHitResult r = mc.level.clip(new ClipContext(c, want, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, CollisionContext.empty()));
		if (r.getType() == HitResult.Type.MISS) return want;
		double d = Math.max(0.6, r.getLocation().distanceTo(c) - 0.25);
		return c.subtract(forward().scale(d));
	}

	static void rotate(float dYaw, float dPitch) {
		yaw += dYaw;
		pitch = Math.max(-55f, Math.min(85f, pitch + dPitch));
	}

	static void zoom(double steps) {
		dist = (float) Math.max(1.4, Math.min(7.0, dist * Math.pow(0.88, steps)));
	}
}
