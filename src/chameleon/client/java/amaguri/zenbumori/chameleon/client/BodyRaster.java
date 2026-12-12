package amaguri.zenbumori.chameleon.client;

import java.util.Arrays;

/**
 * マネキンの立体プレビューをソフトウェアで描く（MC に依存しない。結果は DynamicTexture に上げて貼る）。
 * スキン（64×64）の内側の層を、プレイヤーの体の箱 6 個に貼って、正射影・Z バッファで描く。
 * 座標：足元が原点、上 +y、体の正面 +z、本人の右 −x（1 = スキンの 1 画素）。
 */
public final class BodyRaster {
	/** 部位の箱 {x0, x1, y0, y1, z0, z1}（BodyNet の部位の順）。 */
	private static final float[][] BOXES = {
		{-4, 4, 24, 32, -4, 4},
		{-4, 4, 12, 24, -2, 2},
		{-8, -4, 12, 24, -2, 2},
		{4, 8, 12, 24, -2, 2},
		{-4, 0, 0, 12, -2, 2},
		{0, 4, 0, 12, -2, 2}};
	private static final int[][] UV = {{0, 0, 8, 8, 8}, {16, 16, 8, 12, 4}, {40, 16, 4, 12, 4}, {32, 48, 4, 12, 4}, {0, 16, 4, 12, 4}, {16, 48, 4, 12, 4}};

	private final int n;
	private final float[] depth;
	public final int[] out;

	public BodyRaster(int n) {
		this.n = n;
		this.depth = new float[n * n];
		this.out = new int[n * n];
	}

	public int size() {
		return n;
	}

	/** armsForward = 腕を前に出すポーズ。結果は out（ARGB、背景は透明）。 */
	public void render(int[] skin, float yawDeg, float pitchDeg, boolean armsForward) {
		Arrays.fill(out, 0);
		Arrays.fill(depth, -Float.MAX_VALUE);
		double cy = Math.cos(Math.toRadians(yawDeg)), sy = Math.sin(Math.toRadians(yawDeg));
		double cp = Math.cos(Math.toRadians(pitchDeg)), sp = Math.sin(Math.toRadians(pitchDeg));
		float k = n * 0.84f / 34f;
		float cx = n / 2f, cyS = n / 2f;
		float[] q = new float[12];
		for (int part = 0; part < 6; part++) {
			float[] b = BOXES[part];
			boolean arm = armsForward && (part == 2 || part == 3);
			for (int face = 0; face < 6; face++) {
				// 面の原点・u 方向・v 方向・法線（モデル座標）
				float[] o, u, v, nrm;
				switch (face) {
					case 0 -> { o = new float[] {b[0], b[3], b[4]}; u = new float[] {1, 0, 0}; v = new float[] {0, 0, 1}; nrm = new float[] {0, 1, 0}; }
					case 1 -> { o = new float[] {b[0], b[2], b[4]}; u = new float[] {1, 0, 0}; v = new float[] {0, 0, 1}; nrm = new float[] {0, -1, 0}; }
					case 2 -> { o = new float[] {b[0], b[3], b[4]}; u = new float[] {0, 0, 1}; v = new float[] {0, -1, 0}; nrm = new float[] {-1, 0, 0}; }
					case 3 -> { o = new float[] {b[0], b[3], b[5]}; u = new float[] {1, 0, 0}; v = new float[] {0, -1, 0}; nrm = new float[] {0, 0, 1}; }
					case 4 -> { o = new float[] {b[1], b[3], b[5]}; u = new float[] {0, 0, -1}; v = new float[] {0, -1, 0}; nrm = new float[] {1, 0, 0}; }
					default -> { o = new float[] {b[1], b[3], b[4]}; u = new float[] {-1, 0, 0}; v = new float[] {0, -1, 0}; nrm = new float[] {0, 0, -1}; }
				}
				// 法線を変換して裏向きは描かない
				float[] tn = viewDir(arm ? armRot(nrm, true) : nrm, cy, sy, cp, sp);
				if (tn[2] <= 0.001f) continue;
				float shade = 0.58f + 0.42f * Math.max(0f, tn[0] * -0.35f + tn[1] * 0.62f + tn[2] * 0.70f);
				int[] r = amaguri.zenbumori.chameleon.BodyNet.rect(part, face);
				for (int j = 0; j < r[3]; j++) {
					for (int i = 0; i < r[2]; i++) {
						int c = skin[(r[1] + j) * 64 + r[0] + i];
						if ((c >>> 24) < 128) continue;
						for (int corner = 0; corner < 4; corner++) {
							float ci = i + (corner == 1 || corner == 2 ? 1 : 0);
							float cj = j + (corner >= 2 ? 1 : 0);
							float[] p = {o[0] + u[0] * ci + v[0] * cj, o[1] + u[1] * ci + v[1] * cj, o[2] + u[2] * ci + v[2] * cj};
							if (arm) p = armRot(p, false);
							float[] t = view(p, cy, sy, cp, sp);
							q[corner * 3] = cx + t[0] * k;
							q[corner * 3 + 1] = cyS - (t[1] - 16f) * k;
							q[corner * 3 + 2] = t[2];
						}
						fillQuad(q, shadeColor(c, shade));
					}
				}
			}
		}
	}

