package amaguri.zenbumori;

import amaguri.zenbumori.net.CloseGamePayload;
import amaguri.zenbumori.net.GameInputPayload;
import amaguri.zenbumori.net.GameResultPayload;
import amaguri.zenbumori.net.OpenGamePayload;
import amaguri.zenbumori.net.RepChangePayload;
import java.io.ByteArrayOutputStream;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * 画面の中で遊ぶゲーム（サーバー側の管理）。
 * <ul>
 * <li>start: 全員に同じゲームを開く。代表者（Director.rep）だけが操作し、その入力（1tick 1バイト）を全員に配る。
 *   全員が同じ seed・同じ入力で同じ GameSim を進めるので、同じ画面になる（観戦）。途中参加は入力の履歴で追いつく。</li>
 * <li>startSolo: 1人だけに開く（観戦なし。スイカゲーム等）。</li>
 * <li>代表者が抜けたら次の代表者に操作が移る（続きから）。</li>
 * <li>結果は代表者のクライアントが GameSim.result() を送る。cb.done(result) をサーバースレッドで1回だけ呼び、全員の画面を閉じる。</li>
 * </ul>
 * 章が変わる（Director.goTo）と全部閉じる（cb は呼ばない）。
 */
public final class ScreenGames {
	@FunctionalInterface
	public interface Callback {
		/** result は GameSim.result() の文字列。/zenbu skip のときは "skip"。 */
		void done(String result);
	}

	private static final class Session {
		final int id;
		final String gameId;
		final long seed;
		final String args;
		final boolean solo;
		final UUID soloPlayer;
		final Callback cb;
		final ByteArrayOutputStream inputs = new ByteArrayOutputStream();
		UUID rep;

		Session(int id, String gameId, long seed, String args, boolean solo, UUID soloPlayer, Callback cb) {
			this.id = id;
			this.gameId = gameId;
			this.seed = seed;
			this.args = args;
			this.solo = solo;
			this.soloPlayer = soloPlayer;
			this.cb = cb;
		}
	}

	private static final java.util.List<java.util.function.BooleanSupplier> SKIP_HANDLERS = new java.util.ArrayList<>();

	/** 画面ゲームが開いていない時の /zenbu skip を受ける（ワールドの中の段階など）。true で処理済み。 */
	public static void addSkipHandler(java.util.function.BooleanSupplier h) {
		SKIP_HANDLERS.add(h);
	}

	private static final Map<Integer, Session> SESSIONS = new LinkedHashMap<>();
	private static int nextId = 1;

	private ScreenGames() {}

	static void init() {
		ServerPlayNetworking.registerGlobalReceiver(GameInputPayload.TYPE, (p, ctx) -> onInput(ctx.player(), p));
		ServerPlayNetworking.registerGlobalReceiver(GameResultPayload.TYPE, (p, ctx) -> onResult(ctx.player(), p));
		ServerPlayConnectionEvents.JOIN.register((h, sender, s) -> s.execute(() -> onJoin(h.getPlayer())));
		ServerTickEvents.END_SERVER_TICK.register(ScreenGames::checkReps);
	}

	/** 全員に開く。args は "key=value" の Map（GameSim.init に渡る）。戻り値はセッション番号。 */
	public static int start(MinecraftServer s, String gameId, Map<String, String> args, Callback cb) {
		ServerPlayer rep = Director.rep(s);
		Session ss = new Session(nextId++, gameId, ThreadLocalRandom.current().nextLong(), encode(args), false, null, cb);
		ss.rep = rep == null ? null : rep.getUUID();
		SESSIONS.put(ss.id, ss);
		for (ServerPlayer p : Director.party(s)) send(p, ss);
		Zenbumori.LOGGER.info("screen game {} #{} started (rep {})", gameId, ss.id, rep == null ? "-" : rep.getName().getString());
		return ss.id;
	}

	/** ノベルを開く（name・player を自動で入れる）。extra は台本の変数（null 可）。 */
	public static int novel(MinecraftServer s, String script, Map<String, String> extra, Callback cb) {
		Map<String, String> a = new java.util.LinkedHashMap<>();
		if (extra != null) a.putAll(extra);
		a.put("script", script);
		a.put("name", Director.heroineName(s));
		ServerPlayer rep = Director.rep(s);
		a.put("player", rep == null ? "あなた" : rep.getName().getString());
		return start(s, "novel", a, cb);
	}

	/** 1人だけに開く（観戦なし）。 */
	public static int startSolo(ServerPlayer player, String gameId, Map<String, String> args, Callback cb) {
		Session ss = new Session(nextId++, gameId, ThreadLocalRandom.current().nextLong(), encode(args), true, player.getUUID(), cb);
		ss.rep = player.getUUID();
		SESSIONS.put(ss.id, ss);
		send(player, ss);
		return ss.id;
	}

