package amaguri.zenbumori.chameleon;

import java.io.ByteArrayOutputStream;

/**
 * 塗りの差分の符号化（MC に依存しない）。
 * 書式：先頭 1 バイト = 版（1）。続いて「飛ばす画素数（varint）・続く画素数（varint）・色 RGB 3 バイト」の繰り返し。
 * 画素は 0..4095 の順。同じ色で続けて変わった画素を 1 つにまとめる。全量は blank() との差分で送る。
 * 最悪（1 画素おきに違う色）でも 1632 画素 × 6 バイト ≒ 10KB で、C2S の上限 32KB に収まる。
 */
public final class PaintCodec {
	public static final int VERSION = 1;
	/** 受け取る大きさの上限（これを超えるものは捨てる）。 */
	public static final int MAX_BYTES = 16 * 1024;

	private PaintCodec() {}

	/** base → next の差分。変わっていなければ長さ 1（版だけ）。 */
	public static byte[] encode(int[] base, int[] next) {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		out.write(VERSION);
		int cursor = 0;
		int i = 0;
		while (i < BodyNet.N) {
			if (next[i] == base[i]) {
				i++;
				continue;
			}
			int color = next[i] & 0xFFFFFF;
			int j = i + 1;
			while (j < BodyNet.N && next[j] != base[j] && (next[j] & 0xFFFFFF) == color) j++;
			writeVar(out, i - cursor);
			writeVar(out, j - i);
			out.write((color >> 16) & 255);
			out.write((color >> 8) & 255);
			out.write(color & 255);
			cursor = j;
			i = j;
		}
		return out.toByteArray();
	}

	/** 全量（真っ白なマネキンとの差分）。 */
	public static byte[] encodeFull(int[] px) {
		return encode(BodyNet.blank(), px);
	}

	public static boolean isEmpty(byte[] diff) {
		return diff == null || diff.length <= 1;
	}

	/**
	 * 差分を target に当てる。塗れない所は無視し、色は不透明にする。壊れたデータは false（途中まで当たる）。
	 */
	public static boolean apply(int[] target, byte[] data) {
		if (data == null || data.length == 0 || data.length > MAX_BYTES || data[0] != VERSION) return false;
		int[] pos = {1};
		int cursor = 0;
		while (pos[0] < data.length) {
			int skip = readVar(data, pos);
			int len = readVar(data, pos);
			if (skip < 0 || len <= 0 || pos[0] + 3 > data.length) return false;
			int color = 0xFF000000 | ((data[pos[0]] & 255) << 16) | ((data[pos[0] + 1] & 255) << 8) | (data[pos[0] + 2] & 255);
			pos[0] += 3;
			int start = cursor + skip;
			if (start < 0 || start + len > BodyNet.N) return false;
			for (int k = start; k < start + len; k++) if (BodyNet.paintable(k)) target[k] = color;
			cursor = start + len;
		}
		return true;
	}

	private static void writeVar(ByteArrayOutputStream out, int v) {
		while ((v & ~0x7F) != 0) {
			out.write((v & 0x7F) | 0x80);
			v >>>= 7;
		}
		out.write(v);
	}

	private static int readVar(byte[] d, int[] pos) {
		int v = 0, shift = 0;
		while (pos[0] < d.length && shift < 28) {
			int b = d[pos[0]++] & 255;
			v |= (b & 0x7F) << shift;
			if ((b & 0x80) == 0) return v;
			shift += 7;
		}
		return -1;
	}
}
