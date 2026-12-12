package amaguri.zenbumori.chameleon;

import amaguri.zenbumori.ActorEntity;
import amaguri.zenbumori.Actors;
import amaguri.zenbumori.Chapter;
import amaguri.zenbumori.Director;
import amaguri.zenbumori.Stage;
import amaguri.zenbumori.Zenbumori;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/**
 * 擬態かくれんぼ（horror が呼ぶ）。全員を隠れ部屋へ → 前口上 → 準備 60 秒 → 鬼 60 秒 → 結果発表 8 秒 → done.accept("end")。
 * 体：準備に入ると各プレイヤーは透明になり、その場に真っ白なマネキン（skin "paint:<UUID>", tag chameleon.body）が立つ。
 * 塗り：クライアントのお絵描き画面から差分（PaintCodec）が届き、サーバーが覚えて他の全員へ配る（途中参加には全量）。
 * 判定：霊（chameleon.ghost）の目線から Judge の式で目立ち度を足し、1.0 で「みーつけた！」。
 */
public final class Chameleon {
	public static final int PH_NONE = 0, PH_INTRO = 1, PH_PREP = 2, PH_SEEK = 3, PH_RESULT = 4;
	static final int INTRO_T = 70, PREP_T = 1200, SEEK_T = 1200, RESULT_T = 160;
	static final int SPOT_PAUSE = 40, FOUND_PAUSE = 34;
	static final double GHOST_SPEED = 0.11;
	static final String TAG_BODY = "chameleon.body", TAG_GHOST = "chameleon.ghost";
	/** 鬼は館にもともと棲む幽霊（ヒロインとは別人）。 */
	static final String GHOST_SKIN = "ghost", GHOST_NAME = "館の亡霊";
	/** 隠れている印（プレイヤーの実体タグ。落ちて戻った時の後片付けに使う）。 */
	static final String PLAYER_TAG = "zenbumori_chameleon";
	static final Identifier MOD_SPEED = Zenbumori.id("chameleon_freeze_speed");
	static final Identifier MOD_JUMP = Zenbumori.id("chameleon_freeze_jump");
	/** 背後に何も無いとき（暗い館の奥）の色。 */
	static final int DARK = 0x0E0C12;
	/** 帯ごとの重み（頭・胴と腕・脚）。 */
	static final double[] BAND_W = {1.0, 2.0, 1.5};

	private static MinecraftServer server;
	private static Consumer<String> done;
	private static int phase = PH_NONE;
	private static int ticks = 0;
	private static int foundCount = 0;
	private static int allFoundAt = -1;
	private static String board = "";
	/** 遊び方をまだ閉じていない人（全員閉じるまで準備の 60 秒を止める。放置対策で最長 RULES_MAX）。 */
	private static final java.util.Set<UUID> READING = new java.util.HashSet<>();
	private static int rulesWait = 0;
	static final int RULES_MAX = 2400;
	private static final Map<UUID, Hider> HIDERS = new LinkedHashMap<>();
	private static final Map<UUID, int[]> PAINTS = new LinkedHashMap<>();

	// 霊
	private static ActorEntity ghost;
	private static Vec3 gpos;
	private static float gyaw, ghead, sweepBase;
	private static int spotIdx, gpause, gpauseLen;
	private static UUID chasing;
	private static List<Vec3> spots = List.of();

	static final class Hider {
		final UUID id;
		String name;
		int misses;
		int foundOrder;
		int foundLeft;
		double meter;
		boolean seen;
		int pose = ActorEntity.POSE_STAND;
		/** お絵描き画面を開いている（立ちポーズで向きを止める＝カメラが回って塗れる）。 */
		boolean painting;
		int poseChangedTick = -1000;
		Vec3 anchor;
		Vec3 lastPos;
		float lastHead;
		double[][] faceAvg = BodyNet.faceAverages(BodyNet.blank());
		ActorEntity body;

		Hider(UUID id, String name) {
			this.id = id;
			this.name = name;
		}

		boolean found() {
			return foundOrder > 0;
		}
	}

	private Chameleon() {}

	// ================= 契約 API =================

