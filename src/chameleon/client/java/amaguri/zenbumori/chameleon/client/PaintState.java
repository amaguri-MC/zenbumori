package amaguri.zenbumori.chameleon.client;

import amaguri.zenbumori.chameleon.BodyNet;
import amaguri.zenbumori.chameleon.ChameleonNet;
import amaguri.zenbumori.chameleon.PaintCodec;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;

/** 自分の体の塗り（お絵描き画面の中身）・取り消し・パレット・サーバーへの差分送信。 */
final class PaintState {
	/** きほんの 8 色。 */
	static final int[] BASIC = {0xFFFFFF, 0x1B1B1F, 0x7A7A80, 0x6B4A2B, 0xC23B3B, 0xE6C34A, 0x4E8A3E, 0x3B5BA8};
	static final String[] BRUSH_NAMES = {"ほそ", "ふつう", "ふと"};

	static int[] mine = BodyNet.blank();
	private static int[] sent = BodyNet.blank();
	private static final ArrayDeque<int[]> UNDO = new ArrayDeque<>();
	static final List<Integer> SPOIT = new ArrayList<>();
	static int color = 0xFF6B4A2B;
	/** 0 ほそ・1 ふつう・2 ふと。 */
	static int brush = 1;
	static boolean fillTool = false;
	static boolean dirty = false;
	private static int sinceFlush = 0;

	private PaintState() {}

	static String me() {
		Minecraft mc = Minecraft.getInstance();
		return mc.player == null ? "" : mc.player.getUUID().toString();
	}

	static void reset() {
		mine = BodyNet.blank();
		sent = BodyNet.blank();
		UNDO.clear();
		dirty = false;
		fillTool = false;
	}

	/** サーバーが覚えている自分の塗り（再接続したとき）。 */
	static void fromServer(int[] px) {
		mine = px.clone();
		sent = px.clone();
		UNDO.clear();
		dirty = false;
	}

	static void pushUndo() {
		UNDO.push(mine.clone());
		while (UNDO.size() > 40) UNDO.removeLast();
	}

	static boolean undo() {
		if (UNDO.isEmpty()) return false;
		mine = UNDO.pop();
		changed();
		return true;
	}

	static boolean canUndo() {
		return !UNDO.isEmpty();
	}

	static void changed() {
		dirty = true;
		PaintTextures.set(me(), mine);
	}

	/** スポイトで拾った色をパレットの先頭へ（同じ色は前へ詰める）。 */
	static void addSpoit(int rgb) {
		rgb &= 0xFFFFFF;
		SPOIT.remove(Integer.valueOf(rgb));
		SPOIT.add(0, rgb);
		while (SPOIT.size() > 8) SPOIT.remove(SPOIT.size() - 1);
		color = 0xFF000000 | rgb;
	}

	/** 画素 (x, y) に塗る。筆は同じ部位の中だけ、塗りつぶしは面ごと。変わったら true。 */
	static boolean paintAt(int x, int y) {
		int face = BodyNet.faceAt(x, y);
		if (face < 0) return false;
		int part = face / BodyNet.FACES;
		int c = 0xFF000000 | (color & 0xFFFFFF);
		boolean changed = false;
		if (fillTool) {
			int[] r = BodyNet.rect(part, face % BodyNet.FACES);
			for (int yy = r[1]; yy < r[1] + r[3]; yy++) {
				for (int xx = r[0]; xx < r[0] + r[2]; xx++) {
					if (mine[yy * 64 + xx] != c) {
						mine[yy * 64 + xx] = c;
						changed = true;
					}
				}
			}
		} else {
			int rad = brush;
			for (int dy = -rad; dy <= rad; dy++) {
				for (int dx = -rad; dx <= rad; dx++) {
					if (dx * dx + dy * dy > rad * rad + rad) continue;
					int f2 = BodyNet.faceAt(x + dx, y + dy);
					if (f2 < 0 || f2 / BodyNet.FACES != part) continue;
					int i = (y + dy) * 64 + x + dx;
					if (mine[i] != c) {
						mine[i] = c;
						changed = true;
					}
				}
			}
		}
		if (changed) changed();
		return changed;
	}

	/** 塗った分をサーバーへ（差分）。 */
	static void flush() {
		sinceFlush = 0;
		if (!dirty) return;
		dirty = false;
		byte[] d = PaintCodec.encode(sent, mine);
		if (PaintCodec.isEmpty(d) || d.length > PaintCodec.MAX_BYTES) return;
		if (!ClientPlayNetworking.canSend(ChameleonNet.PaintUp.TYPE)) return;
		ClientPlayNetworking.send(new ChameleonNet.PaintUp(d));
		sent = mine.clone();
	}

	/** 毎 tick：塗っている途中でも 0.5 秒ごとに送る。 */
	static void tick() {
		if (dirty && ++sinceFlush >= 10) flush();
	}
}
