package amaguri.zenbumori.client;

import amaguri.zenbumori.Zenbumori;
import amaguri.zenbumori.client.game.GameArgs;
import amaguri.zenbumori.client.game.GameRegistry;
import amaguri.zenbumori.client.game.GameSim;
import amaguri.zenbumori.client.game.GameView;
import amaguri.zenbumori.client.game.In;
import amaguri.zenbumori.net.CloseGamePayload;
import amaguri.zenbumori.net.GameInputPayload;
import amaguri.zenbumori.net.GameResultPayload;
import amaguri.zenbumori.net.OpenGamePayload;
import amaguri.zenbumori.net.RepChangePayload;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import java.util.UUID;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;

/**
 * 画面ゲームの進行（クライアント）。代表者は自分のキー入力で sim を進めてサーバーへ送り、
 * 観戦者は届いた入力で同じ sim を進める。チャット等で別の画面が開いても sim は止まらない（代表者の入力は 0）。
 */
public final class GameClient {
	static final class Active {
		int session;
		String gameId;
		GameSim sim;
		GameView view;
		boolean solo;
		UUID rep;
		/** sim を進めた tick 数。 */
		int processed;
		/** 受け取った入力（観戦者）。全履歴。 */
		byte[] received = new byte[1024];
		int receivedLen;
		boolean resultSent;
	}

	static Active active;

	private GameClient() {}

	static void init() {
		ClientPlayNetworking.registerGlobalReceiver(OpenGamePayload.TYPE, (p, ctx) -> open(p));
		ClientPlayNetworking.registerGlobalReceiver(GameInputPayload.TYPE, (p, ctx) -> onInput(p));
		ClientPlayNetworking.registerGlobalReceiver(CloseGamePayload.TYPE, (p, ctx) -> close(p.session()));
		ClientPlayNetworking.registerGlobalReceiver(RepChangePayload.TYPE, (p, ctx) -> repChange(p));
		ClientTickEvents.END_CLIENT_TICK.register(GameClient::tick);
		ClientPlayConnectionEvents.DISCONNECT.register((h, mc) -> mc.execute(() -> {
			if (active != null) {
				active.view.close();
				active = null;
			}
		}));
	}

	/** 今のゲームを自分が操作しているか（観戦なら false）。 */
	public static boolean isRep() {
		Minecraft mc = Minecraft.getInstance();
		return active != null && mc.player != null && mc.player.getUUID().equals(active.rep);
	}

	/** 操作している人の名前（観戦の表示用）。 */
	public static String repName() {
		Minecraft mc = Minecraft.getInstance();
		if (active == null || active.rep == null || mc.getConnection() == null) return "?";
		var info = mc.getConnection().getPlayerInfo(active.rep);
		return info == null ? "?" : info.getProfile().name();
	}

	public static boolean isActive() {
		return active != null;
	}

	public static String activeGameId() {
		return active == null ? null : active.gameId;
	}

	private static void open(OpenGamePayload p) {
		clearLatch();
		GameRegistry.Entry e = GameRegistry.get(p.gameId());
		if (e == null) {
			Zenbumori.LOGGER.error("no screen game registered: {}", p.gameId());
			return;
		}
		if (active != null) active.view.close();
		Active a = new Active();
		a.session = p.session();
		a.gameId = p.gameId();
		a.solo = p.solo();
		a.rep = parse(p.rep());
		a.sim = e.sim().get();
		a.sim.init(p.seed(), GameArgs.decode(p.args()));
		a.view = e.view().apply(a.sim);
		// 途中参加：それまでの入力で一気に追いつく
		byte[] h = p.history();
		for (byte b : h) {
			append(a, b);
			a.sim.tick(b & 0xFF);
			a.processed++;
		}
		active = a;
		Minecraft.getInstance().gui.setScreen(new GameScreen());
	}