	/** 全員を隠れ部屋へ移し、準備 60 秒→鬼 60 秒→結果発表。終わったら done.accept("end")。 */
	public static void start(MinecraftServer s, Consumer<String> done) {
		if (phase != PH_NONE) stop(s);
		server = s;
		Chameleon.done = done;
		HIDERS.clear();
		PAINTS.clear();
		foundCount = 0;
		allFoundAt = -1;
		board = "";
		Actors.removeTag(s, "chameleon.");
		setPhase(PH_INTRO);
		Stage.tpAll(s, "mansion.hide_room");
		Director.telop(s, "かくれんぼしましょ…", GHOST_NAME + "「みつけたら……のろってあげる」", 0xD8D0FF, 80);
		sfxAll("minecraft:entity.vex.ambient", 0.5f);
		sfxAll("minecraft:ambient.cave", 0.8f);
		Director.objective(s, "擬態かくれんぼ：亡霊に見つからずに隠れきろう");
		Zenbumori.LOGGER.info("chameleon: start ({} players)", Director.party(s).size());
	}

	/** 即終了・後片付け（done は呼ばない）。 */
	public static void stop(MinecraftServer s) {
		if (phase == PH_NONE) return;
		if (server == null) server = s;
		done = null;
		cleanup(false);
		Zenbumori.LOGGER.info("chameleon: stopped");
	}

	/** /zenbu skip：実行中ならすぐ終えて done を呼ぶ。 */
	public static boolean skipNow() {
		if (done == null && !isRunning()) return false;
		finish();
		return true;
	}

	public static boolean isRunning() {
		return phase != PH_NONE;
	}

	// ================= 進行 =================

	static void tick(MinecraftServer s) {
		if (phase == PH_NONE || s != server) return;
		if (Director.chapter(s) != Chapter.HORROR) {
			// 章が変わった（horror が stop を呼び忘れても残さない）
			stop(s);
			return;
		}
		ticks++;
		switch (phase) {
			case PH_INTRO -> {
				if (ticks >= INTRO_T) beginPrep();
			}
			case PH_PREP -> {
				if (waitingRules()) {
					// 遊び方を読んでいる間は準備のタイマーを止める
					ticks = 0;
					rulesWait++;
					tickPrep();
					if (rulesWait % 10 == 0) sendStateAll();
					return;
				}
				tickPrep();
				int left = PREP_T - ticks;
				if (left == 200) sfxAll("minecraft:block.note_block.bell", 0.8f);
				if (left > 0 && left <= 100 && left % 20 == 0) sfxAll("minecraft:block.note_block.hat", 1.4f);
				if (ticks >= PREP_T) beginSeek();
			}
			case PH_SEEK -> {
				tickSeek();
				if (ticks >= SEEK_T || (allFoundAt >= 0 && ticks - allFoundAt >= 50)) beginResult();
			}
			case PH_RESULT -> {
				if (ticks >= RESULT_T) finish();
			}
			default -> {
			}
		}
		if (phase != PH_NONE && ticks % 10 == 0) sendStateAll();
	}

	/** まだ遊び方を読んでいる人がいるか（落ちた人は待たない）。 */
	private static boolean waitingRules() {
		if (READING.isEmpty() || rulesWait >= RULES_MAX) {
			READING.clear();
			return false;
		}
		READING.removeIf(id -> server.getPlayerList().getPlayer(id) == null);
		return !READING.isEmpty();
	}

	private static void setPhase(int p) {
		phase = p;
		ticks = 0;
		sendStateAll();
	}

	private static void beginPrep() {
		MinecraftServer s = server;
		for (ServerPlayer p : Director.party(s)) addHider(p);
		READING.clear();
		for (ServerPlayer p : Director.party(s)) READING.add(p.getUUID());
		rulesWait = 0;
		setPhase(PH_PREP);
		Director.telop(s, "じゅんび 60びょう", "からだに色をぬって、へやにとけこもう！", 0xFFE04A, 70);
		Director.objective(s, "体をまわりの色にぬって、部屋のどこかに隠れよう（G：お絵かき　V：色をひろう　C：ポーズ）");
		sfxAll("minecraft:entity.player.levelup", 1.4f);
	}

