package amaguri.zenbumori.mystery;

import amaguri.zenbumori.ActorEntity;
import amaguri.zenbumori.Actors;
import amaguri.zenbumori.Director;
import amaguri.zenbumori.ScreenGames;
import amaguri.zenbumori.Stage;
import amaguri.zenbumori.ChapterLogic;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * MYSTERY（推理）。最後の部屋で証拠 5 つ（右クリック）を集め、人物に聞き込みをして（ノベル）、
 * 法廷 "court"（画面ゲーム）で証言の矛盾をつく。解けたら真犯人の分身「チビ」が逃げ出して RACE へ。
 *
 * 出す物の目印：登場人物の tag は "mystery.*"、小物（ItemDisplay / Interaction）の entity tag は "zb_myst" と "zb_myst_ev<N>"。
 * horror から残った実体（horror.body / horror.clone / horror.detective）は、自分の tag に付け替えて使う（exit で全部消す）。
 */
public final class MysteryLogic implements ChapterLogic {
	static final String FLAG_EV = "mystery.ev";
	static final String FLAG_TALK = "mystery.talk";
	static final String FLAG_DONE = "mystery.done";
	static final String PROP_TAG = "zb_myst";
	static final String PROP_EV_TAG = "zb_myst_ev";

	/** 0 = 調査、1 = 法廷、2 = 逃走の演出、3 = 終わり（advance 済み）。 */
	private static int phase = 0;
	private static long readyAt = -1;
	private static long escapeStart = 0;
	private static long lastHint = 0;
	private static int hintIdx = 0;
	private static UUID chibiId = null;
	private static final List<Task> TASKS = new ArrayList<>();

	private record Task(long at, Runnable run) {}

	// ------------------------------------------------------------------ 章の出入り

	@Override
	public void enter(MinecraftServer s) {
		phase = 0;
		readyAt = -1;
		lastHint = 0;
		hintIdx = 0;
		chibiId = null;
		TASKS.clear();
		sweepProps(s);
		Actors.removeTag(s, "mystery.");
		Director.setFlag(s, FLAG_EV, 0);
		Director.setFlag(s, FLAG_TALK, 0);
		Director.setFlag(s, FLAG_DONE, 0);
		Director.setGameModeAll(s, GameType.ADVENTURE);
		placePlayers(s);
		setupLeftovers(s);
		spawnPeople(s);
		spawnEvidenceProps(s);
		Director.effect(s, "mystery.reset", "");
		syncHud(s);
		Director.objective(s, "証拠を集めて、みんなに話を聞こう");
		Director.telop(s, "推理パート", "証拠を集めて、聞き込みをしよう", 0xFFC83C, 70);
		say(s, "さあ、調べましょう。台の上の物を右クリックして、証拠を集めるのです。", 200);
	}

	@Override
	public void exit(MinecraftServer s) {
		TASKS.clear();
		phase = 0;
		readyAt = -1;
		chibiId = null;
		Actors.removeTag(s, "mystery.");
		Actors.removeTag(s, "horror.");
		sweepProps(s);
		Director.setFlag(s, "horror.keep", 0);
		Director.effect(s, "mystery.reset", "");
	}

	@Override
	public void join(ServerPlayer p) {
		MinecraftServer s = p.level().getServer();
		p.setGameMode(GameType.ADVENTURE);
		if (isFar(p, s)) Stage.tp(p, "mansion.final_spawn");
		sendHud(p, s);
	}

	@Override
	public void tick(MinecraftServer s) {
		long now = Director.chapterTicks();
		for (int i = 0; i < TASKS.size(); i++) {
			Task t = TASKS.get(i);
			if (now >= t.at) {
				TASKS.remove(i--);
				t.run.run();
			}
		}
		if (phase == 0) tickInvestigate(s, now);
		else if (phase == 2) tickEscape(s, now);
	}

	private static void later(long ticks, Runnable r) {
		TASKS.add(new Task(Director.chapterTicks() + ticks, r));
	}