	/** そのゲームが開いているか。 */
	public static boolean isRunning(String gameId) {
		for (Session s : SESSIONS.values()) if (s.gameId.equals(gameId)) return true;
		return false;
	}

	public static boolean isRunningFor(ServerPlayer p, String gameId) {
		for (Session s : SESSIONS.values())
			if (s.gameId.equals(gameId) && (!s.solo || p.getUUID().equals(s.soloPlayer))) return true;
		return false;
	}

	/** 全部閉じる（cb は呼ばない）。 */
	public static void cancelAll(MinecraftServer s) {
		for (Session ss : SESSIONS.values()) closeFor(s, ss);
		SESSIONS.clear();
	}

	/** 開いているゲームを結果 "skip" で終わらせる（/zenbu skip）。 */
	public static boolean skip(MinecraftServer s) {
		if (SESSIONS.isEmpty()) {
			for (java.util.function.BooleanSupplier h : SKIP_HANDLERS) if (h.getAsBoolean()) return true;
			return false;
		}
		Session ss = SESSIONS.values().iterator().next();
		finish(s, ss, "skip");
		return true;
	}

	private static void send(ServerPlayer p, Session ss) {
		ServerPlayNetworking.send(p, new OpenGamePayload(ss.id, ss.gameId, ss.seed, ss.args,
			ss.rep == null ? "" : ss.rep.toString(), ss.solo, ss.inputs.toByteArray()));
	}

	private static void onJoin(ServerPlayer p) {
		for (Session ss : SESSIONS.values()) {
			if (ss.solo) continue;
			send(p, ss);
		}
	}

	private static void onInput(ServerPlayer from, GameInputPayload p) {
		Session ss = SESSIONS.get(p.session());
		if (ss == null || ss.rep == null || !ss.rep.equals(from.getUUID())) return;
		if (p.fromTick() != ss.inputs.size()) return; // 重複・飛びは捨てる（代表者側は順番に送る）
		ss.inputs.write(p.inputs(), 0, p.inputs().length);
		if (ss.solo) return;
		MinecraftServer s = from.level().getServer();
		for (ServerPlayer pl : s.getPlayerList().getPlayers()) {
			if (pl == from) continue;
			ServerPlayNetworking.send(pl, p);
		}
	}

	private static void onResult(ServerPlayer from, GameResultPayload p) {
		Session ss = SESSIONS.get(p.session());
		if (ss == null || ss.rep == null || !ss.rep.equals(from.getUUID())) return;
		finish(from.level().getServer(), ss, p.result());
	}

	private static void finish(MinecraftServer s, Session ss, String result) {
		if (SESSIONS.remove(ss.id) == null) return;
		closeFor(s, ss);
		Zenbumori.LOGGER.info("screen game {} #{} result: {}", ss.gameId, ss.id, result);
		try {
			ss.cb.done(result);
		} catch (Exception e) {
			Zenbumori.LOGGER.error("screen game callback failed: {}", ss.gameId, e);
		}
	}

	private static void closeFor(MinecraftServer s, Session ss) {
		CloseGamePayload c = new CloseGamePayload(ss.id);
		for (ServerPlayer pl : s.getPlayerList().getPlayers()) ServerPlayNetworking.send(pl, c);
	}

	/** 代表者が抜けたセッションは次の代表者へ。ソロは本人がいなければ捨てる。 */
	private static void checkReps(MinecraftServer s) {
		if (SESSIONS.isEmpty() || Director.serverTicks() % 10 != 0) return;
		Iterator<Session> it = SESSIONS.values().iterator();
		while (it.hasNext()) {
			Session ss = it.next();
			if (ss.rep != null && s.getPlayerList().getPlayer(ss.rep) != null) continue;
			if (ss.solo) {
				it.remove();
				continue;
			}
			ServerPlayer nr = Director.rep(s);
			if (nr == null) continue;
			ss.rep = nr.getUUID();
			RepChangePayload rc = new RepChangePayload(ss.id, ss.rep.toString());
			for (ServerPlayer pl : s.getPlayerList().getPlayers()) ServerPlayNetworking.send(pl, rc);
		}
	}

	/** 引数の書式：1行に key=value（クライアントの GameArgs.decode と対）。 */
	public static String encode(Map<String, String> args) {
		if (args == null || args.isEmpty()) return "";
		StringBuilder b = new StringBuilder();
		for (Map.Entry<String, String> e : args.entrySet()) {
			b.append(e.getKey()).append('=').append(e.getValue().replace('\n', ' ')).append('\n');
		}
		return b.toString();
	}

	public static Map<String, String> decode(String s) {
		Map<String, String> m = new HashMap<>();
		if (s == null) return m;
		for (String line : s.split("\n")) {
			int i = line.indexOf('=');
			if (i > 0) m.put(line.substring(0, i), line.substring(i + 1));
		}
		return m;
	}
}