	private static void beginSeek() {
		MinecraftServer s = server;
		ServerLevel lv = Stage.level(s);
		for (Hider h : HIDERS.values()) {
			ServerPlayer p = s.getPlayerList().getPlayer(h.id);
			ActorEntity b = ensureBody(h, p);
			h.painting = false;
			if (b != null) b.setActorPose(h.pose);
			if (b != null) {
				h.lastPos = b.position();
				h.lastHead = b.getYHeadRot();
			}
			if (p != null) {
				h.anchor = p.position();
				freeze(p, true);
			} else if (b != null) {
				h.anchor = b.position();
			}
		}
		spots = loadSpots();
		Stage.Point room = Stage.point("mansion.hide_room");
		gpos = spots.isEmpty() ? room.pos() : spots.get(0);
		gyaw = room.yaw();
		ghead = gyaw;
		spotIdx = spots.size() > 1 ? 1 : 0;
		gpause = 0;
		gpauseLen = SPOT_PAUSE;
		chasing = null;
		if (lv != null) {
			ghost = Actors.spawn(lv, gpos, gyaw, GHOST_SKIN, GHOST_NAME, TAG_GHOST);
			if (ghost != null) {
				ghost.setNoAi(true);
				ghost.setNoGravity(true);
				ghost.say("もういいかい…？", 60);
			}
		}
		setPhase(PH_SEEK);
		Director.telop(s, "もういいかい…？", GHOST_NAME + "が探しにくる！　うごかないで…", 0xFF5A6E, 70);
		Director.objective(s, "館の亡霊に見つからないよう、うごかずにやりすごそう");
		sfxAll("minecraft:entity.ghast.warn", 0.6f);
		sfxAll("minecraft:entity.elder_guardian.curse", 1.2f);
	}

	private static void beginResult() {
		MinecraftServer s = server;
		List<Hider> list = new ArrayList<>(HIDERS.values());
		list.sort((a, b) -> {
			if (a.found() != b.found()) return a.found() ? 1 : -1;
			if (a.found() && a.foundOrder != b.foundOrder) return Integer.compare(b.foundOrder, a.foundOrder);
			return Integer.compare(b.misses, a.misses);
		});
		StringBuilder sb = new StringBuilder();
		for (Hider h : list) {
			if (sb.length() > 0) sb.append('\n');
			sb.append(h.name.replace('\t', ' ').replace('\n', ' ')).append('\t').append(h.misses).append('\t').append(h.foundOrder).append('\t').append(h.foundLeft);
		}
		board = sb.toString();
		if (ghost != null) ghost.say("また……あそぼうね", 120);
		setPhase(PH_RESULT);
		Director.objective(s, "");
		sfxAll("minecraft:ui.toast.challenge_complete", 1.0f);
	}

	private static void finish() {
		Consumer<String> cb = done;
		done = null;
		cleanup(true);
		Zenbumori.LOGGER.info("chameleon: finished");
		if (cb != null) {
			try {
				cb.accept("end");
			} catch (Exception e) {
				Zenbumori.LOGGER.error("chameleon: done callback failed", e);
			}
		}
	}

	/** 見た目・透明化・固定・マネキン・霊を全部戻す。 */
	private static void cleanup(boolean tpBack) {
		MinecraftServer s = server;
		phase = PH_NONE;
		ticks = 0;
		if (s != null) {
			Actors.removeTag(s, "chameleon.");
			for (ServerPlayer p : Director.party(s)) restore(p);
			ChameleonNet.State st = new ChameleonNet.State(PH_NONE, 0, 0, -1, false, 0, 0, 0, "");
			for (ServerPlayer p : Director.party(s)) ServerPlayNetworking.send(p, st);
			if (tpBack) Stage.tpAll(s, "mansion.hide_room");
			Director.objective(s, "");
		}
		HIDERS.clear();
		PAINTS.clear();
		READING.clear();
		ghost = null;
		chasing = null;
		board = "";
	}

	// ================= 隠れる人 =================

