package amaguri.zenbumori.chameleon;

/**
 * 体の立体の形（立ちポーズ）と、光線を当てて塗るテクセルを求める仕組み。MC に依存しない。
 * 座標（モデル）：足元が原点、上 +y、体の正面 +z、本人の左 +x（右は −x）。1 = スキンの 1 画素 = 1/16 ブロック。
 * 面の向き・テクスチャの貼り方はバニラの ModelPart.Cube と同じ（正面の u は本人の左へ、上面の v は正面へ…）。
 * 「見える」テクセル（他の箱に埋もれていない）だけを判定・塗り残しに数える（腕・脚の内側、胴の上下などは埋もれる）。
 */
public final class BodyGeom {
	/** 部位の箱 {x0, x1, y0, y1, z0, z1}（BodyNet の部位の順）。 */
	public static final float[][] BOXES = {
		{-4, 4, 24, 32, -4, 4},
		{-4, 4, 12, 24, -2, 2},
		{-8, -4, 12, 24, -2, 2},
		{4, 8, 12, 24, -2, 2},
		{-4, 0, 0, 12, -2, 2},
		{0, 4, 0, 12, -2, 2}};

	private static final boolean[] EXPOSED = new boolean[BodyNet.N];
	private static final int EXPOSED_COUNT;

	static {
		int n = 0;
		for (int p = 0; p < BodyNet.PARTS; p++) {
			for (int f = 0; f < BodyNet.FACES; f++) {
				int[] r = BodyNet.rect(p, f);
				float[][] fr = frame(p, f);
				for (int j = 0; j < r[3]; j++) {
					for (int i = 0; i < r[2]; i++) {
						float[] c = point(fr, i + 0.5f, j + 0.5f);
						float[] nrm = fr[3];
						float px = c[0] + nrm[0] * 0.05f, py = c[1] + nrm[1] * 0.05f, pz = c[2] + nrm[2] * 0.05f;
						boolean hidden = false;
						for (int q = 0; q < BodyNet.PARTS && !hidden; q++) {
							if (q == p) continue;
							float[] b = BOXES[q];
							hidden = px > b[0] && px < b[1] && py > b[2] && py < b[3] && pz > b[4] && pz < b[5];
						}
						if (!hidden) {
							EXPOSED[(r[1] + j) * 64 + r[0] + i] = true;
							n++;
						}
					}
				}
			}
		}
		EXPOSED_COUNT = n;
	}

	private BodyGeom() {}

	/** 他の箱に埋もれていない（外から見える）テクセルか。 */
	public static boolean exposed(int i) {
		return i >= 0 && i < BodyNet.N && EXPOSED[i];
	}

	public static int exposedCount() {
		return EXPOSED_COUNT;
	}

	/** 面の {原点, u 方向, v 方向, 法線}（モデル座標。u・v はテクスチャの 1 画素ぶん）。 */
	public static float[][] frame(int part, int face) {
		float[] b = BOXES[part];
		return switch (face) {
			case 0 -> new float[][] {{b[0], b[3], b[4]}, {1, 0, 0}, {0, 0, 1}, {0, 1, 0}};
			case 1 -> new float[][] {{b[0], b[2], b[4]}, {1, 0, 0}, {0, 0, 1}, {0, -1, 0}};
			case 2 -> new float[][] {{b[0], b[3], b[4]}, {0, 0, 1}, {0, -1, 0}, {-1, 0, 0}};
			case 3 -> new float[][] {{b[0], b[3], b[5]}, {1, 0, 0}, {0, -1, 0}, {0, 0, 1}};
			case 4 -> new float[][] {{b[1], b[3], b[5]}, {0, 0, -1}, {0, -1, 0}, {1, 0, 0}};
			default -> new float[][] {{b[1], b[3], b[4]}, {-1, 0, 0}, {0, -1, 0}, {0, 0, -1}};
		};
	}

	private static float[] point(float[][] fr, float u, float v) {
		return new float[] {fr[0][0] + fr[1][0] * u + fr[2][0] * v, fr[0][1] + fr[1][1] * u + fr[2][1] * v, fr[0][2] + fr[1][2] * u + fr[2][2] * v};
	}

	/**
	 * ワールドの点・向き → モデル座標（体の足元 (fx,fy,fz)、体の向き yawDeg、大きさ scale）。
	 * MC の向き：yaw 0 で +z（南）を向く。本人の左 = (cos, 0, sin)、正面 = (−sin, 0, cos)。
	 */
	public static double[] toLocal(double wx, double wy, double wz, double fx, double fy, double fz, double yawDeg, double scale, boolean isDirection) {
		double r = Math.toRadians(yawDeg);
		double dx = wx - (isDirection ? 0 : fx), dy = wy - (isDirection ? 0 : fy), dz = wz - (isDirection ? 0 : fz);
		double k = 16.0 / scale;
		double lx = (dx * Math.cos(r) + dz * Math.sin(r)) * k;
		double lz = (-dx * Math.sin(r) + dz * Math.cos(r)) * k;
		return new double[] {lx, dy * k, lz};
	}

