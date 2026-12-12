package amaguri.zenbumori.farm;

import amaguri.zenbumori.ActorEntity;
import amaguri.zenbumori.Actors;
import amaguri.zenbumori.Chapter;
import amaguri.zenbumori.ChapterLogic;
import amaguri.zenbumori.Director;
import amaguri.zenbumori.ScreenGames;
import amaguri.zenbumori.Stage;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * FARM の進行。
 * 流れ：0 畑仕事（出荷額が目標に届く（黄金カブは +3000G のボーナスだけ））→ 1 鶏小屋で物音 → 2 卵が現れる → 右クリックで拾う
 * → 3 ガランが現れてノベル farm_merchant → 4 孵卵器が置かれ「卵をふかさせてみよう！」→ 孵卵器に卵を置く → 5 IKUSEI へ。
 * 状態は Director の flag（farm.phase / farm.gold / farm.golden）に持つ。
 */
public final class FarmLogic implements ChapterLogic {
	public static final int PH_FARM = 0, PH_NOISE = 1, PH_EGG = 2, PH_MERCHANT = 3, PH_INCUBATOR = 4, PH_DONE = 5;

	private static final String TAG_NORI = "farm.shipper";
	private static final String TAG_GARAN = "farm.merchant";

	private static long phaseStart = 0;
	private static long coopAt = -1;
	private static long merchantAt = -1;
	private static boolean novelOpen = false;
	private static long advanceAt = -1;
	private static final Map<UUID, Integer> HINTS = new HashMap<>();
	private static final Map<UUID, Long> MUSH_CD = new HashMap<>();
	/** 「遊び方」を見せた人（牧場）/ 選果台の遊び方を見せた人。章に入るたびに空にする。 */
	private static final java.util.Set<UUID> HELPED = new java.util.HashSet<>();
	private static final java.util.Set<UUID> SUIKA_HELPED = new java.util.HashSet<>();

	static void init() {
		Actors.onClick(TAG_NORI, FarmLogic::noriClick);
		Actors.onClick(TAG_GARAN, (p, a) -> a.say("孵卵器は置いていくよ。卵をあたためてあげな！", 80));
	}

	// ---------- 状態 ----------

	public static int phase(MinecraftServer s) {
		return Director.flag(s, "farm.phase");
	}

	private static void setPhase(MinecraftServer s, int ph) {
		Director.setFlag(s, "farm.phase", ph);
		phaseStart = Director.serverTicks();
		refreshObjective(s);
	}

	public static int gold(MinecraftServer s) {
		return Director.flag(s, "farm.gold");
	}

	public static int goal(MinecraftServer s) {
		return FarmRules.goal(Director.party(s).size());
	}

	static void refreshObjective(MinecraftServer s) {
		String o = switch (phase(s)) {
			case PH_FARM -> "出荷して稼ごう　所持金 " + String.format("%,d", gold(s)) + " / " + String.format("%,d", goal(s)) + "G";
			case PH_NOISE, PH_EGG -> "鶏小屋の卵を見に行こう";
			case PH_INCUBATOR -> "卵をふかさせてみよう！";
			default -> "";
		};
		Director.objective(s, o);
	}

	static void syncHud(MinecraftServer s) {
		long ct = Director.chapterTicks();
		Director.effect(s, "farm.state", gold(s) + ";" + goal(s) + ";" + phase(s) + ";" + FarmRules.dayOf(ct) + ";" + (ct % FarmRules.DAY_TICKS));
	}

	// ---------- 章の処理 ----------