	// ------------------------------------------------------------------ 場の準備

	private static boolean isFar(ServerPlayer p, MinecraftServer s) {
		if (p.level() != Stage.level(s)) return true;
		// 最後の部屋の箱の外にいる人は全員（入口・館の中・別の章の場所）
		return !amaguri.zenbumori.horror.FinalRoom.contains(p.position());
	}

	private static void placePlayers(MinecraftServer s) {
		int i = 0;
		Stage.Point sp = Stage.point("mansion.final_spawn");
		for (ServerPlayer p : Director.party(s)) {
			if (isFar(p, s)) {
				double off = (i % 2 == 0 ? 1 : -1) * ((i + 1) / 2) * 1.2;
				Stage.tp(p, sp.pos().add(0, 0, off), sp.yaw()); // 扉（x 方向）ではなく横へずらす
				i++;
			}
		}
	}

	/** horror から残った実体を自分の tag に付け替える（無ければ自分で出す）。 */
	private static void setupLeftovers(MinecraftServer s) {
		ServerLevel lv = Stage.level(s);
		if (lv == null) return;
		// 倒れている {NAME}
		List<ActorEntity> bodies = Actors.find(s, "horror.body");
		for (ActorEntity a : bodies) a.setTag("mystery.body");
		if (bodies.isEmpty()) {
			Stage.Point b = Stage.point("mansion.body");
			ActorEntity a = Actors.spawn(s, b, "heroine", Director.heroineName(s), "mystery.body");
			if (a != null) a.setActorPose(ActorEntity.POSE_LYING);
		}
		// 探偵シャロン
		List<ActorEntity> dets = Actors.find(s, "horror.detective");
		for (ActorEntity a : dets) a.setTag("mystery.detective");
		if (dets.isEmpty() && Actors.find(s, "mystery.detective").isEmpty()) {
			Actors.spawn(s, Stage.point("mansion.detective"), "detective", "シャロン", "mystery.detective");
		}
		// 分身
		List<ActorEntity> clones = Actors.find(s, "horror.clone");
		for (ActorEntity a : clones) a.setTag("mystery.clone");
		int seen = Evidence.seen(Director.flag(s, "horror.clones"), Director.flag(s, "horror.clones_seen"));
		Stage.Point cp = Stage.point("mansion.clones");
		String skin = repSkin(s);
		UUID owner = repId(s);
		float scale = clones.isEmpty() ? 0.45f : clones.get(0).getScale();
		if (clones.isEmpty()) {
			int n = Math.min(seen, 59);
			for (int i = 0; i < n; i++) {
				ActorEntity a = Actors.spawn(lv, formation(cp, i), cp.yaw(), skin, null, "mystery.clone");
				if (a != null) {
					a.setActorScale(scale);
					a.setOwner(owner);
					clones.add(a);
				}
			}
		} else {
			for (int i = 0; i < clones.size(); i++) place(clones.get(i), cp, i);
		}
		// 真犯人の分身「チビ」は、ならんだ分身のいちばん端にまぎれている
		ActorEntity chibi = Actors.spawn(lv, formation(cp, clones.size()), cp.yaw(), skin, null, "mystery.chibi");
		if (chibi != null) {
			chibi.setActorScale(scale);
			chibi.setOwner(owner);
			chibiId = chibi.getUUID();
		}
	}

	private static void place(ActorEntity a, Stage.Point cp, int i) {
		Vec3 p = formation(cp, i);
		a.snapTo(p.x, p.y, p.z, cp.yaw(), 0f);
		a.setYHeadRot(cp.yaw());
		a.setYBodyRot(cp.yaw());
	}

	/** 分身を並べる位置（mansion.clones から横に 10 体ずつ、後ろへ列を増やす）。 */
	static Vec3 formation(Stage.Point cp, int i) {
		double rad = Math.toRadians(cp.yaw());
		Vec3 right = new Vec3(Math.cos(rad), 0, Math.sin(rad));
		Vec3 back = new Vec3(Math.sin(rad), 0, -Math.cos(rad));
		int col = i % 10;
		int row = i / 10;
		return cp.pos().add(right.scale((col - 4.5) * 0.55)).add(back.scale(row * 0.6));
	}

