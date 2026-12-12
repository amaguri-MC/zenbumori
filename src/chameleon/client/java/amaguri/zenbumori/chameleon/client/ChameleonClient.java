package amaguri.zenbumori.chameleon.client;

import amaguri.zenbumori.chameleon.BlockColorTable;
import amaguri.zenbumori.chameleon.Chameleon;
import amaguri.zenbumori.chameleon.ChameleonNet;
import amaguri.zenbumori.client.Sfx;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.Window;
import java.io.InputStream;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** クライアントの進行（サーバーの State を受けて、視点・お絵描き画面・キー・スポイトを扱う）。 */
public final class ChameleonClient {
	static final String[] POSE_NAMES = {"たつ", "ねる", "すわる", "まえならえ"};

	static int phase = Chameleon.PH_NONE;
	static int left = 0, total = 0, meter = -1, alive = 0, hiders = 0, pose = 0;
	static boolean seen = false;
	static String board = "";
	static long phaseStartMs = 0;
	private static boolean howtoShown = false;
	private static CameraType savedCamera = null;
	private static boolean prevG, prevV, prevC;

	// 画面効果の時刻
	static long foundAtMs = 0;
	static long missAtMs = 0;
	static int missCount = 0;
	static long spoitAtMs = 0;
	static int spoitColor = 0;
	static String spoitName = "";

	private ChameleonClient() {}

	static void onState(ChameleonNet.State s) {
		int old = phase;
		phase = s.phase();
		left = s.left();
		total = s.total();
		meter = s.meter();
		seen = s.seen();
		alive = s.alive();
		hiders = s.hiders();
		pose = s.pose();
		if (!s.board().isEmpty() || phase != Chameleon.PH_RESULT) board = s.board();
		if (old != phase) onPhase(old, phase);
		if (phase == Chameleon.PH_SEEK && seen && meter >= 0) Hints.show("seen", "亡霊に見られてる！ 目が開ききる前に視界から外れるのを待とう");
	}

	private static void onPhase(int old, int now) {
		Minecraft mc = Minecraft.getInstance();
		phaseStartMs = System.currentTimeMillis();
		// 画面を開く・固定する前に、押しっぱなしの移動キーを離す（26.2 の gui.setScreen は離してくれず、
		// 部屋へ歩いて入った時の「前へ」が押されたまま残って勝手に前進し続けた）
		stopMoving();
		if (old == Chameleon.PH_NONE && savedCamera == null) savedCamera = mc.options.getCameraType();
		switch (now) {
			case Chameleon.PH_PREP -> {
				mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
				// 1 回目は遊び方（キーで閉じる→お絵描き）。2 回目からは短い 1 行だけ
				// （遊び方を閉じるまでサーバーは準備の 60 秒を止めて待つ）
				if (!howtoShown) {
					howtoShown = true;
					mc.gui.setScreen(new HowToScreen());
				} else {
					rulesRead();
					Hints.show("retry", "体をぬって隠れよう！ G：お絵かき　V：色をひろう");
					if (mc.gui.screen() == null) mc.gui.setScreen(new PaintScreen());
				}
			}
			case Chameleon.PH_SEEK -> {
				if (mc.gui.screen() instanceof PaintScreen || mc.gui.screen() instanceof HowToScreen) mc.gui.setScreen(null);
				PaintState.flush();
				mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
				Hints.show("seek", "動くと目立つ！ 首を回したりポーズを変えるとバレやすい");
			}
			case Chameleon.PH_NONE -> end();
			default -> {
			}
		}
	}

	/** 遊び方を閉じたことをサーバーへ（全員そろうと準備の 60 秒が始まる）。 */
	static void rulesRead() {
		if (ClientPlayNetworking.canSend(ChameleonNet.Action.TYPE)) ClientPlayNetworking.send(new ChameleonNet.Action(30));
	}

	/** 準備のタイマーが止まっている（遊び方を読んでいる人を待っている）。 */
	static boolean waitingRules() {
		return phase == Chameleon.PH_PREP && meter == -2;
	}

	/** 移動キーを全部離す（押しっぱなしの状態を消す）。 */
	static void stopMoving() {
		KeyMapping.releaseAll();
		holdStill();
	}