	@Override
	public void enter(MinecraftServer s) {
		ServerLevel lv = Stage.level(s);
		Farming.cleanup(lv, false);
		Actors.removeTag(s, "farm.");
		Director.setFlag(s, "farm.gold", 0);
		Director.setFlag(s, "farm.golden", 0);
		HINTS.clear();
		MUSH_CD.clear();
		HELPED.clear();
		SUIKA_HELPED.clear();
		FarmHints.reset();
		coopAt = -1;
		merchantAt = -1;
		advanceAt = -1;
		novelOpen = false;
		setPhase(s, PH_FARM);
		Stage.tpAll(s, "farm.spawn");
		for (ServerPlayer p : Director.party(s)) setupPlayer(p, true);
		ActorEntity nori = Actors.spawn(s, Stage.point("farm.shipper"), "shipper", "出荷係ノーリ", TAG_NORI);
		if (nori != null) nori.say("ようこそ！ 右クリックでヒントをあげるよ", 120);
		FarmAnimals.clear(s);
		FarmAnimals.spawn(s);
		FarmAnimals.layEggs(s);
		syncHud(s);
	}

	private static void setupPlayer(ServerPlayer p, boolean fresh) {
		p.setGameMode(GameType.ADVENTURE);
		p.setInvulnerable(true);
		p.getFoodData().setFoodLevel(20);
		if (fresh) {
			for (int i = 0; i < p.getInventory().getContainerSize(); i++) p.getInventory().setItem(i, ItemStack.EMPTY);
			FarmItems.giveKit(p);
		} else if (!FarmItems.hasKit(p)) {
			FarmItems.giveKit(p);
		}
	}

	@Override
	public void join(ServerPlayer player) {
		MinecraftServer s = player.level().getServer();
		Stage.tp(player, phase(s) >= PH_INCUBATOR ? "farm.watch" : "farm.spawn");
		setupPlayer(player, false);
		syncHud(s);
		refreshObjective(s);
	}

	@Override
	public void tick(MinecraftServer s) {
		long now = Director.serverTicks();
		int ph = phase(s);
		if (now % 20 == 0) {
			for (ServerPlayer p : Director.party(s)) {
				p.getFoodData().setFoodLevel(20);
				p.setInvulnerable(true);
				if (p.getY() < Stage.origin("farm").getY() - 30) Stage.tp(p, "farm.spawn");
			}
		}
		long ct = Director.chapterTicks();
		if (ct > 0 && ct % FarmRules.DAY_TICKS == 0) newDay(s, FarmRules.dayOf(ct));
		if (now % 100 == 0) syncHud(s);
		// 毒キノコの伏線は廃止（推理から毒キノコを外したため）
		switch (ph) {
			case PH_FARM -> tickFarm(s, now);
			case PH_NOISE -> tickNoise(s, now);
			case PH_MERCHANT -> tickMerchant(s, now);
			case PH_DONE -> {
				if (advanceAt >= 0 && now >= advanceAt) {
					advanceAt = -1;
					Director.advance(s);
				}
			}
			default -> {
			}
		}
	}

	@Override
	public void exit(MinecraftServer s) {
		for (ServerPlayer p : Director.party(s)) {
			FarmItems.stripAll(p);
			p.setInvulnerable(false);
		}
		Actors.removeTag(s, "farm.");
		FarmAnimals.clear(s);
		Farming.cleanup(Stage.level(s), true);
		HINTS.clear();
		MUSH_CD.clear();
		HELPED.clear();
		SUIKA_HELPED.clear();
		coopAt = -1;
		merchantAt = -1;
		advanceAt = -1;
		novelOpen = false;
	}

	/** 朝：「朝だ！」・日付が進む・巣箱にたまご・牛はまた乳が出る。 */
	private static void newDay(MinecraftServer s, int day) {
		Director.telop(s, "朝だ！", day + "日目", 0xFFE08A, 50);
		ServerLevel lv = Stage.level(s);
		if (lv != null) sound(lv, Stage.point("farm.coop").pos(), "minecraft:entity.chicken.ambient", 1.4F, 1.5F);
		for (ServerPlayer p : Director.party(s)) sound(p.level(), p.position(), "minecraft:block.bell.use", 0.5F, 1.6F);
		FarmAnimals.layEggs(s);
		syncHud(s);
		if (phase(s) == PH_FARM) {
			for (ServerPlayer p : Director.party(s)) {
				FarmHints.once(p, "morning", "朝になると、巣箱に新しいたまごが生まれて、牛からまたミルクがしぼれる。作物は水をあげた分だけ育ち続けるよ");
			}
		}
	}

