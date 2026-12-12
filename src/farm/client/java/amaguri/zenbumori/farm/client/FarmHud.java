package amaguri.zenbumori.farm.client;

import amaguri.zenbumori.Zenbumori;
import amaguri.zenbumori.client.Art;
import amaguri.zenbumori.client.ClientState;
import amaguri.zenbumori.client.Draw;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** 牧場 HUD：右上に飾りの日付時計と所持金、出荷した時に「+80G」が舞い上がる。 */
final class FarmHud {
	static int gold = 0, goal = 10000, phase = 0;
	private static int shownGold = 0;
	private static long bumpAt = -10000;
	private static long startMs = 0;
	private static final List<long[]> POPS = new ArrayList<>();
	private static long goldenAt = -100000;
	private static int day = 1;
	private static long frac0 = 0, recvMs = 0;

	private FarmHud() {}

	static void state(String args) {
		String[] p = args.split(";");
		try {
			int g = Integer.parseInt(p[0]);
			goal = Integer.parseInt(p[1]);
			phase = Integer.parseInt(p[2]);
			if (p.length >= 5) {
				day = Integer.parseInt(p[3]);
				frac0 = Long.parseLong(p[4]);
				recvMs = System.currentTimeMillis();
			}
			if (g != gold) bumpAt = System.currentTimeMillis();
			if (g < gold) shownGold = g;
			gold = g;
		} catch (RuntimeException ignored) {
		}
		if (startMs == 0) startMs = System.currentTimeMillis();
	}

	static void pop(String args) {
		try {
			POPS.add(new long[] {Integer.parseInt(args.trim()), System.currentTimeMillis()});
		} catch (NumberFormatException ignored) {
		}
	}

	static void golden() {
		goldenAt = System.currentTimeMillis();
	}

	static void init() {
		HudElementRegistry.attachElementAfter(VanillaHudElements.MISC_OVERLAYS, Zenbumori.id("farm_hud"),
			(g, delta) -> draw(g, Minecraft.getInstance().font));
	}

	private static void draw(GuiGraphicsExtractor g, Font font) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.gui.hud.isHidden() || !"FARM".equals(ClientState.chapter)) return;
		long now = System.currentTimeMillis();
		int w = g.guiWidth();
		// 数字はゆっくり追いかける
		if (shownGold < gold) shownGold = Math.min(gold, shownGold + Math.max(1, (gold - shownGold) / 6));
		else if (shownGold > gold) shownGold = gold;
		int pw = 112, ph = 52, x = w - pw - 6, y = 6;
		// 木の看板
		g.fill(x - 2, y - 2, x + pw + 2, y + ph + 2, 0xFF5C3A1C);
		g.fill(x, y, x + pw, y + ph, 0xFFC48E4A);
		g.fill(x + 2, y + 2, x + pw - 2, y + ph - 2, 0xFFFFF1CF);
		g.fill(x + 2, y + 2, x + pw - 2, y + 4, 0xFFE9D3A0);
		// 日付と時計（見た目だけ。実時間 1 秒 = ゲーム内 1 分）
		long ticks = frac0 + (recvMs == 0 ? 0 : (now - recvMs) / 50);
		int dayNow = day + (int) (ticks / 2400);
		int tod = (int) ((360 + (ticks % 2400) * 1440 / 2400) % 1440);
		String[] wd = {"月", "火", "水", "木", "金", "土", "日"};
		String date = "春 " + (1 + (dayNow - 1) % 28) + "日 (" + wd[(dayNow - 1) % 7] + ")";
		String time = String.format("%s %d:%02d", tod < 720 ? "AM" : "PM", (tod / 60) % 12 == 0 ? 12 : (tod / 60) % 12, tod % 60);
		Art.Tex icons = Art.get("farm/hud_icons");
		if (icons != null) Draw.region(g, icons, x + 6, y + 6, 14, 14, tod < 1080 ? 16 : 32, 0, 16, 16);
		Draw.text(g, font, date, x + 24, y + 7, 0xFF6B4423, 1.0f);
		Draw.text(g, font, time, x + pw - 6 - font.width(time), y + 20, 0xFF8A5A2B, 1.0f);
		g.fill(x + 6, y + 31, x + pw - 6, y + 32, 0xFFD9B777);
		// 所持金
		if (icons != null) Draw.region(g, icons, x + 6, y + 35, 14, 14, 0, 0, 16, 16);
		float bump = Math.max(0f, 1f - (now - bumpAt) / 400f);
		String gs = String.format("%,d", shownGold) + " G";
		Draw.text(g, font, gs, x + 24, y + 37 - bump * 2, bump > 0 ? 0xFFD98A00 : 0xFF6B4423, 1.3f + bump * 0.3f);
		// 目標の細いバー
		int bw = pw - 4;
		g.fill(x + 2, y + ph - 2, x + 2 + bw, y + ph, 0xFFD9B777);
		int fill = Math.min(bw, (int) ((long) bw * shownGold / Math.max(1, goal)));
		g.fill(x + 2, y + ph - 2, x + 2 + fill, y + ph, 0xFF7BC043);
		String goalText = "目標 " + String.format("%,d", shownGold) + " / " + String.format("%,d", goal) + "G を出荷で稼ごう";
		Draw.text(g, font, goalText, x + pw - 2 - font.width(goalText) * 0.8f, y + ph + 6, 0xFFFFFFFF, 0.8f);
		// +80G の演出
		POPS.removeIf(p -> now - p[1] > 1600);
		for (long[] p : POPS) {
			float t = (now - p[1]) / 1600f;
			int a = (int) (255 * (t < 0.7f ? 1f : (1f - t) / 0.3f));
			float py = g.guiHeight() / 2f + 20 - t * 60;
			float s = 2.0f + (t < 0.1f ? (0.1f - t) * 8 : 0);
			Draw.centered(g, font, "+" + p[0] + "G", g.guiWidth() / 2f + 1, py + 1, (a << 24) | 0x5C3A1C, s);
			Draw.centered(g, font, "+" + p[0] + "G", g.guiWidth() / 2f, py, (a << 24) | 0xFFD23C, s);
		}
		// 黄金スイカのきらきら
		long ga = now - goldenAt;
		if (ga < 2500) {
			for (int i = 0; i < 24; i++) {
				float t = ga / 2500f;
				int sx = (int) ((i * 97) % g.guiWidth());
				int sy = (int) (((i * 53) % 60) + t * g.guiHeight() * 0.9f);
				int a = (int) (255 * (1f - t));
				g.fill(sx, sy, sx + 3, sy + 3, (a << 24) | 0xFFE066);
			}
		}
	}
}