	private static Hider addHider(ServerPlayer p) {
		Hider h = HIDERS.get(p.getUUID());
		if (h == null) {
			h = new Hider(p.getUUID(), p.getPlainTextName());
			HIDERS.put(p.getUUID(), h);
		}
		PAINTS.putIfAbsent(p.getUUID(), BodyNet.blank());
		h.faceAvg = BodyNet.faceAverages(PAINTS.get(p.getUUID()));
		hide(p);
		ensureBody(h, p);
		// 他の人の今の塗りを全部送る（自分のは真っ白から）
		sendAllPaints(p);
		return h;
	}

	/** マネキンが無ければ出す（プレイヤーがいればその場所、いなければ前の場所）。 */
	private static ActorEntity ensureBody(Hider h, ServerPlayer p) {
		if (h.body != null && h.body.isAlive() && !h.body.isRemoved()) return h.body;
		h.body = null;
		for (ActorEntity a : Actors.find(server, TAG_BODY)) {
			if (h.id.equals(a.owner())) {
				h.body = a;
				return a;
			}
		}
		ServerLevel lv = Stage.level(server);
		if (lv == null) return null;
		Vec3 pos = p != null ? p.position() : (h.anchor != null ? h.anchor : Stage.point("mansion.hide_room").pos());
		float yaw = p != null ? p.getYRot() : 0f;
		ActorEntity a = Actors.spawn(lv, pos, yaw, "paint:" + h.id, null, TAG_BODY);
		if (a == null) return null;
		a.setOwner(h.id);
		a.setNoAi(true);
		a.setActorPose(h.pose);
		h.body = a;
		return a;
	}

