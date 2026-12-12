package amaguri.zenbumori;

import amaguri.zenbumori.net.EffectPayload;
import amaguri.zenbumori.net.StatePayload;
import amaguri.zenbumori.net.TelopPayload;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;

/**
 * 進行役（サーバー）。今の章・フラグ・ヒロインの名前・代表者・目標表示を持つ。
 * 章の処理は各担当が register で登録した ChapterLogic。章を進めるのは担当が advance を呼ぶ。
 */
public final class Director {
	private static final Map<Chapter, ChapterLogic> LOGIC = new EnumMap<>(Chapter.class);
	private static MinecraftServer server;
	private static String objective = "";
	/** 章に入ってからの tick 数（goto でも 0 に戻る）。 */
	private static long chapterTicks = 0;
	private static long serverTicks = 0;

	private Director() {}

	public static void register(Chapter chapter, ChapterLogic logic) {
		LOGIC.put(chapter, logic);
	}

	static void init() {
		ServerLifecycleEvents.SERVER_STARTED.register(s -> {
			server = s;
			objective = "";
			chapterTicks = 0;
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(s -> server = null);
		ServerTickEvents.END_SERVER_TICK.register(Director::tick);
		ServerPlayConnectionEvents.JOIN.register((handler, sender, s) -> s.execute(() -> onJoin(handler.getPlayer())));
	}

	public static MinecraftServer server() {
		return server;
	}

	private static void tick(MinecraftServer s) {
		serverTicks++;
		chapterTicks++;
		ChapterLogic l = LOGIC.get(chapter(s));
		if (l != null) {
			try {
				l.tick(s);
			} catch (Exception e) {
				Zenbumori.LOGGER.error("chapter tick failed: {}", chapter(s), e);
			}
		}
	}

	private static void onJoin(ServerPlayer p) {
		MinecraftServer s = p.level().getServer();
		ServerPlayNetworking.send(p, statePayload(s));
		Chapter c = chapter(s);
		if (c == Chapter.IDLE) {
			if (Stage.isBuilt(s)) Stage.tp(p, "farm.spawn");
			p.setGameMode(GameType.ADVENTURE);
			return;
		}
		ChapterLogic l = LOGIC.get(c);
		if (l != null) {
			try {
				l.join(p);
			} catch (Exception e) {
				Zenbumori.LOGGER.error("chapter join failed: {}", c, e);
			}
		}
	}

	// ---------- 章 ----------

	public static Chapter chapter(MinecraftServer s) {
		Chapter c = Chapter.byName(ZenbuState.get(s).chapter);
		return c == null ? Chapter.IDLE : c;
	}

	/** 次の章へ。 */
	public static void advance(MinecraftServer s) {
		goTo(s, chapter(s).next());
	}

	/** 指定の章へ（今の章の exit → 切替 → 新しい章の enter）。画面ゲーム・入力待ちは全部閉じる。 */
	public static void goTo(MinecraftServer s, Chapter next) {
		Chapter cur = chapter(s);
		ChapterLogic old = LOGIC.get(cur);
		ScreenGames.cancelAll(s);
		Prompts.cancelAll();
		if (old != null) {
			try {
				old.exit(s);
			} catch (Exception e) {
				Zenbumori.LOGGER.error("chapter exit failed: {}", cur, e);
			}
		}
		ZenbuState st = ZenbuState.get(s);
		st.chapter = next.name();
		st.setDirty();
		chapterTicks = 0;
		objective = "";
		Zenbumori.LOGGER.info("chapter {} -> {}", cur, next);
		syncAll(s);
		ChapterLogic l = LOGIC.get(next);
		if (l != null) {
			try {
				l.enter(s);
			} catch (Exception e) {
				Zenbumori.LOGGER.error("chapter enter failed: {}", next, e);
			}
		}
	}

	/** 章に入ってからの tick 数。 */
	public static long chapterTicks() {
		return chapterTicks;
	}

	/** サーバー起動からの tick 数（間隔の判定に使う。player.tickCount は使わない）。 */
	public static long serverTicks() {
		return serverTicks;
	}

	// ---------- フラグ・文字列（保存される。キーは「担当名.名前」） ----------

	public static int flag(MinecraftServer s, String key) {
		return ZenbuState.get(s).flags.getOrDefault(key, 0);
	}

	public static void setFlag(MinecraftServer s, String key, int value) {
		ZenbuState st = ZenbuState.get(s);
		st.flags.put(key, value);
		st.setDirty();
	}

	public static int addFlag(MinecraftServer s, String key, int delta) {
		int v = flag(s, key) + delta;
		setFlag(s, key, v);
		return v;
	}

	public static String text(MinecraftServer s, String key) {
		return ZenbuState.get(s).texts.getOrDefault(key, "");
	}

	public static void setText(MinecraftServer s, String key, String value) {
		ZenbuState st = ZenbuState.get(s);
		st.texts.put(key, value);
		st.setDirty();
	}

	/** /zenbu reset 用：章・フラグ・名前を消す（マップは残す）。 */
	static void resetAll(MinecraftServer s) {
		goTo(s, Chapter.IDLE);
		ZenbuState st = ZenbuState.get(s);
		st.flags.clear();
		st.texts.clear();
		st.heroineName = "";
		st.setDirty();
		syncAll(s);
	}

	// ---------- ヒロインの名前 ----------

	/** 孵化の時に代表者がつけた名前（まだなら「たまご」）。 */
	public static String heroineName(MinecraftServer s) {
		String n = ZenbuState.get(s).heroineName;
		return n == null || n.isBlank() ? "たまご" : n;
	}

	public static void setHeroineName(MinecraftServer s, String name) {
		ZenbuState st = ZenbuState.get(s);
		st.heroineName = name;
		st.setDirty();
		syncAll(s);
	}

	// ---------- プレイヤー ----------

	/** 参加者全員（ステージ以外にいる人も含む）。 */
	public static List<ServerPlayer> party(MinecraftServer s) {
		return new ArrayList<>(s.getPlayerList().getPlayers());
	}

	/**
	 * 代表者（画面ゲームを操作する人）。決めた人がいなければ最初のプレイヤー。誰もいなければ null。
	 * 代表者が抜けたら自動で次の人になる。
	 */
	public static ServerPlayer rep(MinecraftServer s) {
		ZenbuState st = ZenbuState.get(s);
		if (!st.rep.isEmpty()) {
			try {
				ServerPlayer p = s.getPlayerList().getPlayer(UUID.fromString(st.rep));
				if (p != null) return p;
			} catch (IllegalArgumentException ignored) {
			}
		}
		List<ServerPlayer> all = s.getPlayerList().getPlayers();
		if (all.isEmpty()) return null;
		ServerPlayer p = all.get(0);
		st.rep = p.getUUID().toString();
		st.setDirty();
		syncAll(s);
		return p;
	}

	public static void setRep(MinecraftServer s, ServerPlayer p) {
		ZenbuState st = ZenbuState.get(s);
		st.rep = p.getUUID().toString();
		st.setDirty();
		syncAll(s);
	}

	/** 全員のゲームモードを変える。 */
	public static void setGameModeAll(MinecraftServer s, GameType type) {
		for (ServerPlayer p : party(s)) p.setGameMode(type);
	}

	// ---------- 画面への表示 ----------

	/** 画面左上の「目標」を変える（全員）。空文字で消す。 */
	public static void objective(MinecraftServer s, String text) {
		objective = text == null ? "" : text;
		syncAll(s);
	}

	public static String objective() {
		return objective;
	}

	/** 画面中央の大きな文字（全員）。color は 0xRRGGBB、ticks は表示時間。 */
	public static void telop(MinecraftServer s, String main, String sub, int color, int ticks) {
		TelopPayload p = new TelopPayload(main, sub == null ? "" : sub, color, ticks);
		for (ServerPlayer pl : party(s)) ServerPlayNetworking.send(pl, p);
	}

	/** 画面効果（全員）。id はクライアントで ClientEffects.register したもの。 */
	public static void effect(MinecraftServer s, String id, String args) {
		EffectPayload p = new EffectPayload(id, args == null ? "" : args);
		for (ServerPlayer pl : party(s)) ServerPlayNetworking.send(pl, p);
	}

	public static void effect(ServerPlayer pl, String id, String args) {
		ServerPlayNetworking.send(pl, new EffectPayload(id, args == null ? "" : args));
	}

	static StatePayload statePayload(MinecraftServer s) {
		ZenbuState st = ZenbuState.get(s);
		return new StatePayload(chapter(s).name(), st.heroineName == null ? "" : st.heroineName, st.rep, objective);
	}

	static void syncAll(MinecraftServer s) {
		StatePayload p = statePayload(s);
		for (ServerPlayer pl : s.getPlayerList().getPlayers()) ServerPlayNetworking.send(pl, p);
	}
}