	/** 牧場の今日（1 始まり）。 */
	public static int today() {
		return FarmRules.dayOf(Director.chapterTicks());
	}

	// ---------- 0 畑仕事 ----------

	private static void tickFarm(MinecraftServer s, long now) {
		long ct0 = Director.chapterTicks();
		// 始まって 4 秒後（章の切り替わりに驚く間のあと）に「遊び方」。キーで閉じる
		if (ct0 >= 80 && now % 10 == 0) {
			for (ServerPlayer p : Director.party(s)) {
				if (HELPED.contains(p.getUUID()) || ScreenGames.isRunningFor(p, "helpcard") || ScreenGames.isRunningFor(p, "suika")) continue;
				HELPED.add(p.getUUID());
				ScreenGames.startSolo(p, "helpcard", Map.of("page", "farm", "goal", String.valueOf(goal(s))), r -> {});
			}
		}
		if (now % 10 == 5) {
			for (ServerPlayer p : Director.party(s)) if (HELPED.contains(p.getUUID()) && !ScreenGames.isRunningFor(p, "helpcard")) FarmHints.tickNear(p);
		}
		if (now % 10 == 0 && coopAt < 0 && FarmRules.reached(gold(s), Director.party(s).size())) coopAt = now + 20;
		if (coopAt >= 0 && now >= coopAt) {
			coopAt = -1;
			startCoop(s);
		}
		// 一度だけ：選果台のヒント
		if (Director.chapterTicks() == 1200) {
			ActorEntity nori = nori(s);
			if (nori != null) nori.say("選果台を使うと高く売れるぞ！ 黄金カブを作ってみてくれ！", 160);
			for (ServerPlayer p : Director.party(s)) p.sendOverlayMessage(Component.literal("ノーリ「選果台を使うと高く売れるぞ！」"));
		}
	}

	/** 出荷箱：持っている作物を全部出荷する。 */
	public static void ship(ServerPlayer sp) {
		MinecraftServer s = sp.level().getServer();
		if (phase(s) != PH_FARM) {
			sp.sendOverlayMessage(Component.literal("出荷はもう終わったよ"));
			return;
		}
		int[] counts = FarmItems.countCrops(sp);
		int value = FarmRules.shipValue(counts);
		if (value <= 0) {
			sp.sendOverlayMessage(Component.literal("出荷できる物がないよ（作物・ミルク・たまごを持ってきてね）"));
			return;
		}
		FarmItems.removeCrops(sp);
		Director.effect(sp, "farm.pop", String.valueOf(value));
		Director.telop(s, "出荷しました", sp.getName().getString() + "　" + FarmRules.plusText(value), 0xFFE9B0, 40);
		sound(sp.level(), sp.position(), "minecraft:entity.experience_orb.pickup", 0.8F, 1.4F);
		sound(sp.level(), sp.position(), "minecraft:block.barrel.close", 0.8F, 1.2F);
		addGold(s, value);
		ActorEntity nori = nori(s);
		if (nori != null) nori.say("ありがとう！ " + FarmRules.plusText(value), 50);
	}

	private static void addGold(MinecraftServer s, int amount) {
		Director.addFlag(s, "farm.gold", amount);
		refreshObjective(s);
		syncHud(s);
	}

	/** 選果台：その人だけにスイカゲーム風（suika）を開く。 */
	public static void openSuika(ServerPlayer sp) {
		MinecraftServer s = sp.level().getServer();
		if (phase(s) != PH_FARM) {
			sp.sendOverlayMessage(Component.literal("選果台はもう閉まっているよ"));
			return;
		}
		if (ScreenGames.isRunningFor(sp, "suika")) return;
		ScreenGames.startSolo(sp, "suika", Map.of("help", SUIKA_HELPED.add(sp.getUUID()) ? "1" : "short"), result -> onSuikaResult(s, sp, result));
	}