	private static void hide(ServerPlayer p) {
		p.addTag(PLAYER_TAG);
		if (!p.hasEffect(MobEffects.INVISIBILITY)) p.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, -1, 0, false, false, false));
	}

	private static void freeze(ServerPlayer p, boolean on) {
		AttributeInstance speed = p.getAttribute(Attributes.MOVEMENT_SPEED);
		AttributeInstance jump = p.getAttribute(Attributes.JUMP_STRENGTH);
		if (on) {
			if (speed != null) speed.addOrUpdateTransientModifier(new AttributeModifier(MOD_SPEED, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
			if (jump != null) jump.addOrUpdateTransientModifier(new AttributeModifier(MOD_JUMP, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		} else {
			if (speed != null) speed.removeModifier(MOD_SPEED);
			if (jump != null) jump.removeModifier(MOD_JUMP);
		}
	}

	/** 透明化・固定を戻す（このゲームで付けた人だけ）。 */
	static void restore(ServerPlayer p) {
		freeze(p, false);
		if (p.entityTags().contains(PLAYER_TAG)) {
			p.removeEffect(MobEffects.INVISIBILITY);
			p.removeTag(PLAYER_TAG);
		}
	}

	private static void tickPrep() {
		MinecraftServer s = server;
		Vec3 room = Stage.point("mansion.hide_room").pos();
		for (Hider h : HIDERS.values()) {
			ServerPlayer p = s.getPlayerList().getPlayer(h.id);
			if (p == null) continue;
			ActorEntity b = ensureBody(h, p);
			if (ticks % 20 == 0) hide(p);
			// 部屋から出すぎたら戻す
			if (p.level() == Stage.level(s) && p.position().subtract(room).horizontalDistance() > 16) Stage.tp(p, "mansion.hide_room");
			if (b != null) {
				if (h.painting) {
					// 塗っている間：向きはそのまま・立ちポーズ・首はまっすぐ（クリックした所に塗れるように）
					float yaw = b.getYRot();
					b.snapTo(p.getX(), p.getY(), p.getZ(), yaw, 0f);
					b.setYBodyRot(yaw);
					b.setYHeadRot(yaw);
					if (b.actorPose() != ActorEntity.POSE_STAND) b.setActorPose(ActorEntity.POSE_STAND);
				} else {
					b.snapTo(p.getX(), p.getY(), p.getZ(), p.getYRot(), 0f);
					b.setYBodyRot(p.getYRot());
					b.setYHeadRot(h.pose == ActorEntity.POSE_LYING ? p.getYRot() : p.getYHeadRot());
					if (b.actorPose() != h.pose) b.setActorPose(h.pose);
				}
			}
		}
	}

	private static void tickSeek() {
		MinecraftServer s = server;
		for (Hider h : HIDERS.values()) {
			ServerPlayer p = s.getPlayerList().getPlayer(h.id);
			ActorEntity b = ensureBody(h, p);
			if (p == null || h.found()) continue;
			if (ticks % 20 == 0) hide(p);
			// その場に固定（視点は動かせる）
			if (h.anchor != null) {
				double dx = p.getX() - h.anchor.x, dz = p.getZ() - h.anchor.z;
				if (dx * dx + dz * dz > 0.25 * 0.25 || p.getY() > h.anchor.y + 0.6) {
					p.teleportTo(Stage.level(s), h.anchor.x, h.anchor.y, h.anchor.z, EnumSet.of(Relative.X_ROT, Relative.Y_ROT), 0f, 0f, true);
				}
			}
			// 首だけはプレイヤーの視線に付いていく（動かすと目立つ）
			if (b != null && h.pose != ActorEntity.POSE_LYING) {
				float body = b.getYRot();
				float d = (float) Math.max(-70, Math.min(70, Judge.angleDiff(p.getYHeadRot(), body)));
				b.setYHeadRot(body + d);
			}
		}
		tickGhost();
		if (ticks % Judge.CHECK == 0) look();
		if (ticks % 160 == 80 && ghost != null) {
			String[] lines = {"どこかな……", "ふふふ……", "みえてるよ……", "においがする……", "そこかなぁ？", "でておいで……"};
			ghost.say(lines[(ticks / 160) % lines.length], 50);
			sfxAll("minecraft:entity.vex.ambient", 0.45f);
		}
	}

	// ================= 霊 =================

	private static List<Vec3> loadSpots() {
		List<Vec3> out = new ArrayList<>();
		for (Stage.Point p : Stage.points("mansion.hide_spots")) out.add(p.pos());
		if (out.size() >= 2) return out;
		// 地点が無い（map 統合前）：部屋の中心のまわり半径 5 の六角形
		Vec3 c = Stage.point("mansion.hide_room").pos();
		out.clear();
		for (int i = 0; i < 6; i++) {
			double a = Math.PI / 3 * i;
			out.add(new Vec3(c.x + 5 * Math.cos(a), c.y, c.z + 5 * Math.sin(a)));
		}
		return out;
	}

	private static void tickGhost() {
		if (ghost == null || ghost.isRemoved()) {
			ServerLevel lv = Stage.level(server);
			if (lv == null || gpos == null) return;
			ghost = Actors.spawn(lv, gpos, gyaw, GHOST_SKIN, GHOST_NAME, TAG_GHOST);
			if (ghost == null) return;
			ghost.setNoAi(true);
			ghost.setNoGravity(true);
		}
		if (chasing != null) {
			Hider h = HIDERS.get(chasing);
			ActorEntity b = h == null ? null : h.body;
			if (b == null || b.isRemoved()) {
				chasing = null;
			} else {
				Vec3 t = b.position();
				Vec3 d = t.subtract(gpos);
				if (d.horizontalDistance() < 1.4) {
					sweepBase = yawTo(d);
					gyaw = sweepBase;
					startPause(FOUND_PAUSE);
					ghost.say("みーつけた！", 40);
					chasing = null;
					spotIdx = nearestSpot();
				} else {
					moveToward(t);
				}
			}
		} else if (gpause > 0) {
			gpause--;
			ghead = sweepBase + 80f * (float) Math.sin((gpauseLen - gpause) * 2 * Math.PI / gpauseLen);
		} else if (!spots.isEmpty()) {
			Vec3 t = spots.get(spotIdx % spots.size());
			if (t.subtract(gpos).length() < GHOST_SPEED + 0.01) {
				gpos = t;
				sweepBase = gyaw;
				startPause(SPOT_PAUSE);
				spotIdx = (spotIdx + 1) % spots.size();
			} else {
				moveToward(t);
			}
		}
		ghost.snapTo(gpos.x, gpos.y, gpos.z, gyaw, 0f);
		ghost.setYBodyRot(gyaw);
		ghost.setYHeadRot(ghead);
	}

	private static void startPause(int len) {
		gpause = len;
		gpauseLen = len;
	}

	private static void moveToward(Vec3 t) {
		Vec3 d = t.subtract(gpos);
		double len = d.length();
		if (len < 1e-6) return;
		double step = Math.min(len, GHOST_SPEED);
		gpos = gpos.add(d.scale(step / len));
		if (d.horizontalDistance() > 1e-4) gyaw = yawTo(d);
		ghead = gyaw + 45f * (float) Math.sin(ticks * 0.12);
	}

	private static float yawTo(Vec3 d) {
		return (float) Math.toDegrees(Math.atan2(-d.x, d.z));
	}

	private static int nearestSpot() {
		int best = 0;
		double bd = Double.MAX_VALUE;
		for (int i = 0; i < spots.size(); i++) {
			double d = spots.get(i).distanceTo(gpos);
			if (d < bd) {
				bd = d;
				best = i;
			}
		}
		return spots.isEmpty() ? 0 : (best + 1) % spots.size();
	}

	// ================= 判定 =================

	/** 霊の目線で 1 回確認する（CHECK tick ごと）。 */
	private static void look() {
		if (ghost == null || gpos == null) return;
		ServerLevel lv = Stage.level(server);
		if (lv == null) return;
		Vec3 eye = gpos.add(0, 1.6, 0);
		double hr = Math.toRadians(ghead);
		double lookX = -Math.sin(hr), lookZ = Math.cos(hr);
		for (Hider h : HIDERS.values()) {
			if (h.found()) continue;
			ActorEntity b = h.body;
			if (b == null || b.isRemoved()) continue;
			float headTurn = (float) Judge.angleDiff(b.getYHeadRot(), h.lastHead);
			double moved = h.lastPos == null ? 0 : b.position().subtract(h.lastPos).horizontalDistance();
			h.lastHead = b.getYHeadRot();
			h.lastPos = b.position();
			boolean poseChanged = ticks - h.poseChangedTick <= Judge.CHECK;

			Vec3[] pts = bandPoints(b, h.pose);
			Vec3 c = pts[1].subtract(eye);
			double dist = c.length();
			double sumDE = 0, sumW = 0;
			if (Judge.inCone(c.x, c.y, c.z, lookX, lookZ)) {
				float yaw = b.getYRot();
				double yr = Math.toRadians(yaw);
				Vec3 fwd = new Vec3(-Math.sin(yr), 0, Math.cos(yr));
				Vec3 right = new Vec3(-Math.cos(yr), 0, -Math.sin(yr));
				for (int band = 0; band < BodyNet.BANDS; band++) {
					if (!lineOfSight(lv, eye, pts[band])) continue;
					Vec3 v = eye.subtract(pts[band]).normalize();
					double f = v.dot(fwd), r = v.dot(right), u = v.y;
					if (h.pose == ActorEntity.POSE_LYING) {
						double nf = u, nu = -f;
						f = nf;
						u = nu;
					}
					double[] vis = BodyNet.visibleColor(h.faceAvg, band, f, r, u);
					if (vis == null) continue;
					int bg = background(lv, eye, pts[band]);
					double de = ColorMath.deltaE(ColorMath.labFromLinear(vis), ColorMath.lab(bg));
					sumDE += de * BAND_W[band];
					sumW += BAND_W[band];
				}
			}
			if (sumW > 0) {
				double de = sumDE / sumW;
				double add = Judge.conspicuity(de, dist, Judge.motionTerm(moved, headTurn, poseChanged));
				h.meter += add;
				h.seen = true;
				if (h.meter >= Judge.FOUND) found(h);
			} else {
				if (h.seen) {
					h.misses++;
					ServerPlayer p = server.getPlayerList().getPlayer(h.id);
					if (p != null) Director.effect(p, "chameleon.miss", Integer.toString(h.misses));
				}
				h.seen = false;
				h.meter *= Judge.DECAY;
			}
		}
	}

	/** 帯（頭・胴・脚）の中心（ポーズで変わる）。 */
	static Vec3[] bandPoints(ActorEntity b, int pose) {
		Vec3 p = b.position();
		double yr = Math.toRadians(b.getYRot());
		Vec3 fwd = new Vec3(-Math.sin(yr), 0, Math.cos(yr));
		return switch (pose) {
			case ActorEntity.POSE_LYING -> new Vec3[] {p.add(fwd.scale(-0.75)).add(0, 0.25, 0), p.add(0, 0.25, 0), p.add(fwd.scale(0.6)).add(0, 0.25, 0)};
			case ActorEntity.POSE_SIT -> new Vec3[] {p.add(0, 1.13, 0), p.add(0, 0.5, 0), p.add(fwd.scale(0.25)).add(0, 0.15, 0)};
			default -> new Vec3[] {p.add(0, 1.75, 0), p.add(0, 1.12, 0), p.add(0, 0.4, 0)};
		};
	}

	private static boolean lineOfSight(ServerLevel lv, Vec3 eye, Vec3 to) {
		BlockHitResult r = lv.clip(new ClipContext(eye, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, CollisionContext.empty()));
		if (r.getType() == HitResult.Type.MISS) return true;
		return r.getLocation().distanceTo(eye) >= eye.distanceTo(to) - 0.45;
	}

	/** 霊 → マネキンの延長線上で、マネキンの後ろにあるブロックの色。 */
	static int background(ServerLevel lv, Vec3 eye, Vec3 at) {
		Vec3 dir = at.subtract(eye).normalize();
		Vec3 from = at.add(dir.scale(0.35));
		Vec3 to = at.add(dir.scale(10));
		BlockHitResult r = lv.clip(new ClipContext(from, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, CollisionContext.empty()));
		if (r.getType() != HitResult.Type.BLOCK) return DARK;
		BlockPos pos = r.getBlockPos();
		return blockColor(lv, pos, lv.getBlockState(pos), r.getDirection().getAxis() == Direction.Axis.Y);
	}

	static int blockColor(ServerLevel lv, BlockPos pos, BlockState st, boolean top) {
		int c = BlockColorTable.color(BuiltInRegistries.BLOCK.getKey(st.getBlock()).toString(), top);
		if (c >= 0) return c;
		return st.getMapColor(lv, pos).col;
	}

	private static void found(Hider h) {
		MinecraftServer s = server;
		h.foundOrder = ++foundCount;
		h.foundLeft = Math.max(0, (SEEK_T - ticks) / 20);
		h.meter = 0;
		h.seen = false;
		chasing = h.id;
		if (h.body != null) h.body.setGlowingTag(true);
		ServerPlayer p = s.getPlayerList().getPlayer(h.id);
		if (p != null) {
			freeze(p, false); // 見つかった人は自由に歩いて観戦できる（透明のまま）
			Director.effect(p, "chameleon.found", "");
		}
		int alive = alive();
		Director.telop(s, "みーつけた！", h.name + " が見つかった（のこり " + alive + " 人）", 0xFF3355, 50);
		for (ServerPlayer o : Director.party(s)) {
			if (!o.getUUID().equals(h.id)) Director.effect(o, "chameleon.sfx", "minecraft:entity.vex.charge|0.6");
		}
		if (alive == 0 && allFoundAt < 0) allFoundAt = ticks;
	}

	private static int alive() {
		int n = 0;
		for (Hider h : HIDERS.values()) if (!h.found()) n++;
		return n;
	}

	// ================= 通信 =================

	static void onPaint(ServerPlayer p, byte[] data) {
		if (phase != PH_INTRO && phase != PH_PREP) return;
		Hider h = HIDERS.get(p.getUUID());
		if (h == null || data == null || data.length > PaintCodec.MAX_BYTES || PaintCodec.isEmpty(data)) return;
		int[] cur = PAINTS.computeIfAbsent(p.getUUID(), k -> BodyNet.blank());
		int[] next = cur.clone();
		if (!PaintCodec.apply(next, data)) return;
		PAINTS.put(p.getUUID(), next);
		h.faceAvg = BodyNet.faceAverages(next);
		ChameleonNet.PaintDown down = new ChameleonNet.PaintDown(p.getUUID().toString(), false, data);
		for (ServerPlayer o : Director.party(server)) if (!o.getUUID().equals(p.getUUID())) ServerPlayNetworking.send(o, down);
	}

	static void onAction(ServerPlayer p, int action) {
		if (phase != PH_PREP && phase != PH_SEEK) return;
		Hider h = HIDERS.get(p.getUUID());
		if (h == null || h.found()) return;
		if (action == 30) {
			// 遊び方を閉じた
			if (READING.remove(p.getUUID()) && phase == PH_PREP && READING.isEmpty()) {
				ticks = 0;
				Director.telop(server, "よーい、スタート！", "準備 60 びょう", 0xFFE04A, 40);
				sfxAll("minecraft:block.note_block.bell", 1.2f);
				sendStateAll();
			}
			return;
		}
		if (action == 20 || action == 21) {
			h.painting = action == 20 && phase == PH_PREP;
			return;
		}
		int pose = action == 10 ? (h.pose + 1) % 4 : action;
		if (pose < 0 || pose > 3 || pose == h.pose) return;
		h.pose = pose;
		ActorEntity b = ensureBody(h, p);
		if (b != null && !h.painting) b.setActorPose(pose);
		if (phase == PH_SEEK) h.poseChangedTick = ticks;
		sendState(p);
	}

	/** 途中参加・再接続。 */
	static void onJoin(ServerPlayer p) {
		MinecraftServer s = p.level().getServer();
		if (phase == PH_NONE || s != server) {
			// 前のかくれんぼの残り（落ちている間に終わった・サーバーが再起動した）を戻す
			restore(p);
			if (s != null && phase == PH_NONE && !Actors.find(s, "chameleon.").isEmpty()) Actors.removeTag(s, "chameleon.");
			return;
		}
		sendAllPaints(p);
		Hider h = HIDERS.get(p.getUUID());
		if (h != null) {
			h.name = p.getPlainTextName();
			hide(p);
			ActorEntity b = ensureBody(h, p);
			if (phase == PH_SEEK && !h.found() && h.anchor != null) {
				Stage.tp(p, h.anchor, b != null ? b.getYRot() : 0f);
				freeze(p, true);
			} else if (b != null) {
				Stage.tp(p, b.position(), b.getYRot());
			}
		} else if (phase == PH_INTRO || phase == PH_PREP) {
			Stage.tp(p, "mansion.hide_room");
			if (phase == PH_PREP) addHider(p);
		} else {
			// 鬼の番・結果発表の途中に来た人は透明で見学
			Stage.tp(p, "mansion.hide_room");
			hide(p);
		}
		sendState(p);
	}

	private static void sendAllPaints(ServerPlayer to) {
		for (Map.Entry<UUID, int[]> e : PAINTS.entrySet()) {
			ServerPlayNetworking.send(to, new ChameleonNet.PaintDown(e.getKey().toString(), true, PaintCodec.encodeFull(e.getValue())));
		}
	}

	private static void sendStateAll() {
		if (server == null) return;
		for (ServerPlayer p : Director.party(server)) sendState(p);
	}

	private static void sendState(ServerPlayer p) {
		int total = switch (phase) {
			case PH_INTRO -> INTRO_T;
			case PH_PREP -> PREP_T;
			case PH_SEEK -> SEEK_T;
			case PH_RESULT -> RESULT_T;
			default -> 0;
		};
		Hider h = HIDERS.get(p.getUUID());
		int meter = h == null || h.found() || phase != PH_SEEK ? -1 : (int) Math.min(100, Math.round(h.meter * 100));
		if (phase == PH_PREP && !READING.isEmpty()) meter = -2; // 遊び方を読んでいる人を待っている（タイマー停止中）
		boolean seen = h != null && h.seen && !h.found();
		ServerPlayNetworking.send(p, new ChameleonNet.State(phase, Math.max(0, total - ticks), total, meter, seen, alive(), HIDERS.size(),
			h == null ? 0 : h.pose, phase == PH_RESULT ? board : ""));
	}

	private static void sfxAll(String id, float pitch) {
		if (server != null) Director.effect(server, "chameleon.sfx", id + "|" + pitch);
	}

	static void onServerStopped() {
		phase = PH_NONE;
		server = null;
		done = null;
		HIDERS.clear();
		PAINTS.clear();
		ghost = null;
	}
}
