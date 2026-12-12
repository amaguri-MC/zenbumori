package amaguri.zenbumori.client;

import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

/**
 * 人物の絵は描かない方針（ユーザー指定）。立ち絵の画像が無いとき（外注イラストが入るまで）は、
 * その人のマイクラスキン（64×64）の正面/背面を部位ごとに貼って人の形にする。
 * 立ち絵の名前 "detective_point" → スキン "detective"、"chibi_*" と "you" → 代表者のスキン。
 */
public final class SkinPortrait {
	private SkinPortrait() {}

	/** 立ち絵の名前（novel/ 以下、拡張子なし）からスキンの名前。 */
	public static String skinFor(String portrait) {
		if (portrait == null) return "heroine";
		String p = portrait.startsWith("novel/") ? portrait.substring(6) : portrait;
		if (p.startsWith("chibi") || p.equals("you") || p.startsWith("player")) return "player:" + ClientState.rep;
		if (p.startsWith("heroine_ghost")) return "heroine_ghost";
		int i = p.indexOf('_');
		return i > 0 ? p.substring(0, i) : p;
	}

	/** スキンのテクスチャ（ActorSkins → player: → zenbumori:textures/entity/actor/<名前>.png）。 */
	public static Identifier texture(String skin) {
		Identifier id = ActorSkins.resolve(skin);
		if (id != null) return id;
		if (skin.startsWith("player:")) {
			Minecraft mc = Minecraft.getInstance();
			try {
				UUID u = UUID.fromString(skin.substring(7));
				if (mc.getConnection() != null) {
					var info = mc.getConnection().getPlayerInfo(u);
					if (info != null) return info.getSkin().body().texturePath();
				}
			} catch (IllegalArgumentException ignored) {
			}
			if (mc.player != null && mc.getConnection() != null) {
				var info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
				if (info != null) return info.getSkin().body().texturePath();
			}
			return amaguri.zenbumori.Zenbumori.id("textures/entity/actor/heroine.png");
		}
		return amaguri.zenbumori.Zenbumori.id("textures/entity/actor/" + skin + ".png");
	}

	private static void part(GuiGraphicsExtractor g, Identifier t, float x, float y, float s, int u, int v, int w, int h) {
		g.blit(RenderPipelines.GUI_TEXTURED, t, Math.round(x), Math.round(y), (float) u, (float) v, Math.round(w * s), Math.round(h * s), w, h, 64, 64);
	}

	/**
	 * 全身（高さ 32 ピクセル分 × s）。左上が x,y。back=true で背面。外側レイヤー（帽子・上着）も重ねる。
	 * 幅は 16×s、高さは 32×s。
	 */
	public static void full(GuiGraphicsExtractor g, String skin, float x, float y, float s, boolean back) {
		Identifier t = texture(skin);
		if (!back) {
			part(g, t, x + 4 * s, y, s, 8, 8, 8, 8);        // 頭
			part(g, t, x + 4 * s, y + 8 * s, s, 20, 20, 8, 12); // 胴
			part(g, t, x, y + 8 * s, s, 44, 20, 4, 12);      // 右腕（向かって左）
			part(g, t, x + 12 * s, y + 8 * s, s, 36, 52, 4, 12); // 左腕
			part(g, t, x + 4 * s, y + 20 * s, s, 4, 20, 4, 12);  // 右脚
			part(g, t, x + 8 * s, y + 20 * s, s, 20, 52, 4, 12); // 左脚
			part(g, t, x + 4 * s, y + 8 * s, s, 20, 36, 8, 12);  // 上着
			part(g, t, x, y + 8 * s, s, 44, 36, 4, 12);
			part(g, t, x + 12 * s, y + 8 * s, s, 52, 52, 4, 12);
			part(g, t, x + 4 * s, y + 20 * s, s, 4, 36, 4, 12);
			part(g, t, x + 8 * s, y + 20 * s, s, 4, 52, 4, 12);
			part(g, t, x + 4 * s, y, s, 40, 8, 8, 8);         // 帽子・髪
		} else {
			part(g, t, x + 4 * s, y, s, 24, 8, 8, 8);
			part(g, t, x + 4 * s, y + 8 * s, s, 32, 20, 8, 12);
			part(g, t, x, y + 8 * s, s, 44, 52, 4, 12);
			part(g, t, x + 12 * s, y + 8 * s, s, 52, 20, 4, 12);
			part(g, t, x + 4 * s, y + 20 * s, s, 28, 52, 4, 12);
			part(g, t, x + 8 * s, y + 20 * s, s, 12, 20, 4, 12);
			part(g, t, x + 4 * s, y + 8 * s, s, 32, 36, 8, 12);
			part(g, t, x + 4 * s, y, s, 56, 8, 8, 8);
		}
	}

	/** 立ち絵の代わり：全身を高さ h に収めて、中心 cx・下端 bottom に立たせる。 */
	public static void standing(GuiGraphicsExtractor g, String portrait, float cx, float bottom, float h) {
		float s = h / 32f;
		full(g, skinFor(portrait), cx - 8 * s, bottom - h, s, false);
	}

	/** 顔だけ（8×8 の正面＋髪）を size 四方に。 */
	public static void face(GuiGraphicsExtractor g, String skin, float x, float y, float size) {
		Identifier t = texture(skin);
		float s = size / 8f;
		part(g, t, x, y, s, 8, 8, 8, 8);
		part(g, t, x, y, s, 40, 8, 8, 8);
	}
}