	private static UUID parse(String s) {
		try {
			return s == null || s.isEmpty() ? null : UUID.fromString(s);
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	private static void append(Active a, byte b) {
		if (a.receivedLen == a.received.length) a.received = java.util.Arrays.copyOf(a.received, a.received.length * 2);
		a.received[a.receivedLen++] = b;
	}

	private static void onInput(GameInputPayload p) {
		Active a = active;
		if (a == null || a.session != p.session() || isRep()) return;
		if (p.fromTick() != a.receivedLen) return;
		for (byte b : p.inputs()) append(a, b);
	}

	private static void close(int session) {
		Active a = active;
		if (a == null || a.session != session) return;
		a.view.close();
		active = null;
		clearLatch();
		Minecraft mc = Minecraft.getInstance();
		if (mc.gui.screen() instanceof GameScreen) mc.gui.setScreen(null);
	}

	private static void repChange(RepChangePayload p) {
		Active a = active;
		if (a == null || a.session != p.session()) return;
		// 自分に回ってきたら、届いている入力を全部進めてから操作を始める
		while (a.processed < a.receivedLen) {
			a.sim.tick(a.received[a.processed] & 0xFF);
			a.processed++;
		}
		a.rep = parse(p.rep());
		clearLatch();
	}

	private static void tick(Minecraft mc) {
		Active a = active;
		if (a == null || mc.player == null) return;
		if (mc.gui.screen() == null) mc.gui.setScreen(new GameScreen());
		if (isRep()) {
			// ポーズ中（シングルのポーズメニュー）は進めない
			if (mc.isPaused()) return;
			if (a.sim.finished()) {
				if (!a.resultSent) {
					a.resultSent = true;
					ClientPlayNetworking.send(new GameResultPayload(a.session, a.sim.result()));
				}
				return;
			}
			int input = mc.gui.screen() instanceof GameScreen && mc.isWindowActive() ? readKeys(mc.getWindow()) : 0;
			a.sim.tick(input);
			ClientPlayNetworking.send(new GameInputPayload(a.session, a.processed, new byte[] {(byte) input}));
			a.processed++;
			a.view.afterTick();
		} else {
			int backlog = a.receivedLen - a.processed;
			if (backlog <= 0) return;
			int steps = backlog > 6 ? Math.min(backlog, 10) : 1;
			for (int i = 0; i < steps; i++) {
				a.sim.tick(a.received[a.processed] & 0xFF);
				a.processed++;
			}
			if (steps == 1) a.view.afterTick();
		}
	}

	private static boolean down(Window w, int... keys) {
		for (int k : keys) if (InputConstants.isKeyDown(w, k)) return true;
		return false;
	}

	/** tick と tick の間に押してすぐ離したキーも落とさない（20Hz の読み取りの取りこぼし対策）。 */
	private static int latched = 0;

	static void latch(int key) {
		int b = switch (key) {
			case InputConstants.KEY_W, InputConstants.KEY_UP -> In.UP;
			case InputConstants.KEY_S, InputConstants.KEY_DOWN -> In.DOWN;
			case InputConstants.KEY_A, InputConstants.KEY_LEFT -> In.LEFT;
			case InputConstants.KEY_D, InputConstants.KEY_RIGHT -> In.RIGHT;
			case InputConstants.KEY_Z, InputConstants.KEY_SPACE, InputConstants.KEY_RETURN -> In.OK;
			case InputConstants.KEY_X, InputConstants.KEY_BACKSPACE -> In.BACK;
			case InputConstants.KEY_C, InputConstants.KEY_LSHIFT -> In.SUB;
			case InputConstants.KEY_V, InputConstants.KEY_F -> In.SPECIAL;
			default -> 0;
		};
		if (active != null && isRep() && !Minecraft.getInstance().isPaused()) latched |= b;
	}

	/** ゲームを開く・閉じる・代表者が変わる時に呼ぶ（前の押下を次へ持ち越さない）。 */
	static void clearLatch() {
		latched = 0;
	}

	static int readKeys(Window w) {
		int in = latched;
		latched = 0;
		if (down(w, InputConstants.KEY_W, InputConstants.KEY_UP)) in |= In.UP;
		if (down(w, InputConstants.KEY_S, InputConstants.KEY_DOWN)) in |= In.DOWN;
		if (down(w, InputConstants.KEY_A, InputConstants.KEY_LEFT)) in |= In.LEFT;
		if (down(w, InputConstants.KEY_D, InputConstants.KEY_RIGHT)) in |= In.RIGHT;
		if (down(w, InputConstants.KEY_Z, InputConstants.KEY_SPACE, InputConstants.KEY_RETURN)) in |= In.OK;
		if (down(w, InputConstants.KEY_X, InputConstants.KEY_BACKSPACE)) in |= In.BACK;
		if (down(w, InputConstants.KEY_C, InputConstants.KEY_LSHIFT)) in |= In.SUB;
		if (down(w, InputConstants.KEY_V, InputConstants.KEY_F)) in |= In.SPECIAL;
		return in;
	}
}