	private static UUID repId(MinecraftServer s) {
		ServerPlayer rep = Director.rep(s);
		return rep == null ? null : rep.getUUID();
	}

	private static String repSkin(MinecraftServer s) {
		UUID id = repId(s);
		return id == null ? "assistant" : "player:" + id;
	}

	private static void spawnPeople(MinecraftServer s) {
		Actors.spawn(s, Stage.point("mansion.assistant"), "assistant", "ワトソン", "mystery.assistant");
		Actors.spawn(s, Stage.point("mansion.shipper"), "shipper", "ノーリ", "mystery.shipper");
		Actors.spawn(s, Stage.point("mansion.merchant"), "merchant", "ガラン", "mystery.merchant");
	}

	// ------------------------------------------------------------------ 証拠の台

	/** 証拠の置き場（番号 1〜5 = mansion.evidence[0..4]）。地点が無ければ最後の部屋の入口に並べる。 */
	static Vec3 evidencePos(MinecraftServer s, int n) {
		List<Stage.Point> pts = Stage.points("mansion.evidence");
		if (n - 1 < pts.size()) return pts.get(n - 1).pos();
		Stage.Point sp = Stage.point("mansion.final_spawn");
		return sp.pos().add((n - 3) * 2.0, 0, 3.0);
	}

	/** 台の上面の高さ（点の少し下まで見て、最初に見つかったブロックの上）。 */
	static double surfaceY(ServerLevel lv, Vec3 p) {
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		int y0 = (int) Math.floor(p.y) + 1;
		for (int y = y0; y >= y0 - 4; y--) {
			m.set((int) Math.floor(p.x), y, (int) Math.floor(p.z));
			if (!lv.getBlockState(m).isAir()) return y + 1.0;
		}
		return p.y;
	}

	private static <T extends Entity> T spawnProp(ServerLevel lv, EntityType<T> type, CompoundTag nbt, Vec3 pos, String... tags) {
		T e = type.create(lv, EntitySpawnReason.COMMAND);
		if (e == null) return null;
		if (nbt != null) e.load(TagValueInput.create(ProblemReporter.DISCARDING, lv.registryAccess(), nbt));
		e.snapTo(pos.x, pos.y, pos.z, 0f, 0f);
		e.setNoGravity(true);
		e.setSilent(true);
		e.setInvulnerable(true);
		e.addTag(PROP_TAG);
		for (String t : tags) e.addTag(t);
		lv.addFreshEntity(e);
		return e;
	}

	private static ListTag floats(float... v) {
		ListTag l = new ListTag();
		for (float f : v) l.add(FloatTag.valueOf(f));
		return l;
	}

	private static void spawnEvidenceProps(MinecraftServer s) {
		ServerLevel lv = Stage.level(s);
		if (lv == null) return;
		for (int n = 1; n <= Evidence.COUNT; n++) {
			Vec3 p = evidencePos(s, n);
			double y = surfaceY(lv, p) + 0.5;
			String[] items = Evidence.PROPS[n - 1];
			for (int k = 0; k < items.length; k++) {
				CompoundTag nbt = new CompoundTag();
				CompoundTag item = new CompoundTag();
				item.putString("id", items[k]);
				item.putInt("count", 1);
				nbt.put("item", item);
				nbt.putString("item_display", "ground");
				nbt.putString("billboard", "center");
				CompoundTag tr = new CompoundTag();
				float sc = k == 0 ? 1.7f : 1.0f;
				tr.put("scale", floats(sc, sc, sc));
				tr.put("translation", floats(k == 0 ? 0f : 0.35f, 0f, 0f));
				tr.put("left_rotation", floats(0f, 0f, 0f, 1f));
				tr.put("right_rotation", floats(0f, 0f, 0f, 1f));
				nbt.put("transformation", tr);
				nbt.putBoolean("Glowing", true);
				nbt.putInt("glow_color_override", 0xFFE066);
				spawnProp(lv, EntityTypes.ITEM_DISPLAY, nbt, new Vec3(p.x, y, p.z), PROP_EV_TAG + n);
			}
			// 右クリックを受ける当たり判定
			CompoundTag hit = new CompoundTag();
			hit.putFloat("width", 0.9f);
			hit.putFloat("height", 0.9f);
			hit.putBoolean("response", true);
			spawnProp(lv, EntityTypes.INTERACTION, hit, new Vec3(p.x, y - 0.45, p.z), PROP_EV_TAG + n);
		}
	}

