package amaguri.zenbumori.client;

import amaguri.zenbumori.net.TelopPayload;
import java.util.ArrayDeque;
import java.util.Deque;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;

/** 中核の HUD：左上の「目標」と、中央の大テロップ（順番に1つずつ）。 */
public final class Hud {
	private static final Deque<TelopPayload> TELOPS = new ArrayDeque<>();
	private static TelopPayload current = null;
	private static long startMs = 0;

	private Hud() {}

	static void init() {
		ClientPlayNetworking.registerGlobalReceiver(TelopPayload.TYPE, (p, ctx) -> {
			if (TELOPS.size() < 8) TELOPS.add(p);
		});
		HudElementRegistry.attachElementAfter(VanillaHudElements.MISC_OVERLAYS, amaguri.zenbumori.Zenbumori.id("objective"),
			(g, delta) -> drawObjective(g, Minecraft.getInstance().font));
		HudElementRegistry.attachElementAfter(VanillaHudElements.TITLE_AND_SUBTITLE, amaguri.zenbumori.Zenbumori.id("telop"),
			(g, delta) -> drawTelop(g, Minecraft.getInstance().font, g.guiWidth(), g.guiHeight()));
	}

	static void drawObjective(GuiGraphicsExtractor g, Font font) {
		Minecraft mc = Minecraft.getInstance();
		String o = ClientState.objective;
		if (mc.player == null || o == null || o.isEmpty() || mc.gui.hud.isHidden()) return;
		String s = "▶ " + o;
		int w = font.width(s);
		g.fill(4, 4, 4 + w + 10, 4 + 16, 0xCC14101C);
		g.fill(4, 4, 7, 4 + 16, 0xFFFFC83C);
		g.text(font, s, 11, 8, 0xFFFFFFFF, true);
	}

	/** 大テロップ（GameScreen からも呼ぶ）。 */
	public static void drawTelop(GuiGraphicsExtractor g, Font font, int w, int h) {
		long now = System.currentTimeMillis();
		if (current != null && now - startMs >= current.ticks() * 50L) current = null;
		if (current == null) {
			current = TELOPS.pollFirst();
			if (current == null) return;
			startMs = now;
		}
		TelopPayload p = current;
		long dur = p.ticks() * 50L;
		long age = now - startMs;
		float pop = Mth.clamp(age / 180f, 0f, 1f);
		float scale = 3.2f * (0.6f + 0.4f * (1f - (1f - pop) * (1f - pop)));
		float alpha = age > dur - 400 ? Mth.clamp((dur - age) / 400f, 0f, 1f) : 1f;
		int a = (int) (alpha * 255) << 24;
		int y = h / 2 - 40;
		int bandH = (int) (font.lineHeight * scale) + (p.sub().isEmpty() ? 12 : 28);
		g.fill(0, y - 6, w, y - 6 + bandH, ((int) (alpha * 0xAA)) << 24);
		Draw.centered(g, font, p.main(), w / 2f, y, a | (p.color() & 0xFFFFFF), scale);
		if (!p.sub().isEmpty()) Draw.centered(g, font, p.sub(), w / 2f, y + font.lineHeight * scale + 4, a | 0xFFFFFF, 1.5f);
	}
}