	/** 今の tick だけ移動・ジャンプ・ダッシュのキーを押していないことにする。 */
	static void holdStill() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.options == null) return;
		mc.options.keyUp.setDown(false);
		mc.options.keyDown.setDown(false);
		mc.options.keyLeft.setDown(false);
		mc.options.keyRight.setDown(false);
		mc.options.keyJump.setDown(false);
		mc.options.keySprint.setDown(false);
		if (mc.player != null) mc.player.setSprinting(false);
	}

	/** かくれんぼが終わった・切断した：視点・画面・テクスチャを戻す。 */
	static void end() {
		Minecraft mc = Minecraft.getInstance();
		phase = Chameleon.PH_NONE;
		if (mc.gui.screen() instanceof PaintScreen || mc.gui.screen() instanceof HowToScreen) mc.gui.setScreen(null);
		if (savedCamera != null) {
			mc.options.setCameraType(savedCamera);
			savedCamera = null;
		}
		PaintTextures.clear();
		PaintState.reset();
		board = "";
		meter = -1;
	}

	static void onPaint(ChameleonNet.PaintDown p) {
		PaintTextures.apply(p.owner(), p.full(), p.data());
		if (p.owner().equals(PaintState.me())) PaintState.fromServer(PaintTextures.pixels(p.owner()));
	}

	static void tick(Minecraft mc) {
		if (phase == Chameleon.PH_NONE) return;
		if (left > 0 && !waitingRules()) left--;
		PaintState.tick();
		if (mc.player == null) return;
		// 鬼の番で隠れている間は動けない（サーバーも固定する。こちらでも歩く入力を消して前へ滑らないように）
		if (phase == Chameleon.PH_SEEK && meter != -1) holdStill();
		Window w = mc.getWindow();
		boolean free = mc.gui.screen() == null && mc.isWindowActive();
		boolean g = free && InputConstants.isKeyDown(w, InputConstants.KEY_G);
		boolean v = free && InputConstants.isKeyDown(w, InputConstants.KEY_V);
		boolean c = free && InputConstants.isKeyDown(w, InputConstants.KEY_C);
		if (g && !prevG && phase == Chameleon.PH_PREP) {
			mc.gui.setScreen(new PaintScreen());
			Sfx.play("minecraft:ui.button.click", 1.2f);
		}
		if (v && !prevV && phase == Chameleon.PH_PREP) spoit(mc);
		if (c && !prevC && (phase == Chameleon.PH_PREP || (phase == Chameleon.PH_SEEK && meter != -1))) {
			if (ClientPlayNetworking.canSend(ChameleonNet.Action.TYPE)) ClientPlayNetworking.send(new ChameleonNet.Action(10));
			Sfx.play("minecraft:block.wool.place", 1.3f);
		}
		prevG = g;
		prevV = v;
		prevC = c;
	}

	// ---------- スポイト ----------

	/** 視線の先のブロックの色を拾う（24 ブロック先まで）。 */
	static void spoit(Minecraft mc) {
		HitResult hr = mc.player.pick(24.0, 1.0f, false);
		if (!(hr instanceof BlockHitResult bh) || hr.getType() != HitResult.Type.BLOCK) {
			Sfx.play("minecraft:block.note_block.bass", 0.6f);
			return;
		}
		spoitBlock(mc, bh);
	}

	/** そのブロックの面の色をパレットへ（お絵描き画面の右クリックからも）。 */
	static void spoitBlock(Minecraft mc, BlockHitResult bh) {
		if (mc.level == null) return;
		BlockPos pos = bh.getBlockPos();
		BlockState st = mc.level.getBlockState(pos);
		boolean top = bh.getDirection().getAxis() == Direction.Axis.Y;
		int rgb = BlockColorTable.color(BuiltInRegistries.BLOCK.getKey(st.getBlock()).toString(), top);
		if (rgb < 0) rgb = textureAverage(mc, st);
		if (rgb < 0) rgb = st.getMapColor(mc.level, pos).col;
		PaintState.addSpoit(rgb);
		spoitColor = rgb;
		spoitName = st.getBlock().getName().getString();
		spoitAtMs = System.currentTimeMillis();
		Hints.show("spoit", "ひろった色は下のパレットに入るよ。その色で体をぬろう");
		Sfx.play("minecraft:entity.item.pickup", 1.7f);
		Sfx.play("minecraft:block.note_block.chime", 1.5f);
	}

	/** 表に無いブロック（MOD 等）：パーティクルのテクスチャを資源から読んで平均色を出す（色付けも掛ける）。 */
	static int textureAverage(Minecraft mc, BlockState st) {
		try {
			Identifier sprite = mc.getModelManager().getBlockStateModelSet().getParticleMaterial(st).sprite().contents().name();
			Identifier file = Identifier.fromNamespaceAndPath(sprite.getNamespace(), "textures/" + sprite.getPath() + ".png");
			try (InputStream in = mc.getResourceManager().open(file); NativeImage img = NativeImage.read(in)) {
				int w = img.getWidth(), h = Math.min(img.getHeight(), img.getWidth());
				double r = 0, g = 0, b = 0;
				int n = 0;
				for (int y = 0; y < h; y++) {
					for (int x = 0; x < w; x++) {
						int c = img.getPixel(x, y);
						if ((c >>> 24) < 128) continue;
						r += amaguri.zenbumori.chameleon.ColorMath.toLinear((c >> 16) & 255);
						g += amaguri.zenbumori.chameleon.ColorMath.toLinear((c >> 8) & 255);
						b += amaguri.zenbumori.chameleon.ColorMath.toLinear(c & 255);
						n++;
					}
				}
				if (n == 0) return -1;
				double[] lin = {r / n, g / n, b / n};
				try {
					BlockTintSource ts = mc.getBlockColors().getTintSource(st, 0);
					if (ts != null) {
						int t = ts.color(st);
						lin[0] *= amaguri.zenbumori.chameleon.ColorMath.toLinear((t >> 16) & 255);
						lin[1] *= amaguri.zenbumori.chameleon.ColorMath.toLinear((t >> 8) & 255);
						lin[2] *= amaguri.zenbumori.chameleon.ColorMath.toLinear(t & 255);
					}
				} catch (RuntimeException ignored) {
				}
				return amaguri.zenbumori.chameleon.ColorMath.fromLinear(lin);
			}
		} catch (Exception e) {
			return -1;
		}
	}

	static float secondsLeft() {
		return left / 20f;
	}
}
