package amaguri.zenbumori.chameleon.client;

import amaguri.zenbumori.ActorEntity;
import amaguri.zenbumori.chameleon.BodyGeom;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.joml.Vector3fc;

/**
 * カーソルの光線（カメラ → 画面の点）を、自分のマネキン（部位の箱・向き・大きさ込み）と壁・床・家具に当てる。
 * マネキンに当たればそのテクセル（BodyGeom.pick）、手前に壁があれば壁のブロック。
 */
final class Picker {
	/** texel ≥ 0 ならマネキンのテクセル。そうでなく block があればブロック。 */
	record Hit(int texel, BlockHitResult block) {}

	private Picker() {}

	static Hit at(double mx, double my, int screenW, int screenH) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return new Hit(-1, null);
		Camera cam = mc.gameRenderer.mainCamera();
		Vec3 o = cam.position();
		Vector3fc f = cam.forwardVector(), u = cam.upVector(), l = cam.leftVector();
		double fov = cam.getFov();
		if (!(fov > 5 && fov < 170)) fov = mc.options.fov().get();
		double t = Math.tan(Math.toRadians(fov) / 2);
		double aspect = mc.getWindow().getWidth() / (double) Math.max(1, mc.getWindow().getHeight());
		double nx = 2 * mx / screenW - 1, ny = 1 - 2 * my / screenH;
		double dx = f.x() + u.x() * ny * t - l.x() * nx * t * aspect;
		double dy = f.y() + u.y() * ny * t - l.y() * nx * t * aspect;
		double dz = f.z() + u.z() * ny * t - l.z() * nx * t * aspect;
		double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
		Vec3 d = new Vec3(dx / len, dy / len, dz / len);

		BlockHitResult bh = mc.level.clip(new ClipContext(o, o.add(d.scale(40)), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, CollisionContext.empty()));
		double blockDist = bh.getType() == HitResult.Type.BLOCK ? bh.getLocation().distanceTo(o) : Double.MAX_VALUE;
		ActorEntity body = OrbitCam.body;
		if (body != null && !body.isRemoved()) {
			float sc = body.getScale();
			double[] lo = BodyGeom.toLocal(o.x, o.y, o.z, body.getX(), body.getY(), body.getZ(), body.yBodyRot, sc, false);
			double[] ld = BodyGeom.toLocal(d.x, d.y, d.z, 0, 0, 0, body.yBodyRot, sc, true);
			int texel = BodyGeom.pick(lo, ld);
			if (texel >= 0 && BodyGeom.lastT < blockDist) return new Hit(texel, null);
		}
		return new Hit(-1, bh.getType() == HitResult.Type.BLOCK ? bh : null);
	}
}