	static void onSuikaResult(MinecraftServer s, ServerPlayer sp, String result) {
		if (Director.chapter(s) != Chapter.FARM || phase(s) != PH_FARM) return;
		if (FarmRules.isGoldResult(result)) {
			if (Director.flag(s, "farm.golden") == 0) {
				Director.setFlag(s, "farm.golden", 1);
				addGold(s, FarmRules.GOLD_BONUS);
				Director.telop(s, "黄金カブ！", sp.getName().getString() + " が黄金カブを作った！　" + FarmRules.plusText(FarmRules.GOLD_BONUS), 0xFFD23C, 90);
				Director.effect(s, "farm.golden", "");
			}
		} else {
			int bonus = FarmRules.consolation(FarmRules.scoreOf(result));
			if (bonus > 0) {
				addGold(s, bonus);
				Director.effect(sp, "farm.pop", String.valueOf(bonus));
			}
			sp.sendOverlayMessage(Component.literal("選果おしまい！ スコア " + FarmRules.scoreOf(result) + (bonus > 0 ? "（" + FarmRules.plusText(bonus) + "）" : "")));
		}
	}

	// ---------- 1 鶏小屋で物音 → 2 卵 ----------

	private static void startCoop(MinecraftServer s) {
		setPhase(s, PH_NOISE);
		Director.telop(s, "ガタガタッ…！", "鶏小屋から物音がする", 0xFFE08A, 70);
		ActorEntity nori = nori(s);
		if (nori != null) nori.say("な、なんの音だ！？", 60);
		syncHud(s);
	}

	private static void tickNoise(MinecraftServer s, long now) {
		long t = now - phaseStart;
		ServerLevel lv = Stage.level(s);
		if (lv == null) return;
		Vec3 coop = Stage.point("farm.coop").pos();
		if (t == 0 || t == 12 || t == 30 || t == 44) sound(lv, coop, "minecraft:entity.chicken.hurt", 1.2F, 0.9F + (t % 7) * 0.05F);
		if (t == 6 || t == 36) sound(lv, coop, "minecraft:block.wood.hit", 1.4F, 0.7F);
		if (t == 20 || t == 52) sound(lv, coop, "minecraft:entity.chicken.ambient", 1.2F, 1.3F);
		if (t == 60) {
			sound(lv, coop, "minecraft:entity.chicken.egg", 1.3F, 1.0F);
			BlockPos egg = Stage.point("farm.egg").block();
			lv.setBlock(egg, FarmBlocks.EGG.defaultBlockState(), 3);
			lv.sendParticles(ParticleTypes.HAPPY_VILLAGER, egg.getX() + 0.5, egg.getY() + 0.6, egg.getZ() + 0.5, 12, 0.3, 0.3, 0.3, 0.0);
			sound(lv, Vec3.atCenterOf(egg), "minecraft:block.amethyst_block.chime", 1.2F, 1.2F);
			ActorEntity nori = nori(s);
			if (nori != null) nori.say("あれ？ 小屋に見たことない卵があるぞ！", 160);
			setPhase(s, PH_EGG);
			Director.telop(s, "ふしぎな卵？", "鶏小屋の卵を右クリックで拾おう", 0xBFF0D8, 70);
		}
	}

