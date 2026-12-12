package amaguri.zenbumori.race;

import amaguri.zenbumori.Stage;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/**
 * コース：中心線（track.path を 2 ブロックごとに打ち直した輪）・スタートの並び・アイテムボックス。
 * 地点が無い（マップ統合前）ときは仮の床（64×64）に収まる楕円で代用する。サーバー・クライアントの両方で使う。
 */
public final class RaceTrack {
	public final double[] xs, ys, zs;
	public final List<Stage.Point> grid = new ArrayList<>();
	public final List<Vec3> items = new ArrayList<>();
	public final boolean fallback;

	private static RaceTrack cached;

	public static RaceTrack get() {
		if (cached == null) cached = new RaceTrack();
		return cached;
	}

	private RaceTrack() {
		List<Stage.Point> raw = Stage.points("track.path");
		List<double[]> pts = new ArrayList<>();
		fallback = raw.size() < 3;
		BlockPos o = Stage.origin("track");
		if (!fallback) {
			for (Stage.Point p : raw) pts.add(new double[] {p.pos().x, p.pos().y, p.pos().z});
		} else {
			for (int i = 0; i < 40; i++) {
				double a = Math.PI * 2 * i / 40;
				pts.add(new double[] {o.getX() + 0.5 + 23 * Math.cos(a), o.getY(), o.getZ() + 0.5 + 13 * Math.sin(a)});
			}
		}
		List<double[]> d = RaceMath.densify(pts, 2.0);
		int n = d.size();
		xs = new double[n];
		ys = new double[n];
		zs = new double[n];
		for (int i = 0; i < n; i++) {
			xs[i] = d.get(i)[0];
			ys[i] = d.get(i)[1];
			zs[i] = d.get(i)[2];
		}
		List<Stage.Point> g = Stage.points("track.grid");
		if (g.size() >= 2) {
			grid.addAll(g);
		} else {
			// スタートライン（番号 0）の後ろに 2 列
			float yaw = yawAt(0);
			Vec3 f = dir(0);
			Vec3 right = new Vec3(-f.z, 0, f.x);
			for (int i = 0; i < 9; i++) {
				int row = i / 2;
				double side = (i % 2 == 0 ? -1 : 1) * 2.4;
				Vec3 p = point(0).add(f.scale(-3.5 - row * 3.8 - (i % 2) * 1.2)).add(right.scale(side));
				grid.add(new Stage.Point(p, yaw));
			}
		}
		List<Stage.Point> it = Stage.points("track.items");
		if (!it.isEmpty()) {
			for (Stage.Point p : it) items.add(p.pos());
		} else {
			for (int k : new int[] {n / 4, n * 5 / 8}) {
				Vec3 f = dir(k);
				Vec3 right = new Vec3(-f.z, 0, f.x);
				for (int s = -1; s <= 1; s++) items.add(point(k).add(right.scale(s * 3.5)));
			}
		}
	}

	public int size() {
		return xs.length;
	}

	public Vec3 point(int i) {
		i = Math.floorMod(i, xs.length);
		return new Vec3(xs[i], ys[i], zs[i]);
	}

	/** 番号 i での進行方向（単位ベクトル）。 */
	public Vec3 dir(int i) {
		Vec3 a = point(i), b = point(i + 2);
		Vec3 d = new Vec3(b.x - a.x, 0, b.z - a.z);
		double l = d.length();
		return l < 1e-6 ? new Vec3(0, 0, 1) : d.scale(1 / l);
	}

	public float yawAt(int i) {
		Vec3 d = dir(i);
		return (float) Math.toDegrees(Math.atan2(-d.x, d.z));
	}

	/** 番号 i のあたりのカーブの半径。 */
	public double radiusAt(int i) {
		Vec3 a = point(i - 3), b = point(i), c = point(i + 3);
		return RaceMath.radius(a.x, a.z, b.x, b.z, c.x, c.z);
	}

	public double minY() {
		double m = Double.MAX_VALUE;
		for (double y : ys) m = Math.min(m, y);
		return m;
	}
}