	/** tag が PROP_TAG（またはその番号つき）の小物を消す。 */
	private static void sweepProps(MinecraftServer s) {
		ServerLevel lv = Stage.level(s);
		if (lv == null) return;
		List<Entity> kill = new ArrayList<>();
		for (Entity e : lv.getAllEntities()) if (e.entityTags().contains(PROP_TAG)) kill.add(e);
		for (Entity e : kill) e.discard();
	}

	private static void removeEvidenceProps(MinecraftServer s, int n) {
		ServerLevel lv = Stage.level(s);
		if (lv == null) return;
		String tag = PROP_EV_TAG + n;
		List<Entity> kill = new ArrayList<>();
		for (Entity e : lv.getAllEntities()) if (e.entityTags().contains(tag)) kill.add(e);
		for (Entity e : kill) e.discard();
	}

	// ------------------------------------------------------------------ 右クリック

	/** 証拠の台（Interaction）を右クリック。 */
	public static InteractionResult onUseEntity(Player player, Level level, InteractionHand hand, Entity entity, EntityHitResult hit) {
		if (level.isClientSide() || hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
		if (!(player instanceof ServerPlayer sp)) return InteractionResult.PASS;
		int n = 0;
		for (String t : entity.entityTags()) {
			if (t.startsWith(PROP_EV_TAG)) {
				try {
					n = Integer.parseInt(t.substring(PROP_EV_TAG.length()));
				} catch (NumberFormatException ignored) {
				}
			}
		}
		if (n < 1 || n > Evidence.COUNT) return InteractionResult.PASS;
		MinecraftServer s = sp.level().getServer();
		if (Director.chapter(s) != amaguri.zenbumori.Chapter.MYSTERY || phase != 0) return InteractionResult.PASS;
		collect(s, sp, n);
		return InteractionResult.SUCCESS_SERVER;
	}

	/** 登場人物を右クリック。 */
	public static void onActorClick(ServerPlayer p, ActorEntity actor) {
		MinecraftServer s = p.level().getServer();
		if (Director.chapter(s) != amaguri.zenbumori.Chapter.MYSTERY || phase != 0) return;
		String tag = actor.tag();
		switch (tag) {
			case "mystery.shipper" -> interview(s, p, "nori", 1);
			case "mystery.merchant" -> interview(s, p, "garan", 2);
			case "mystery.assistant" -> interview(s, p, "watson", 4);
			case "mystery.detective" -> detectiveTalk(s, p, actor);
			case "mystery.chibi" -> actor.say("ぼ、ぼくは何も知らないよ…！", 50);
			case "mystery.clone" -> actor.say(new String[] {"…", "ぞろぞろ…", "ぼくは本体のおまけ。", "なにも見てないよ！"}[(int) (Director.serverTicks() % 4)], 40);
			case "mystery.body" -> p.sendSystemMessage(Component.literal(Director.heroineName(s) + " は倒れている…（毒キノコの料理を食べたらしい）"), true);
			default -> {
			}
		}
	}

	// ------------------------------------------------------------------ 証拠

	private static void collect(MinecraftServer s, ServerPlayer p, int n) {
		int mask = Director.flag(s, FLAG_EV);
		int bit = 1 << (n - 1);
		if ((mask & bit) != 0) {
			p.sendSystemMessage(Component.literal("もう調べた証拠だ（" + Evidence.name(n, dish(s)) + "）"), true);
			return;
		}
		mask |= bit;
		Director.setFlag(s, FLAG_EV, mask);
		Vec3 pos = evidencePos(s, n);
		ServerLevel lv = Stage.level(s);
		if (lv != null) {
			lv.sendParticles(ParticleTypes.HAPPY_VILLAGER, pos.x, surfaceY(lv, pos) + 0.6, pos.z, 12, 0.3, 0.3, 0.3, 0.05);
			lv.playSound(null, pos.x, pos.y, pos.z, SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.6f, 1.6f);
		}
		removeEvidenceProps(s, n);
		int clones = Evidence.clones(Director.flag(s, "horror.clones"));
		String title = Evidence.name(n, dish(s));
		String text = Evidence.text(n, dish(s), clones, Director.flag(s, "horror.clones_seen"), Director.text(s, "horror.gate_log"));
		Director.effect(s, "mystery.evidence", n + "\t" + title + "\t" + text);
		syncHud(s);
		int c = Evidence.count(mask);
		say(s, Evidence.found(n), 120);
		lastHint = Director.chapterTicks();
		Director.objective(s, objectiveText(s));
		if (c >= Evidence.COUNT) Director.telop(s, "証拠 5/5", "証拠はそろった！", 0x8CF08C, 60);
	}

	private static String dish(MinecraftServer s) {
		return Evidence.dish(Director.text(s, "ikusei.dish"));
	}

	private static String objectiveText(MinecraftServer s) {
		int ev = Evidence.count(Director.flag(s, FLAG_EV));
		int talk = Integer.bitCount(Director.flag(s, FLAG_TALK) & 7);
		if (ev >= Evidence.COUNT && talk >= 3) return "法廷が開かれる…";
		if (ev >= Evidence.COUNT) return "全員に聞き込みをするか、探偵シャロンに話しかけよう";
		return "証拠を集めよう（" + ev + "/5）　聞き込み（" + talk + "/3）";
	}

	// ------------------------------------------------------------------ 聞き込み

	private static Map<String, String> extras(MinecraftServer s) {
		int clones = Evidence.clones(Director.flag(s, "horror.clones"));
		Map<String, String> m = new LinkedHashMap<>();
		m.put("dish", dish(s));
		m.put("clones", String.valueOf(clones));
		m.put("seen", String.valueOf(Evidence.seen(clones, Director.flag(s, "horror.clones_seen"))));
		m.put("log", Evidence.gateLog(Director.text(s, "horror.gate_log"), clones));
		return m;
	}

	private static boolean busy() {
		return ScreenGames.isRunning("novel") || ScreenGames.isRunning("court");
	}

	private static void interview(MinecraftServer s, ServerPlayer p, String who, int bit) {
		if (busy()) return;
		ScreenGames.novel(s, "mystery_" + who, extras(s), result -> {
			if (phase != 0) return;
			int talk = Director.flag(s, FLAG_TALK) | bit;
			Director.setFlag(s, FLAG_TALK, talk);
			syncHud(s);
			Director.objective(s, objectiveText(s));
			lastHint = Director.chapterTicks();
			say(s, hintText(s), 140);
		});
	}

	private static void detectiveTalk(MinecraftServer s, ServerPlayer p, ActorEntity det) {
		if (busy()) return;
		int ev = Evidence.count(Director.flag(s, FLAG_EV));
		if (ev < Evidence.COUNT) {
			det.say("証拠はまだ " + ev + "/5 ですね。台の上の物を調べてください。", 120);
			p.sendSystemMessage(Component.literal("探偵「証拠が足りません（" + ev + "/5）」"), true);
			return;
		}
		ScreenGames.novel(s, "mystery_detective", extras(s), result -> {
			if (phase != 0) return;
			if (result != null && (result.contains("choices=0") || result.equals("skip"))) openCourt(s, 0);
			else say(s, "もう少し調べますか。いつでも声をかけてください。", 100);
		});
	}

	// ------------------------------------------------------------------ ヒント

	private static void say(MinecraftServer s, String text, int ticks) {
		for (ActorEntity a : Actors.find(s, "mystery.detective")) a.say(text, ticks);
	}

	private static String hintText(MinecraftServer s) {
		int ev = Evidence.count(Director.flag(s, FLAG_EV));
		int talk = Integer.bitCount(Director.flag(s, FLAG_TALK) & 7);
		if (ev >= Evidence.COUNT && talk >= 3) return "すべて調べがつきました。法廷を開きましょう！";
		if (ev >= Evidence.COUNT) return "証拠はそろいました。聞き込みを終えるか、私に話しかけてくださいね。";
		String[] hints = {
			"台の上に置かれた物を右クリックして、証拠を集めましょう。",
			"ノーリ、ガラン、ワトソン…みんなの話も聞いてみてください。",
			"毒キノコ、小さな足あと、数字の扉の記録…ひっかかる点がありますね。",
			"分身たちも、じっと見ていますよ。"
		};
		return hints[hintIdx++ % hints.length];
	}

	private static void tickInvestigate(MinecraftServer s, long now) {
		if (now - lastHint >= 420) {
			lastHint = now;
			say(s, hintText(s), 160);
		}
		// 小物のきらめき
		if (now % 15 == 0) {
			ServerLevel lv = Stage.level(s);
			int mask = Director.flag(s, FLAG_EV);
			if (lv != null) {
				for (int n = 1; n <= Evidence.COUNT; n++) {
					if ((mask & (1 << (n - 1))) != 0) continue;
					Vec3 p = evidencePos(s, n);
					lv.sendParticles(ParticleTypes.END_ROD, p.x, surfaceY(lv, p) + 0.9, p.z, 1, 0.15, 0.2, 0.15, 0.01);
				}
			}
		}
		// 5 つそろって、全員聞き込み済みなら法廷へ
		if (readyAt < 0 && Evidence.count(Director.flag(s, FLAG_EV)) >= Evidence.COUNT && (Director.flag(s, FLAG_TALK) & 7) == 7 && !busy()) {
			readyAt = now + 70;
			Director.telop(s, "すべての調べがついた！", "まもなく法廷が開かれる", 0xFFC83C, 60);
			say(s, "すべて調べがつきました。法廷を開きましょう！", 100);
		}
		if (readyAt >= 0 && now >= readyAt) {
			readyAt = -1;
			if (!busy()) openCourt(s, 0);
		}
	}

	// ------------------------------------------------------------------ 法廷

	/** 法廷を開く。startCase が 0 ならはじめから、1〜3 はその証言から、4 は犯人の指名から。 */
	static void openCourt(MinecraftServer s, int startCase) {
		if (phase >= 2) return;
		phase = 1;
		Director.objective(s, "法廷　証言の矛盾を見つけて、証拠をつきつけよう");
		int mask = Director.flag(s, FLAG_EV);
		Map<String, String> a = new LinkedHashMap<>(extras(s));
		a.put("evidence", mask == 0 ? "1,2,3,4,5" : Evidence.listOf(mask));
		a.put("name", Director.heroineName(s));
		ServerPlayer rep = Director.rep(s);
		a.put("player", rep == null ? "あなた" : rep.getName().getString());
		if (startCase > 0) a.put("start", String.valueOf(startCase));
		ScreenGames.start(s, "court", a, result -> onCourtResult(s, result));
	}

	private static void onCourtResult(MinecraftServer s, String result) {
		if (result == null || result.equals("solved") || result.equals("skip")) {
			escape(s);
			return;
		}
		if (result.startsWith("over")) {
			int c = 1;
			int i = result.indexOf("case=");
			if (i >= 0) {
				try {
					c = Integer.parseInt(result.substring(i + 5).trim());
				} catch (NumberFormatException ignored) {
				}
			}
			final int restart = Math.max(1, Math.min(4, c));
			Director.telop(s, "審理やり直し！", "もう一度、この証言から", 0xFF6060, 50);
			later(60, () -> {
				if (phase == 1) openCourt(s, restart);
			});
			return;
		}
		escape(s);
	}

	// ------------------------------------------------------------------ 真犯人の逃走

	private static ActorEntity chibi(MinecraftServer s) {
		List<ActorEntity> l = Actors.find(s, "mystery.chibi");
		if (!l.isEmpty()) return l.get(0);
		Stage.Point cp = Stage.point("mansion.clones");
		ActorEntity a = Actors.spawn(Stage.level(s), formation(cp, 0), cp.yaw(), repSkin(s), null, "mystery.chibi");
		if (a != null) a.setActorScale(0.45);
		return a;
	}

	private static void escape(MinecraftServer s) {
		phase = 2;
		escapeStart = Director.chapterTicks();
		Director.objective(s, "");
		ActorEntity c = chibi(s);
		if (c != null) {
			chibiId = c.getUUID();
			c.say("ごめんなさーい！", 60);
			c.setDeltaMovement(0, 0.55, 0);
			if (c.level() instanceof ServerLevel lv) {
				lv.playSound(null, c.getX(), c.getY(), c.getZ(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.NEUTRAL, 1.0f, 1.6f);
				lv.sendParticles(ParticleTypes.POOF, c.getX(), c.getY() + 0.3, c.getZ(), 10, 0.2, 0.1, 0.2, 0.04);
			}
		}
		Director.telop(s, "チビが逃げた！追え！", "", 0xFF5A5A, 90);
	}

	private static void tickEscape(MinecraftServer s, long now) {
		long dt = now - escapeStart;
		ActorEntity c = null;
		for (ActorEntity a : Actors.find(s, "mystery.chibi")) c = a;
		if (c != null && dt >= 6) {
			Vec3 target = Stage.point("mansion.final_door").pos();
			Vec3 pos = c.position();
			double dx = target.x - pos.x, dz = target.z - pos.z;
			double dist = Math.sqrt(dx * dx + dz * dz);
			if (dist > 2.0 && dt < 100) {
				c.getNavigation().moveTo(target.x, target.y, target.z, 1.6);
				if (dt % 3 == 0 && dist > 2.5) {
					// 道が見つからない時も走り去るように、少しずつ前へ（壁の向こうでも消える）
					double st = 0.45;
					c.snapTo(pos.x + dx / dist * st, pos.y, pos.z + dz / dist * st, (float) (Math.toDegrees(Math.atan2(-dx, dz))), 0f);
				}
				if (c.level() instanceof ServerLevel lv && dt % 2 == 0) lv.sendParticles(ParticleTypes.POOF, pos.x, pos.y + 0.1, pos.z, 2, 0.1, 0.02, 0.1, 0.01);
			} else {
				if (c.level() instanceof ServerLevel lv) {
					lv.sendParticles(ParticleTypes.CLOUD, pos.x, pos.y + 0.3, pos.z, 14, 0.25, 0.2, 0.25, 0.05);
					lv.playSound(null, pos.x, pos.y, pos.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.NEUTRAL, 1.0f, 1.9f);
				}
				c.discard();
			}
		}
		if (dt >= 110) {
			phase = 3;
			for (ActorEntity a : Actors.find(s, "mystery.chibi")) a.discard();
			Director.setFlag(s, FLAG_DONE, 1);
			Director.advance(s);
		}
	}

	// ------------------------------------------------------------------ HUD の同期

	private static String hudArgs(MinecraftServer s) {
		return "ev=" + Director.flag(s, FLAG_EV) + ";talk=" + Director.flag(s, FLAG_TALK);
	}

	private static void syncHud(MinecraftServer s) {
		Director.effect(s, "mystery.hud", hudArgs(s));
	}

	private static void sendHud(ServerPlayer p, MinecraftServer s) {
		Director.effect(p, "mystery.hud", hudArgs(s));
	}
}