	/** 卵（farm_egg ブロック）を右クリック。 */
	static void onEggClick(ServerPlayer sp, BlockPos pos) {
		MinecraftServer s = sp.level().getServer();
		if (Director.chapter(s) != Chapter.FARM || phase(s) != PH_EGG) return;
		ServerLevel lv = Stage.level(s);
		lv.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
		ItemStack egg = new ItemStack(FarmItems.EGG);
		if (!sp.getInventory().add(egg)) sp.drop(egg, false);
		sound(lv, Vec3.atCenterOf(pos), "minecraft:entity.item.pickup", 1.0F, 1.1F);
		lv.sendParticles(ParticleTypes.HAPPY_VILLAGER, pos.getX() + 0.5, pos.getY() + 0.6, pos.getZ() + 0.5, 10, 0.3, 0.3, 0.3, 0.0);
		sp.sendOverlayMessage(Component.literal("ふしぎな卵を手に入れた！"));
		ActorEntity nori = nori(s);
		if (nori != null) nori.say("なんだろう、この卵…？ あっ、誰か来たぞ！", 100);
		novelOpen = false;
		merchantAt = Director.serverTicks() + 50;
		setPhase(s, PH_MERCHANT);
	}

	// ---------- 3 ガラン ----------

	private static void tickMerchant(MinecraftServer s, long now) {
		if (novelOpen || merchantAt < 0 || now < merchantAt) return;
		novelOpen = true;
		ServerLevel lv = Stage.level(s);
		Stage.Point mp = Stage.point("farm.merchant");
		Actors.removeTag(s, TAG_GARAN);
		Actors.spawn(s, mp, "merchant", "行商人ガラン", TAG_GARAN);
		lv.sendParticles(ParticleTypes.POOF, mp.pos().x, mp.pos().y + 1.0, mp.pos().z, 14, 0.4, 0.6, 0.4, 0.02);
		sound(lv, mp.pos(), "minecraft:entity.villager.yes", 1.2F, 0.8F);
		ScreenGames.novel(s, "farm_merchant", null, result -> {
			if (Director.chapter(s) != Chapter.FARM || phase(s) != PH_MERCHANT) return;
			placeIncubator(s);
		});
	}

	private static void placeIncubator(MinecraftServer s) {
		ServerLevel lv = Stage.level(s);
		BlockPos ip = Stage.point("farm.incubator").block();
		lv.setBlock(ip, FarmBlocks.INCUBATOR.defaultBlockState(), 3);
		lv.sendParticles(ParticleTypes.POOF, ip.getX() + 0.5, ip.getY() + 0.8, ip.getZ() + 0.5, 12, 0.4, 0.4, 0.4, 0.02);
		sound(lv, Vec3.atCenterOf(ip), "minecraft:block.anvil.place", 0.8F, 1.4F);
		sound(lv, Vec3.atCenterOf(ip), "minecraft:block.note_block.chime", 1.0F, 1.5F);
		for (ActorEntity g : Actors.find(s, TAG_GARAN)) g.say("孵卵器はここに置いていくよ。あとは頼んだ！", 120);
		setPhase(s, PH_INCUBATOR);
		Director.telop(s, "孵卵器が置かれた！", "卵をふかさせてみよう", 0xFFE08A, 70);
	}

	// ---------- 4 孵卵器 → IKUSEI ----------

	static void onIncubatorClick(ServerPlayer sp) {
		MinecraftServer s = sp.level().getServer();
		if (Director.chapter(s) != Chapter.FARM || phase(s) != PH_INCUBATOR) return;
		boolean anyone = false;
		for (ServerPlayer p : Director.party(s)) if (FarmItems.hasEgg(p)) anyone = true;
		if (anyone && !FarmItems.hasEgg(sp)) {
			sp.sendOverlayMessage(Component.literal("卵を持っている人が置いてね"));
			return;
		}
		for (ServerPlayer p : Director.party(s)) FarmItems.removeEgg(p);
		ServerLevel lv = Stage.level(s);
		BlockPos ip = Stage.point("farm.incubator").block();
		sound(lv, Vec3.atCenterOf(ip), "minecraft:block.amethyst_block.chime", 1.2F, 0.8F);
		sound(lv, Vec3.atCenterOf(ip), "minecraft:entity.player.levelup", 0.8F, 1.0F);
		lv.sendParticles(ParticleTypes.HAPPY_VILLAGER, ip.getX() + 0.5, ip.getY() + 1.0, ip.getZ() + 0.5, 16, 0.4, 0.4, 0.4, 0.0);
		Director.telop(s, "卵をセット！", "なんだか、あたたかくなってきた…", 0xFFD0E0, 60);
		Stage.tpAll(s, "farm.watch");
		setPhase(s, PH_DONE);
		advanceAt = Director.serverTicks() + 60;
	}