	/** 腕を前へ 90°（肩 y=22, z=0 を中心に、下向きが前向きになる）。dir=true は向きだけ回す。 */
	private static float[] armRot(float[] p, boolean dir) {
		if (dir) return new float[] {p[0], p[2], -p[1]};
		float ry = p[1] - 22f, rz = p[2];
		return new float[] {p[0], 22f + rz, -ry};
	}

	private static float[] view(float[] p, double cy, double sy, double cp, double sp) {
		double x = p[0] * cy + p[2] * sy;
		double z = -p[0] * sy + p[2] * cy;
		double y = p[1];
		double y2 = (y - 16) * cp - z * sp + 16;
		double z2 = (y - 16) * sp + z * cp;
		return new float[] {(float) x, (float) y2, (float) z2};
	}

	private static float[] viewDir(float[] d, double cy, double sy, double cp, double sp) {
		double x = d[0] * cy + d[2] * sy;
		double z = -d[0] * sy + d[2] * cy;
		double y = d[1];
		return new float[] {(float) x, (float) (y * cp - z * sp), (float) (y * sp + z * cp)};
	}

	private static int shadeColor(int c, float s) {
		int r = Math.min(255, (int) (((c >> 16) & 255) * s));
		int g = Math.min(255, (int) (((c >> 8) & 255) * s));
		int b = Math.min(255, (int) ((c & 255) * s));
		return 0xFF000000 | (r << 16) | (g << 8) | b;
	}

	/** 4 点（時計回りか反時計回り）の凸四角形を塗る。 */
	private void fillQuad(float[] q, int color) {
		float minX = Math.min(Math.min(q[0], q[3]), Math.min(q[6], q[9]));
		float maxX = Math.max(Math.max(q[0], q[3]), Math.max(q[6], q[9]));
		float minY = Math.min(Math.min(q[1], q[4]), Math.min(q[7], q[10]));
		float maxY = Math.max(Math.max(q[1], q[4]), Math.max(q[7], q[10]));
		int x0 = Math.max(0, (int) Math.floor(minX)), x1 = Math.min(n - 1, (int) Math.ceil(maxX));
		int y0 = Math.max(0, (int) Math.floor(minY)), y1 = Math.min(n - 1, (int) Math.ceil(maxY));
		float z = (q[2] + q[5] + q[8] + q[11]) / 4f;
		for (int y = y0; y <= y1; y++) {
			float py = y + 0.5f;
			for (int x = x0; x <= x1; x++) {
				float px = x + 0.5f;
				if (!inside(q, px, py)) continue;
				int idx = y * n + x;
				if (z >= depth[idx]) {
					depth[idx] = z;
					out[idx] = color;
				}
			}
		}
	}

	private static boolean inside(float[] q, float px, float py) {
		boolean pos = false, neg = false;
		for (int e = 0; e < 4; e++) {
			float ax = q[e * 3], ay = q[e * 3 + 1];
			float bx = q[((e + 1) % 4) * 3], by = q[((e + 1) % 4) * 3 + 1];
			float cr = (bx - ax) * (py - ay) - (by - ay) * (px - ax);
			if (cr > 1e-4f) pos = true;
			else if (cr < -1e-4f) neg = true;
			if (pos && neg) return false;
		}
		return true;
	}
}
