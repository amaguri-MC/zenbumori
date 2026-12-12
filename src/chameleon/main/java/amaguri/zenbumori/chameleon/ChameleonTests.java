package amaguri.zenbumori.chameleon;

import java.util.SplittableRandom;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

/** 擬態かくれんぼのゲームテスト：色差・目立ち度・塗りの差分の往復。 */
public class ChameleonTests {
	private static void check(boolean cond, String msg) {
		if (!cond) throw new IllegalStateException("ChameleonTests: " + msg);
	}

	@GameTest
	public void colorDifference(GameTestHelper h) {
		check(ColorMath.deltaE(0xFFFFFF, 0xFFFFFF) < 1e-6, "same color");
		check(Math.abs(ColorMath.deltaE(0xFFFFFF, 0x000000) - 100) < 0.5, "white-black = 100");
		double[] red = ColorMath.lab(0xFF0000);
		check(Math.abs(red[0] - 53.24) < 0.5 && Math.abs(red[1] - 80.09) < 0.6 && Math.abs(red[2] - 67.20) < 0.6, "lab of red");
		check(ColorMath.fromLinear(ColorMath.linear(0x7C5A31)) == 0x7C5A31, "linear round trip");
		// 表：バニラのブロックが揃っている
		check(BlockColorTable.size() > 1000, "block table size " + BlockColorTable.size());
		check(BlockColorTable.color("minecraft:oak_planks", false) >= 0 && BlockColorTable.color("dark_oak_planks", true) >= 0, "planks in table");
		check(BlockColorTable.color("minecraft:no_such_block", false) == -1, "unknown block");
		h.succeed();
	}

	@GameTest
	public void conspicuity(GameTestHelper h) {
		int darkOak = BlockColorTable.color("dark_oak_planks", false);
		int stone = BlockColorTable.color("stone_bricks", false);
		double whiteVsOak = ColorMath.deltaE(0xFFFFFF, darkOak);
		double whiteVsStone = ColorMath.deltaE(0xFFFFFF, stone);
		check(whiteVsOak > 60 && whiteVsStone > 35, "white stands out " + whiteVsOak + " " + whiteVsStone);
		// 真っ白は 1 回見られたら見つかる（距離 6）
		check(Judge.conspicuity(whiteVsOak, 6, 0) >= Judge.FOUND, "white found at once");
		check(Judge.conspicuity(whiteVsStone, 9, 0) >= Judge.FOUND, "white found at 9 blocks");
		// 同じ色で塗れば（ΔE≈0）、距離 6 で 10 回見られても見つからない
		check(Judge.conspicuity(0, 6, 0) * 10 < Judge.FOUND, "matched survives");
		check(Judge.conspicuity(10, 6, 0) < 0.1, "careful paint");
		// 近いほど・色が違うほど・動くほど目立つ
		check(Judge.conspicuity(20, 3, 0) > Judge.conspicuity(20, 9, 0), "distance");
		check(Judge.conspicuity(20, 6, 0) > Judge.conspicuity(10, 6, 0), "color");
		check(Judge.conspicuity(5, 6, Judge.motionTerm(0, 0, true)) > 0.8, "pose change");
		// 視界
		check(Judge.inCone(0, 0, 5, 0, 1), "front");
		check(!Judge.inCone(0, 0, -5, 0, 1), "behind");
		check(!Judge.inCone(5, 0, 5, 0, 1), "45 deg outside 35");
		check(!Judge.inCone(0, 0, 13, 0, 1), "too far");
		// 見えている面の色：頭の前だけ赤く塗る → 前から見ると赤、後ろから見ると白
		int[] px = BodyNet.blank();
		int[] r = BodyNet.rect(0, 3);
		for (int y = r[1]; y < r[1] + r[3]; y++) for (int x = r[0]; x < r[0] + r[2]; x++) px[y * 64 + x] = 0xFFFF0000;
		double[][] avg = BodyNet.faceAverages(px);
		int front = ColorMath.fromLinear(BodyNet.visibleColor(avg, 0, 1, 0, 0));
		int back = ColorMath.fromLinear(BodyNet.visibleColor(avg, 0, -1, 0, 0));
		check(front == 0xFF0000, "front red " + Integer.toHexString(front));
		check(back == 0xFFFFFF, "back white " + Integer.toHexString(back));
		h.succeed();
	}