	// ---------- ノーリ・毒キノコ ----------

	private static ActorEntity nori(MinecraftServer s) {
		List<ActorEntity> l = Actors.find(s, TAG_NORI);
		return l.isEmpty() ? null : l.get(0);
	}

	/** ノーリを右クリック：次のヒント。 */
	static void noriClick(ServerPlayer p, ActorEntity a) {
		MinecraftServer s = p.level().getServer();
		int ph = phase(s);
		String line;
		if (ph == PH_NOISE) line = "な、なんの音だ！？";
		else if (ph == PH_EGG) line = "鶏小屋に見たことない卵があるぞ。右クリックで拾ってみてくれ！";
		else if (ph == PH_MERCHANT) line = "あの人は…行商人のガランさん？";
		else if (ph == PH_INCUBATOR) line = "ガランさんが置いていった孵卵器に、卵を置いてみよう！";
		else if (ph == PH_DONE) line = "どんな子が生まれるんだろう…！";
		else {
			int i = HINTS.merge(p.getUUID(), 1, Integer::sum) - 1;
			int rest = Math.max(0, goal(s) - gold(s));
			line = switch (i % 8) {
				case 0 -> "まずはクワで畑を耕すんだ。右クリックで 3×3 まとめて耕せるぞ！";
				case 1 -> "耕した土に種をまいて、じょうろで水をやってくれ。水をやると約40秒で育つぞ！";
				case 2 -> "実った作物は右クリックで収穫！ 収穫したら、ここの出荷箱に入れてくれ。";
				case 3 -> "カブは20G、トマトとナスは35G、スイカは80G。スイカが一番高いぞ！";
				case 4 -> "選果台を使うと高く売れるぞ。作物を落として合体させて、黄金カブを目指してくれ！";
				case 5 -> "牛にブラシをかけて仲よくなると、いいミルクがとれるんだ。乳しぼり器でどうぞ。";
				case 6 -> "鶏小屋の巣箱には毎朝たまごが生まれるよ。ひろって出荷しよう。";
				case 7 -> "目標まであと " + rest + "G！ みんなで力を合わせよう！";
				default -> "今日もいい天気だね！";
			};
		}
		a.say(line, 140);
		p.sendOverlayMessage(Component.literal("ノーリ「" + line + "」"));
	}

	@SuppressWarnings("unused")
	private static void checkMushrooms(MinecraftServer s, long now) {
		List<Stage.Point> ms = Stage.points("farm.mushroom");
		if (ms.isEmpty() || phase(s) > PH_FARM + 1) return;
		for (ServerPlayer p : Director.party(s)) {
			for (Stage.Point m : ms) {
				if (p.position().distanceToSqr(m.pos()) > 9.0) continue;
				Long cd = MUSH_CD.get(p.getUUID());
				if (cd != null && now < cd) break;
				MUSH_CD.put(p.getUUID(), now + 600);
				ActorEntity nori = nori(s);
				if (nori != null) nori.say("そのキノコは毒があるから、食べちゃダメだよ", 120);
				p.sendOverlayMessage(Component.literal("ノーリ「そのキノコは毒があるから、食べちゃダメだよ」"));
				break;
			}
		}
	}

	// ---------- 音 ----------

	static void sound(net.minecraft.world.level.Level lv, Vec3 pos, String id, float vol, float pitch) {
		SoundEvent ev = BuiltInRegistries.SOUND_EVENT.getValue(Identifier.parse(id));
		if (ev != null) lv.playSound(null, pos.x, pos.y, pos.z, ev, SoundSource.BLOCKS, vol, pitch);
	}
}