	/** 直前の pick で当たった所までの距離（モデル座標・d の長さ単位）。 */
	public static double lastT = 0;

	/** モデル座標の光線（o から d 方向）が最初に当たるテクセル番号（y*64+x）。当たらなければ -1。 */
	public static int pick(double[] o, double[] d) {
		double best = Double.MAX_VALUE;
		int hit = -1;
		for (int p = 0; p < BodyNet.PARTS; p++) {
			float[] b = BOXES[p];
			double tmin = -Double.MAX_VALUE, tmax = Double.MAX_VALUE;
			int axis = -1;
			boolean neg = false;
			for (int a = 0; a < 3; a++) {
				double lo = b[a * 2], hi = b[a * 2 + 1];
				if (Math.abs(d[a]) < 1e-12) {
					if (o[a] < lo || o[a] > hi) {
						tmin = Double.MAX_VALUE;
						break;
					}
					continue;
				}
				double t1 = (lo - o[a]) / d[a], t2 = (hi - o[a]) / d[a];
				boolean enterLo = t1 < t2;
				double tn = Math.min(t1, t2), tf = Math.max(t1, t2);
				if (tn > tmin) {
					tmin = tn;
					axis = a;
					neg = enterLo;
				}
				tmax = Math.min(tmax, tf);
			}
			if (axis < 0 || tmin > tmax || tmin < 0 || tmin >= best) continue;
			int face = switch (axis) {
				case 0 -> neg ? 2 : 4;
				case 1 -> neg ? 1 : 0;
				default -> neg ? 5 : 3;
			};
			float[][] fr = frame(p, face);
			double hx = o[0] + d[0] * tmin, hy = o[1] + d[1] * tmin, hz = o[2] + d[2] * tmin;
			double rx = hx - fr[0][0], ry = hy - fr[0][1], rz = hz - fr[0][2];
			int[] r = BodyNet.rect(p, face);
			int i = (int) Math.floor(rx * fr[1][0] + ry * fr[1][1] + rz * fr[1][2]);
			int j = (int) Math.floor(rx * fr[2][0] + ry * fr[2][1] + rz * fr[2][2]);
			i = Math.max(0, Math.min(r[2] - 1, i));
			j = Math.max(0, Math.min(r[3] - 1, j));
			best = tmin;
			hit = (r[1] + j) * 64 + r[0] + i;
		}
		lastT = best;
		return hit;
	}

	/** まだ白い（塗っていない）見えるテクセルの割合 0..1。 */
	public static double whiteRatio(int[] px) {
		int w = 0;
		for (int i = 0; i < BodyNet.N; i++) if (EXPOSED[i] && px[i] == BodyNet.WHITE) w++;
		return EXPOSED_COUNT == 0 ? 0 : w / (double) EXPOSED_COUNT;
	}

	/**
	 * いろいろな向きから光線を当てて、見えるテクセルのうち当てられた割合（塗れる割合）。
	 * 埋もれたテクセルに当たったら -1（形と見える判定が食い違っている）。自己テスト用。
	 */
	public static double pickCoverage(int dirs, double step) {
		boolean[] got = new boolean[BodyNet.N];
		java.util.SplittableRandom rnd = new java.util.SplittableRandom(7);
		for (int k = 0; k < dirs; k++) {
			// 球面上の一様な向き（真上・真下も入れる）
			double z = k == 0 ? 1 : k == 1 ? -1 : rnd.nextDouble(-1, 1);
			double t = rnd.nextDouble(0, Math.PI * 2);
			double s = Math.sqrt(Math.max(0, 1 - z * z));
			double[] d = {s * Math.cos(t), z, s * Math.sin(t)};
			// d に直交する 2 方向で格子を作り、遠くから平行に撃つ
			double[] a = Math.abs(d[1]) < 0.9 ? new double[] {0, 1, 0} : new double[] {1, 0, 0};
			double[] e1 = norm(cross(d, a)), e2 = cross(d, e1);
			for (double u = -22; u <= 22; u += step) {
				for (double v = -22; v <= 22; v += step) {
					double[] o = {-d[0] * 60 + e1[0] * u + e2[0] * v, 16 - d[1] * 60 + e1[1] * u + e2[1] * v, -d[2] * 60 + e1[2] * u + e2[2] * v};
					int h = pick(o, d);
					if (h < 0) continue;
					if (!EXPOSED[h]) return -1;
					got[h] = true;
				}
			}
		}
		int n = 0;
		for (int i = 0; i < BodyNet.N; i++) if (got[i]) n++;
		return n / (double) EXPOSED_COUNT;
	}

	private static double[] cross(double[] a, double[] b) {
		return new double[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
	}

	private static double[] norm(double[] a) {
		double l = Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]);
		return new double[] {a[0] / l, a[1] / l, a[2] / l};
	}
}