	@GameTest
	public void paintRoundTrip(GameTestHelper h) {
		SplittableRandom rnd = new SplittableRandom(42);
		int[] a = BodyNet.blank();
		int[] b = BodyNet.blank();
		for (int i = 0; i < 600; i++) {
			int k = rnd.nextInt(BodyNet.N);
			if (BodyNet.paintable(k)) b[k] = 0xFF000000 | rnd.nextInt(0x1000000);
		}
		// 全量
		byte[] full = PaintCodec.encodeFull(b);
		int[] c = BodyNet.blank();
		check(PaintCodec.apply(c, full), "apply full");
		check(java.util.Arrays.equals(b, c), "full round trip");
		// 差分（筆で一部を塗り替えた）
		int[] d = b.clone();
		for (int i = 0; i < 64; i++) {
			int k = 20 * 64 + i % 8 + 20 + (i / 8) * 64;
			if (BodyNet.paintable(k)) d[k] = 0xFF123456;
		}
		byte[] diff = PaintCodec.encode(b, d);
		int[] e = b.clone();
		check(PaintCodec.apply(e, diff), "apply diff");
		check(java.util.Arrays.equals(d, e), "diff round trip");
		check(diff.length < 200, "diff small " + diff.length);
		check(PaintCodec.isEmpty(PaintCodec.encode(d, d)), "no change");
		// 最悪（全部の画素がばらばらの色）でも C2S の上限 32KB より十分小さい
		int[] worst = BodyNet.blank();
		for (int i = 0; i < BodyNet.N; i++) if (BodyNet.paintable(i)) worst[i] = 0xFF000000 | ((i * 977) & 0xFFFFFF);
		byte[] w = PaintCodec.encodeFull(worst);
		check(w.length < PaintCodec.MAX_BYTES && w.length < 32 * 1024, "worst size " + w.length);
		int[] wc = BodyNet.blank();
		check(PaintCodec.apply(wc, w) && java.util.Arrays.equals(worst, wc), "worst round trip");
		// 壊れたデータは落ちない
		check(!PaintCodec.apply(BodyNet.blank(), new byte[] {9, 1, 2}), "bad version");
		check(!PaintCodec.apply(BodyNet.blank(), new byte[] {1, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, 0x7F, 5, 1, 2, 3}), "out of range");
		// 塗れない所（透明の所）は塗られない
		int[] g = BodyNet.blank();
		int[] painted = g.clone();
		painted[0] = 0xFF00FF00; // (0,0) は頭の展開図の外
		byte[] gd = PaintCodec.encode(g, painted);
		PaintCodec.apply(g, gd);
		check(g[0] == 0, "mask");
		h.succeed();
	}

	@GameTest
	public void pickEveryVisibleTexel(GameTestHelper h) {
		// いろんな向きから光線を当てて、見えるテクセルが全部塗れる（下面・内側の面の取りこぼしが無い）
		double cov = BodyGeom.pickCoverage(160, 0.5);
		check(cov >= 0, "picked a hidden texel");
		check(cov >= 0.999, "pick coverage " + cov);
		check(BodyGeom.exposedCount() > 1100 && BodyGeom.exposedCount() < 1632, "exposed " + BodyGeom.exposedCount());
		// 向き込み：西（yaw 90）を向いた体を西側から東へ撃つと頭の正面、真下からは足の裏
		double[] o = BodyGeom.toLocal(-3, 1.75, 0, 0, 0, 0, 90, 1, false), d = BodyGeom.toLocal(1, 0, 0, 0, 0, 0, 90, 1, true);
		int t = BodyGeom.pick(o, d);
		check(t >= 0 && BodyNet.faceAt(t % 64, t / 64) == 3, "yaw 90 front");
		o = BodyGeom.toLocal(0.1, -2, 0.1, 0, 0, 0, 0, 1, false);
		t = BodyGeom.pick(o, new double[] {0, 1, 0});
		check(t >= 0 && BodyNet.faceAt(t % 64, t / 64) == 5 * 6 + 1, "sole from below");
		// 大きさ 2 倍でも胸に当たる
		o = BodyGeom.toLocal(0, 2.2, 5, 0, 0, 0, 0, 2, false);
		t = BodyGeom.pick(o, BodyGeom.toLocal(0, 0, -1, 0, 0, 0, 0, 2, true));
		check(t >= 0 && BodyNet.faceAt(t % 64, t / 64) == 9, "scaled chest");
		// 塗り残し
		int[] px = BodyNet.blank();
		check(Math.abs(BodyGeom.whiteRatio(px) - 1) < 1e-9, "all white");
		for (int i = 0; i < BodyNet.N; i++) if (BodyGeom.exposed(i)) px[i] = 0xFF442C15;
		check(BodyGeom.whiteRatio(px) == 0, "all painted");
		h.succeed();
	}
}
