package amaguri.zenbumori.chameleon.client;

import amaguri.zenbumori.Zenbumori;
import amaguri.zenbumori.chameleon.BodyNet;
import amaguri.zenbumori.chameleon.PaintCodec;
import com.mojang.blaze3d.platform.NativeImage;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

/**
 * 塗った体の動的テクスチャ（skin "paint:<UUID>" → zenbumori:dynamic/chameleon/<uuid>）。
 * 届いた差分・自分の塗りで画素を書き換えて upload し直す。かくれんぼが終わったら clear で全部解放。
 */
public final class PaintTextures {
	private static final class Entry {
		int[] px = BodyNet.blank();
		DynamicTexture tex;
		final Identifier id;

		Entry(String owner) {
			id = Zenbumori.id("dynamic/chameleon/" + owner.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9-]", ""));
		}
	}

	private static final Map<String, Entry> MAP = new HashMap<>();

	private PaintTextures() {}

	/** ActorSkins の解決（描画スレッドで呼ばれる）。 */
	public static Identifier resolve(String skin) {
		if (skin == null || !skin.startsWith("paint:")) return null;
		Entry e = entry(skin.substring("paint:".length()));
		if (e.tex == null) upload(e);
		return e.tex != null ? e.id : null;
	}

	/** その人の今の塗り（無ければ真っ白）。 */
	public static int[] pixels(String owner) {
		return entry(owner).px;
	}

	/** サーバーから届いた塗り（full=真っ白からの全量 / 差分）。 */
	public static void apply(String owner, boolean full, byte[] data) {
		Entry e = entry(owner);
		int[] px = full ? BodyNet.blank() : e.px.clone();
		if (!PaintCodec.apply(px, data)) return;
		e.px = px;
		upload(e);
	}

	/** 画素を丸ごと置き換える（自分の塗り）。 */
	public static void set(String owner, int[] px) {
		Entry e = entry(owner);
		e.px = px.clone();
		upload(e);
	}

	public static void clear() {
		for (Entry e : MAP.values()) {
			if (e.tex != null) {
				try {
					Minecraft.getInstance().getTextureManager().release(e.id);
				} catch (RuntimeException ignored) {
				}
			}
		}
		MAP.clear();
	}

	private static Entry entry(String owner) {
		return MAP.computeIfAbsent(owner, Entry::new);
	}

	private static void upload(Entry e) {
		try {
			if (e.tex == null) {
				NativeImage img = new NativeImage(64, 64, true);
				DynamicTexture t;
				try {
					t = new DynamicTexture(() -> "zenbumori chameleon paint", img);
				} catch (RuntimeException ex) {
					img.close();
					throw ex;
				}
				Minecraft.getInstance().getTextureManager().register(e.id, t);
				e.tex = t;
			}
			NativeImage img = e.tex.getPixels();
			if (img == null) return;
			for (int y = 0; y < 64; y++) for (int x = 0; x < 64; x++) img.setPixel(x, y, e.px[y * 64 + x]);
			e.tex.upload();
		} catch (RuntimeException ex) {
			Zenbumori.LOGGER.warn("chameleon: paint texture failed: {}", ex.toString());
		}
	}
}
