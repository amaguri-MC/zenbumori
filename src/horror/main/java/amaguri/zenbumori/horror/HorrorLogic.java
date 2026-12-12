package amaguri.zenbumori.horror;

import amaguri.zenbumori.Actors;
import amaguri.zenbumori.ActorEntity;
import amaguri.zenbumori.ChapterLogic;
import amaguri.zenbumori.Director;
import amaguri.zenbumori.ScreenGames;
import amaguri.zenbumori.Stage;
import amaguri.zenbumori.card.CardDuel;
import amaguri.zenbumori.chameleon.Chameleon;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * HORROR の本体：館の探索（お札 3 枚・霊・チェックポイント）、擬態かくれんぼ（chameleon を呼ぶ）、
 * 数字の扉と分身、最後の部屋（倒れた {NAME} と探偵）。exit で出した物を全部片付ける。
 */
public final class HorrorLogic implements ChapterLogic {
	/** いま章が動いているときだけ非 null（UseEntityCallback から使う）。 */
	static HorrorLogic active = null;

	private static final String KEEP = "horror.keep";
	/** 光源ブロックの位置（"x,y,z;..."）。再起動しても残らないよう保存して、enter / exit で消す。 */
	private static final String LIGHTS_KEY = "horror.lights";
	private static final int KEYS_NEEDED = 3;
	private static final double DOOR_OFFSET = 1.5;
	private static final float DOOR_WIDTH = 2.6f;
	private static final float DOOR_HEIGHT = 3.0f;
	/** 霊の足の速さ（MOVEMENT_SPEED。実速度は屋内のテストで調整する）。 */
	static final double GHOST_PATROL_SPEED = 0.09;
	static final double GHOST_CHASE_SPEED = 0.19;

	private enum Phase { EXPLORE, HIDE_INTRO, HIDE, DUEL_INTRO, DUEL, FINALE }

	private static final class KeyEnt {
		final int idx;
		final Entity item;
		final Entity hit;
		boolean taken = false;

		KeyEnt(int idx, Entity item, Entity hit) {
			this.idx = idx;
			this.item = item;
			this.hit = hit;
		}
	}

	private static final class Run {
		int count = Gates.START;
		int mask = 0;
		boolean started = false;
		boolean finalized = false;
		boolean runnerSent = false;
		double prevA = Double.NaN;
		final List<Gates.Door> used = new ArrayList<>();
		double hx = 0, hz = 1;
		Vec3 lastPos = null;
	}

	private static final class Popup {
		final Entity e;
		int life;

		Popup(Entity e, int life) {
			this.e = e;
			this.life = life;
		}
	}

	private final Random rng = new Random(20260612L);

	private Phase phase = Phase.EXPLORE;
	private long phaseT0 = 0;
	private long hideCalledAt = -1;
	private boolean hideDone = false;
	private boolean howtoShown = false;
	private boolean howtoOpen = false;
	private boolean boxHint = false;
	private boolean chaseHint = false;
	private boolean hideOpen = false;
	private boolean hideStarted = false;
	private boolean hideSealed = false;
	private final List<BlockPos> hidePos = new ArrayList<>();
	private final List<BlockState> hideStates = new ArrayList<>();
	private double ghostBps = 4.3;
	private double ghostAttr = 0.1;
	private Vec3 ghostSpeedPos = null;
	private int keysGot = 0;
	private final List<KeyEnt> keys = new ArrayList<>();
	private boolean doorOpen = false;
	private final List<KeyEnt> boxes = new ArrayList<>();
	private int boxesGot = 0;
	private Entity doorHit = null;
	private int duelResult = -1;
	private long duelCalledAt = 0;
	private final List<BlockPos> clearedPos = new ArrayList<>();
	private final List<BlockState> clearedStates = new ArrayList<>();

	// 霊
	private ActorEntity ghost = null;
	private int ghostIdx = 1;
	private long ghostStunUntil = 0;
	private long ghostChaseUntil = 0;
	private UUID ghostTarget = null;
	private Vec3 ghostLastPos = null;
	private int ghostStuck = 0;
	private int ghostStepTick = 0;
	private final Map<UUID, Integer> checkpoint = new HashMap<>();
	private final Map<UUID, Long> caughtUntil = new HashMap<>();
	private final Map<UUID, Long> pendingRespawn = new HashMap<>();
	private long nextCreak = 200;

	// 数字の扉
	private final List<Entity> gateEnts = new ArrayList<>();
	private final List<Vec3> gateCenters = new ArrayList<>();
	private double startX, startZ, dirX = 0, dirZ = 1, sideX = -1, sideZ = 0, corridorLen = 30;
	private final Map<UUID, Run> runs = new HashMap<>();
	private final Map<UUID, List<ActorEntity>> clones = new HashMap<>();
	private final Map<UUID, Entity> labels = new HashMap<>();
	private final Map<UUID, Integer> labelCount = new HashMap<>();
	private final List<Popup> popups = new ArrayList<>();
	private ActorEntity runner = null;
	private long runnerT0 = 0;

	// 光源
	private final Map<BlockPos, Integer> lights = new HashMap<>();

	private long finaleT0 = 0;
	private boolean finaleBody = false;
	private boolean finaleDetective = false;

	// ---------------------------------------------------------------- 章の出入り

	@Override
	public void enter(MinecraftServer s) {
		active = this;
		lightServer = s;
		resetState();
		ServerLevel lv = Stage.level(s);
		clearSavedLights(s, lv);
		if (lv != null) Spawns.sweep(lv);
		Actors.removeTag(s, "horror.");
		Director.setFlag(s, KEEP, 0);
		Director.setFlag(s, "horror.boxes", 0);
		Director.setGameModeAll(s, GameType.ADVENTURE);
		Stage.tpAll(s, "mansion.spawn");
		for (ServerPlayer p : Director.party(s)) checkpoint.put(p.getUUID(), 0);
		Director.objective(s, "お札を探せ（0/" + KEYS_NEEDED + "）");
		Director.telop(s, "私は奥の部屋で待ってるわ…", Director.heroineName(s), 0xFFFFFF, 90);
		if (lv == null) return;
		spawnKeys(lv);
		spawnBoxes(lv);
		doorHit = Spawns.interaction(lv, Stage.point("mansion.final_door").pos(), 2.6f, 3.2f);
		spawnGates(lv);
		spawnGhost(lv);
	}

	private void resetState() {
		phase = Phase.EXPLORE;
		phaseT0 = 0;
		hideCalledAt = -1;
		hideDone = false;
		howtoShown = false;
		howtoOpen = false;
		boxHint = false;
		chaseHint = false;
		hideOpen = false;
		hideStarted = false;
		hideSealed = false;
		hidePos.clear();
		hideStates.clear();
		CloneFollow.reset();
		keysGot = 0;
		keys.clear();
		boxes.clear();
		boxesGot = 0;
		doorHit = null;
		duelResult = -1;
		doorOpen = false;
		clearedPos.clear();
		clearedStates.clear();
		ghost = null;
		ghostIdx = 1;
		ghostStunUntil = 0;
		ghostChaseUntil = 0;
		ghostTarget = null;
		ghostLastPos = null;
		ghostStuck = 0;
		checkpoint.clear();
		caughtUntil.clear();
		pendingRespawn.clear();
		nextCreak = 200;
		gateEnts.clear();
		gateCenters.clear();
		runs.clear();
		clones.clear();
		labels.clear();
		labelCount.clear();
		popups.clear();
		runner = null;
		lights.clear();
		finaleT0 = 0;
		finaleBody = false;
		finaleDetective = false;
	}

	@Override
	public void join(ServerPlayer p) {
		p.setGameMode(GameType.ADVENTURE);
		if (phase == Phase.FINALE && Stage.hasPoint("mansion.final_spawn")) {
			Stage.Point fp = Stage.point("mansion.final_spawn");
			Stage.tp(p, fp.pos(), fp.yaw());
			return;
		}
		Stage.Point rp = respawnPoint(p);
		Stage.tp(p, rp.pos(), rp.yaw());
	}

	@Override
	public void exit(MinecraftServer s) {
		boolean keep = Director.flag(s, KEEP) == 1;
		// かくれんぼは goto・skip でどこから抜けても必ず止める（動いていなければ何もしない）
		Chameleon.stop(s);
		ServerLevel lv = Stage.level(s);
		clearLights(lv, true);
		restoreDoor(lv);
		if (lv != null) for (int i = 0; i < hidePos.size(); i++) lv.setBlock(hidePos.get(i), hideStates.get(i), 2);
		hidePos.clear();
		hideStates.clear();
		clearSavedLights(s, lv);
		if (lv != null) Spawns.sweep(lv);
		keys.clear();
		boxes.clear();
		doorHit = null;
		gateEnts.clear();
		popups.clear();
		labels.clear();
		ghost = null;
		runner = null;
		Actors.removeTag(s, "horror.ghost");
		if (keep) {
			// 最後の部屋の 3 つ（body / clone / detective）だけ残す。分身は止める。
			for (List<ActorEntity> l : clones.values()) {
				for (ActorEntity a : l) {
					if (!a.isRemoved()) a.getNavigation().stop();
				}
			}
		} else {
			Actors.removeTag(s, "horror.");
		}
		clones.clear();
		active = null;
	}

	// ---------------------------------------------------------------- tick

	@Override
	public void tick(MinecraftServer s) {
		ServerLevel lv = Stage.level(s);
		if (lv == null) return;
		long now = Director.chapterTicks();
		List<ServerPlayer> ps = playersInStage(s);
		boolean cham = Chameleon.isRunning();

		if (phase == Phase.FINALE) {
			finale(s, lv, ps, now);
			updateLights(lv, ps, true);
			updatePopups();
			return;
		}

		hideTrigger(lv, ps, now);
		hideSequence(s, lv, ps, now);
		duelSequence(s, now);
		cham = Chameleon.isRunning() || phase == Phase.HIDE;

		if (cham) {
			// かくれんぼ中：霊・分身・光源・お札は止める／隠す
			despawnGhost();
			for (UUID id : new ArrayList<>(clones.keySet())) removeClones(id, false);
			for (Entity l : labels.values()) l.discard();
			labels.clear();
			labelCount.clear();
			updateLights(lv, ps, true);
			updatePopups();
			return;
		}

		if (!howtoShown && now >= 110 && phase == Phase.EXPLORE) {
			howtoShown = true;
			howtoOpen = true;
			ScreenGames.novel(s, "horror_howto", null, r -> howtoOpen = false);
		}
		if (howtoOpen) {
			ghostStunUntil = now + 40;
		}
		updateLights(lv, ps, false);
		keyHints(lv, now);
		updateCheckpoints(ps);
		sealHide(lv, ps);
		keepOutOfFinalRoom(s, ps);
		ghostTick(s, lv, ps, now);
		respawns(s, now);
		gatesTick(s, lv, ps, now);
		clonesTick(s, lv, ps, now);
		updatePopups();
		ambient(lv, ps, now);
		heartbeat(ps, now);
		checkFinaleTrigger(s, lv, ps, now);
	}

	private List<ServerPlayer> playersInStage(MinecraftServer s) {
		List<ServerPlayer> out = new ArrayList<>();
		for (ServerPlayer p : Director.party(s)) {
			if (p.level().dimension() == Stage.DIM && !p.isSpectator()) out.add(p);
		}
		return out;
	}

	// ---------------------------------------------------------------- お札・扉

	private void spawnKeys(ServerLevel lv) {
		List<Stage.Point> pts = Stage.points("mansion.keys");
		for (int i = 0; i < KEYS_NEEDED; i++) {
			Vec3 base;
			if (i < pts.size()) base = pts.get(i).pos();
			else {
				Vec3 o = Stage.point("mansion.spawn").pos();
				base = o.add(3 + i * 2, 0, 3);
			}
			Entity item = Spawns.glowItem(lv, base.add(0, 1.1, 0), "minecraft:paper", 0xFFD040, 1.3f);
			Entity hit = Spawns.interaction(lv, base.add(0, 0.2, 0), 1.2f, 1.6f);
			if (item != null || hit != null) keys.add(new KeyEnt(i, item, hit));
		}
	}

	/** UseEntityCallback から：お札を右クリックした。 */
	InteractionResult onUse(ServerPlayer p, Entity target) {
		for (KeyEnt b : boxes) {
			if (b.taken || (target != b.hit && target != b.item)) continue;
			takeBox(p, b);
			return InteractionResult.SUCCESS;
		}
		if (doorHit != null && target == doorHit) {
			if (phase == Phase.EXPLORE && !doorOpen) {
				if (!hideDone) p.sendSystemMessage(Component.literal("扉は固く閉ざされている…"), true);
				else if (keysGot < KEYS_NEEDED) p.sendSystemMessage(Component.literal("扉は閉ざされている…（お札 " + keysGot + "/" + KEYS_NEEDED + "）"), true);
				else startDuel(p.level().getServer());
			}
			return InteractionResult.SUCCESS;
		}
		for (KeyEnt k : keys) {
			if (k.taken || (target != k.hit && target != k.item)) continue;
			if (phase != Phase.EXPLORE || Chameleon.isRunning()) return InteractionResult.SUCCESS;
			takeKey(p, k);
			return InteractionResult.SUCCESS;
		}
		return InteractionResult.PASS;
	}

	private void takeKey(ServerPlayer p, KeyEnt k) {
		MinecraftServer s = p.level().getServer();
		ServerLevel lv = Stage.level(s);
		k.taken = true;
		Vec3 at = k.hit != null ? k.hit.position() : p.position();
		if (k.item != null) k.item.discard();
		if (k.hit != null) k.hit.discard();
		keysGot++;
		if (lv != null) {
			lv.sendParticles(ParticleTypes.END_ROD, at.x, at.y + 1.2, at.z, 30, 0.4, 0.5, 0.4, 0.05);
			Spawns.sound(lv, at, "block.amethyst_block.chime", SoundSource.PLAYERS, 1.0f, 0.8f);
			Spawns.sound(lv, at, "entity.player.levelup", SoundSource.PLAYERS, 0.5f, 0.6f);
		}
		Director.telop(s, "お札 " + keysGot + "/" + KEYS_NEEDED, "", 0xFFD040, 40);
		Director.objective(s, "お札を探せ（" + keysGot + "/" + KEYS_NEEDED + "）");
		if (keysGot >= KEYS_NEEDED) {
			openHideDoor(s, lv);
		}
	}

	/** お札 3 枚で隠れ部屋の入口（mansion.hide_door）が開く。 */
	private void openHideDoor(MinecraftServer s, ServerLevel lv) {
		if (hideOpen) return;
		hideOpen = true;
		Director.telop(s, "隠れ部屋の入口が開いた…", "ここから先は、逃げられない", 0xCC2020, 80);
		Director.objective(s, "隠れ部屋へ入れ");
		if (lv == null || !Stage.hasPoint("mansion.hide_door")) return;
		Stage.Point hd = Stage.point("mansion.hide_door");
		BlockPos start = hd.block();
		BlockPos found = null;
		BlockPos[] tries = {start, start.below(), start.above(), start.north(), start.south(), start.east(), start.west()};
		for (BlockPos t0 : tries) {
			if (!lv.getBlockState(t0).isAir()) {
				found = t0;
				break;
			}
		}
		List<Stage.Point> box = Stage.points("mansion.hide_door_box");
		if (box.size() >= 2) {
			BlockPos a = box.get(0).block(), b = box.get(1).block();
			for (int x = Math.min(a.getX(), b.getX()); x <= Math.max(a.getX(), b.getX()); x++)
				for (int y = Math.min(a.getY(), b.getY()); y <= Math.max(a.getY(), b.getY()); y++)
					for (int z = Math.min(a.getZ(), b.getZ()); z <= Math.max(a.getZ(), b.getZ()); z++) {
						BlockPos c = new BlockPos(x, y, z);
						BlockState st = lv.getBlockState(c);
						if (st.isAir()) continue;
						hidePos.add(c);
						hideStates.add(st);
						lv.setBlock(c, Blocks.AIR.defaultBlockState(), 3);
					}
			found = null;
		}
		if (found != null) {
			Block target = lv.getBlockState(found).getBlock();
			Set<BlockPos> seen = new HashSet<>();
			Deque<BlockPos> q = new ArrayDeque<>();
			q.add(found);
			seen.add(found);
			while (!q.isEmpty() && hidePos.size() < 160) {
				BlockPos c = q.poll();
				BlockState st = lv.getBlockState(c);
				if (!st.is(target)) continue;
				hidePos.add(c.immutable());
				hideStates.add(st);
				for (Direction d : Direction.values()) {
					BlockPos n = c.relative(d);
					if (seen.add(n)) q.add(n);
				}
			}
			for (BlockPos c : hidePos) lv.setBlock(c, Blocks.AIR.defaultBlockState(), 3);
		}
		Spawns.sound(lv, hd.pos(), "block.iron_door.open", SoundSource.BLOCKS, 1.2f, 0.6f);
	}

	/** 隠れ部屋に入ったら必ずかくれんぼが始まる。 */
	private void hideTrigger(ServerLevel lv, List<ServerPlayer> ps, long now) {
		if (!hideOpen || hideStarted || phase != Phase.EXPLORE) return;
		if (!Stage.hasPoint("mansion.hide_room")) {
			hideStarted = true;
			hideDone = true;
			return;
		}
		Vec3 c = Stage.point("mansion.hide_room").pos();
		for (ServerPlayer p : ps) {
			double dx = p.getX() - c.x, dz = p.getZ() - c.z;
			if (dx * dx + dz * dz < 6.5 * 6.5 && Math.abs(p.getY() - c.y) < 4) {
				hideStarted = true;
				phase = Phase.HIDE_INTRO;
				phaseT0 = now;
				if (ghost == null || ghost.isRemoved()) spawnGhost(lv);
				ghostSay("かくれんぼしましょ…見つけたら…ただじゃおかないわ…");
				Director.telop(Director.server(), "かくれんぼしましょ…", "見つけたら、ただじゃおかない…", 0xFF3030, 70);
				Director.objective(Director.server(), "");
				return;
			}
		}
	}

	/** かくれんぼのあと、全員が廊下に入ったら隠れ部屋の入口をもう一度塞ぐ（戻れない）。 */
	private void sealHide(ServerLevel lv, List<ServerPlayer> ps) {
		if (!hideDone || hideSealed || hidePos.isEmpty() || gateCenters.isEmpty() || ps.isEmpty()) return;
		for (ServerPlayer p : ps) {
			if (along(p.position()) < 2.0) return;
			for (BlockPos b : hidePos) {
				if (p.position().distanceToSqr(b.getX() + 0.5, b.getY(), b.getZ() + 0.5) < 9.0) return;
			}
		}
		hideSealed = true;
		for (int i = 0; i < hidePos.size(); i++) lv.setBlock(hidePos.get(i), hideStates.get(i), 3);
	}

	private void spawnBoxes(ServerLevel lv) {
		List<Stage.Point> pts = Stage.points("mansion.boxes");
		Vec3 o = Stage.point("mansion.spawn").pos();
		for (int i = 0; i < 10; i++) {
			Vec3 base = i < pts.size() ? pts.get(i).pos() : o.add(-4 + (i % 5) * 2, 0, 4 + (i / 5) * 3);
			Entity item = Spawns.glowItem(lv, base.add(0, 0.45, 0), "minecraft:chest", 0x7060A0, 0.7f);
			Entity hit = Spawns.interaction(lv, base, 0.9f, 0.9f);
			if (item != null || hit != null) boxes.add(new KeyEnt(i, item, hit));
		}
	}

	private void takeBox(ServerPlayer p, KeyEnt b) {
		MinecraftServer s = p.level().getServer();
		ServerLevel lv = Stage.level(s);
		b.taken = true;
		Vec3 at = b.hit != null ? b.hit.position() : p.position();
		if (b.item != null) b.item.discard();
		if (b.hit != null) b.hit.discard();
		boxesGot++;
		Director.setFlag(s, "horror.boxes", boxesGot);
		if (lv != null) {
			lv.sendParticles(ParticleTypes.SOUL, at.x, at.y + 0.6, at.z, 10, 0.2, 0.3, 0.2, 0.02);
			Spawns.sound(lv, at, "block.chest.open", SoundSource.PLAYERS, 0.6f, 0.5f);
		}
		p.sendSystemMessage(Component.literal("開かない箱を手に入れた（" + boxesGot + "/10）"), true);
		if (!boxHint) {
			boxHint = true;
			Director.telop(s, "開かない箱", "何かに使えるかも…？ ほかにも落ちている", 0xAA99DD, 60);
		}
		p.sendSystemMessage(Component.literal("…開かない。"));
	}

	private void startDuel(MinecraftServer s) {
		if (phase != Phase.EXPLORE || doorOpen) return;
		ServerLevel lv = Stage.level(s);
		phase = Phase.DUEL_INTRO;
		phaseT0 = Director.chapterTicks();
		Director.objective(s, "");
		Stage.Point fd = Stage.point("mansion.final_door");
		if (ghost == null || ghost.isRemoved()) spawnGhost(lv);
		if (ghost != null) {
			ServerPlayer rep = Director.rep(s);
			Vec3 dir = rep == null ? new Vec3(0, 0, 1) : rep.position().subtract(fd.pos());
			double l = Math.max(0.01, Math.sqrt(dir.x * dir.x + dir.z * dir.z));
			ghost.snapTo(fd.pos().x + dir.x / l * 2.0, fd.pos().y, fd.pos().z + dir.z / l * 2.0, (float) Math.toDegrees(Math.atan2(-dir.x, dir.z)), 0f);
			ghost.getNavigation().stop();
			ghost.say("この扉を通りたければ…デッキで勝負よ", 120);
		}
		Director.telop(s, "この扉を通りたければ…", "デッキで勝負よ", 0xCC2020, 90);
	}

	private void duelSequence(MinecraftServer s, long now) {
		if (phase == Phase.DUEL_INTRO) {
			if (ghost != null && !ghost.isRemoved()) ghost.getNavigation().stop();
			if (now - phaseT0 >= 100) {
				phase = Phase.DUEL;
				duelResult = -1;
				duelCalledAt = now;
				CardDuel.start(s, ok -> duelResult = ok ? 1 : 0);
			}
		} else if (phase == Phase.DUEL) {
			int res = duelResult;
			if (res < 0 && now - duelCalledAt > 40 && !CardDuel.isRunning()) res = 0;
			if (res < 0) return;
			phase = Phase.EXPLORE;
			ghostStunUntil = now + 100;
			ghostChaseUntil = 0;
			ghostTarget = null;
			ServerLevel lv = Stage.level(s);
			if (res == 1) {
				openDoor(s, lv);
			} else {
				Director.telop(s, "…まだよ", "もう一度、扉を調べて", 0xCC2020, 60);
				Director.objective(s, "最後の扉を調べろ（再挑戦）");
			}
		}
	}

	private void ghostSay(String text) {
		if (ghost != null && !ghost.isRemoved()) ghost.say(text, 70);
	}

	private void keyHints(ServerLevel lv, long now) {
		if (now % 10 != 0) return;
		for (KeyEnt k : keys) {
			if (k.taken || k.hit == null || k.hit.isRemoved()) continue;
			Vec3 p = k.hit.position();
			lv.sendParticles(ParticleTypes.END_ROD, p.x, p.y + 1.2, p.z, 2, 0.25, 0.3, 0.25, 0.01);
		}
	}

	private void openDoor(MinecraftServer s, ServerLevel lv) {
		if (doorOpen) return;
		doorOpen = true;
		if (doorHit != null) doorHit.discard();
		doorHit = null;
		Director.telop(s, "奥の扉が開いた…", "", 0xFFFFFF, 60);
		Director.objective(s, "奥の部屋へ");
		if (lv == null) return;
		Stage.Point fd = Stage.point("mansion.final_door");
		BlockPos start = fd.block();
		// 扉は x=246,247 の 2 列。どちらの列から始めても同じ鉄ブロックの塊として全部消える
		BlockPos found = null;
		BlockPos[] tries = {start, start.below(), start.above(), start.north(), start.south(), start.east(), start.west(), start.above(2)};
		for (BlockPos t : tries) {
			if (!lv.getBlockState(t).isAir()) {
				found = t;
				break;
			}
		}
		List<Stage.Point> box = Stage.points("mansion.hide_door_box");
		if (box.size() >= 2) {
			BlockPos a = box.get(0).block(), b = box.get(1).block();
			for (int x = Math.min(a.getX(), b.getX()); x <= Math.max(a.getX(), b.getX()); x++)
				for (int y = Math.min(a.getY(), b.getY()); y <= Math.max(a.getY(), b.getY()); y++)
					for (int z = Math.min(a.getZ(), b.getZ()); z <= Math.max(a.getZ(), b.getZ()); z++) {
						BlockPos c = new BlockPos(x, y, z);
						BlockState st = lv.getBlockState(c);
						if (st.isAir()) continue;
						hidePos.add(c);
						hideStates.add(st);
						lv.setBlock(c, Blocks.AIR.defaultBlockState(), 3);
					}
			found = null;
		}
		if (found != null) {
			Block target = lv.getBlockState(found).getBlock();
			Set<BlockPos> seen = new HashSet<>();
			Deque<BlockPos> q = new ArrayDeque<>();
			q.add(found);
			seen.add(found);
			while (!q.isEmpty() && clearedPos.size() < 160) {
				BlockPos c = q.poll();
				BlockState st = lv.getBlockState(c);
				if (!st.is(target)) continue;
				clearedPos.add(c.immutable());
				clearedStates.add(st);
				for (Direction d : Direction.values()) {
					BlockPos n = c.relative(d);
					if (seen.add(n)) q.add(n);
				}
			}
			for (BlockPos c : clearedPos) lv.setBlock(c, Blocks.AIR.defaultBlockState(), 3);
			// 隣の列（東）も確かめて、鉄ブロックが残っていれば同じ高さ・幅で消す
			for (int i = 0, n = clearedPos.size(); i < n; i++) {
				BlockPos c = clearedPos.get(i);
				for (int dx = -1; dx <= 1; dx += 2) {
					BlockPos e = c.offset(dx, 0, 0);
					BlockState es = lv.getBlockState(e);
					if (es.is(target) && !clearedPos.contains(e)) {
						clearedPos.add(e.immutable());
						clearedStates.add(es);
						lv.setBlock(e, Blocks.AIR.defaultBlockState(), 3);
					}
				}
			}
		}
		Spawns.sound(lv, fd.pos(), "block.iron_door.open", SoundSource.BLOCKS, 1.2f, 0.6f);
	}

	private void restoreDoor(ServerLevel lv) {
		if (lv != null) {
			for (int i = 0; i < clearedPos.size(); i++) lv.setBlock(clearedPos.get(i), clearedStates.get(i), 2);
		}
		clearedPos.clear();
		clearedStates.clear();
	}

	// ---------------------------------------------------------------- かくれんぼ

	private void hideSequence(MinecraftServer s, ServerLevel lv, List<ServerPlayer> ps, long now) {
		if (phase == Phase.HIDE_INTRO) {
			if (ghost != null && !ghost.isRemoved()) ghost.getNavigation().stop();
			if (now - phaseT0 >= 90) {
				phase = Phase.HIDE;
				phaseT0 = now;
				hideCalledAt = now;
				hideDone = false;
				despawnGhost();
				Chameleon.start(s, r -> hideDone = true);
			}
		} else if (phase == Phase.HIDE) {
			boolean ended = hideDone || (now - hideCalledAt > 40 && !Chameleon.isRunning());
			if (ended) {
				hideDone = true;
				phase = Phase.EXPLORE;
				ghostStunUntil = now + 80;
				ghostChaseUntil = 0;
				ghostTarget = null;
				for (ServerPlayer p : ps) checkpoint.merge(p.getUUID(), 0, Math::max);
				Director.objective(s, "廊下の先の扉へ");
				Director.telop(s, "…見つかっちゃった？", "奥の廊下へ進め", 0xCC2020, 50);
			}
		}
	}

	// ---------------------------------------------------------------- 霊

	private void spawnGhost(ServerLevel lv) {
		List<Stage.Point> path = Stage.points("mansion.ghost_path");
		Stage.Point at = path.isEmpty() ? Stage.point("mansion.hide_room") : path.get(Math.floorMod(ghostIdx, path.size()));
		ActorEntity g = Actors.spawn(lv, at.pos(), at.yaw(), "ghost", "館の亡霊", "horror.ghost");
		if (g == null) return;
		g.setActorPose(ActorEntity.POSE_ARMS_UP);
		ghostAttr = 0.1;
		setSpeed(g, ghostAttr);
		ghost = g;
		ghostLastPos = g.position();
	}

	private void despawnGhost() {
		if (ghost != null) ghost.discard();
		ghost = null;
		ghostTarget = null;
	}

	private static void setSpeed(ActorEntity a, double v) {
		var attr = a.getAttribute(Attributes.MOVEMENT_SPEED);
		if (attr != null) attr.setBaseValue(v);
	}

	private void ghostTick(MinecraftServer s, ServerLevel lv, List<ServerPlayer> ps, long now) {
		if (phase != Phase.EXPLORE) return;
		if (ghost == null || ghost.isRemoved()) {
			spawnGhost(lv);
			if (ghost == null) return;
		}
		List<Stage.Point> path = Stage.points("mansion.ghost_path");
		Vec3 gp = ghost.position();
		Vec3 geye = ghost.getEyePosition();

		// 視界判定（10 ブロック・遮蔽なし）
		ServerPlayer seen = null;
		double best = Double.MAX_VALUE;
		for (ServerPlayer p : ps) {
			if (caughtUntil.getOrDefault(p.getUUID(), 0L) > now) continue;
			Vec3 pp = p.position();
			if (!Sight.inView(gp.x, gp.y, gp.z, ghost.getYRot(), pp.x, pp.y, pp.z)) continue;
			Vec3 peye = p.getEyePosition();
			BlockHitResult hit = lv.clip(new ClipContext(geye, peye, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, ghost));
			if (hit.getType() != HitResult.Type.MISS) continue;
			double d = gp.distanceToSqr(pp);
			if (d < best) {
				best = d;
				seen = p;
			}
		}
		if (seen != null) {
			if (ghostTarget == null && now >= ghostStunUntil) {
				Spawns.sound(lv, gp, "entity.ghast.warn", SoundSource.HOSTILE, 1.0f, 0.5f);
			}
			ghostTarget = seen.getUUID();
			if (!chaseHint) {
				chaseHint = true;
				Director.telop(s, "見つかった！", "走って逃げろ（壁のかげで見失う）", 0xFF4040, 50);
			}
			ghostChaseUntil = now + 80;
		}

		if (now < ghostStunUntil) {
			ghost.getNavigation().stop();
			ghostSpeedPos = null;
			return;
		}
		// 実速度（ブロック/秒）を測って、目標（巡回 4.2・追跡 5.0）に合わせる
		if (now % 10 == 0) {
			if (ghostSpeedPos != null && !ghost.getNavigation().isDone()) {
				double dx = gp.x - ghostSpeedPos.x, dz = gp.z - ghostSpeedPos.z;
				double bps = Math.sqrt(dx * dx + dz * dz) / 0.5;
				if (bps > 0.4) {
					double k = Math.max(0.75, Math.min(1.35, ghostBps / bps));
					ghostAttr = Math.max(0.03, Math.min(0.6, ghostAttr * k));
					setSpeed(ghost, ghostAttr);
				} else if (bps < 0.05) {
					ghostAttr = Math.min(0.6, ghostAttr * 1.1);
					setSpeed(ghost, ghostAttr);
				}
			}
			ghostSpeedPos = gp;
		}

		ServerPlayer tgt = null;
		if (ghostTarget != null && now < ghostChaseUntil) {
			for (ServerPlayer p : ps) {
				if (p.getUUID().equals(ghostTarget) && caughtUntil.getOrDefault(p.getUUID(), 0L) <= now) tgt = p;
			}
		}
		if (tgt == null) ghostTarget = null;

		if (tgt != null) {
			ghostBps = 5.0;
			Vec3 tp = tgt.position();
			if (now % 4 == 0) ghost.getNavigation().moveTo(tp.x, tp.y, tp.z, 1.0);
			double dx = tp.x - gp.x, dz = tp.z - gp.z;
			if (dx * dx + dz * dz < 1.3 * 1.3 && Math.abs(tp.y - gp.y) < 2.2) catchPlayer(s, lv, tgt, now);
		} else {
			ghostBps = 4.2;
			if (!path.isEmpty()) {
				Stage.Point wp = path.get(Math.floorMod(ghostIdx, path.size()));
				double dx = wp.pos().x - gp.x, dz = wp.pos().z - gp.z;
				if (dx * dx + dz * dz < 1.6 * 1.6) {
					ghostIdx = (ghostIdx + 1) % path.size();
				} else if (now % 20 == 0 || ghost.getNavigation().isDone()) {
					ghost.getNavigation().moveTo(wp.pos().x, wp.pos().y, wp.pos().z, 1.0);
				}
				// 詰まったら次の地点へ飛ぶ
				if (now % 40 == 0) {
					if (ghostLastPos != null && gp.distanceToSqr(ghostLastPos) < 0.25) {
						if (++ghostStuck >= 2) {
							ghostIdx = (ghostIdx + 1) % path.size();
							Stage.Point nx = path.get(ghostIdx);
							ghost.snapTo(nx.pos().x, nx.pos().y, nx.pos().z, nx.yaw(), 0f);
							ghost.getNavigation().stop();
							ghostStuck = 0;
						}
					} else ghostStuck = 0;
					ghostLastPos = gp;
				}
			}
		}

		// 足音（ひたひた）
		if (++ghostStepTick >= (tgt != null ? 5 : 10)) {
			ghostStepTick = 0;
			Spawns.sound(lv, gp, "block.stone.step", SoundSource.HOSTILE, tgt != null ? 1.2f : 0.7f, tgt != null ? 0.9f : 0.6f);
		}
	}

	private void catchPlayer(MinecraftServer s, ServerLevel lv, ServerPlayer p, long now) {
		UUID id = p.getUUID();
		caughtUntil.put(id, now + 140);
		pendingRespawn.put(id, now + 22);
		Director.effect(p, "horror.jumpscare", "");
		ghostStunUntil = now + 60;
		ghostTarget = null;
		ghostChaseUntil = 0;
		ghost.getNavigation().stop();
		Spawns.sound(lv, p.position(), "entity.ghast.scream", SoundSource.HOSTILE, 1.0f, 0.7f);
	}

	private void respawns(MinecraftServer s, long now) {
		if (pendingRespawn.isEmpty()) return;
		Iterator<Map.Entry<UUID, Long>> it = pendingRespawn.entrySet().iterator();
		while (it.hasNext()) {
			var e = it.next();
			if (e.getValue() > now) continue;
			it.remove();
			ServerPlayer p = s.getPlayerList().getPlayer(e.getKey());
			if (p == null) continue;
			Director.effect(p, "horror.blackout", "50");
			Stage.Point rp = respawnPoint(p);
			Stage.tp(p, rp.pos(), rp.yaw());
			// 霊はチェックポイントから一番遠い巡回地点へ
			List<Stage.Point> path = Stage.points("mansion.ghost_path");
			if (ghost != null && !path.isEmpty()) {
				int far = 0;
				double fd = -1;
				for (int i = 0; i < path.size(); i++) {
					double d = path.get(i).pos().distanceToSqr(rp.pos());
					if (d > fd) {
						fd = d;
						far = i;
					}
				}
				Stage.Point fp = path.get(far);
				ghost.snapTo(fp.pos().x, fp.pos().y, fp.pos().z, fp.yaw(), 0f);
				ghost.getNavigation().stop();
				ghostIdx = (far + 1) % path.size();
			}
		}
	}

	private List<Stage.Point> cpPoints() {
		List<Stage.Point> l = new ArrayList<>();
		l.add(Stage.point("mansion.spawn"));
		for (Stage.Point c : Stage.points("mansion.checkpoints")) {
			if (Stage.hasPoint("mansion.final_spawn") && c.pos().distanceToSqr(Stage.point("mansion.final_spawn").pos()) < 12.0 * 12.0) continue;
			if (Stage.hasPoint("mansion.body") && c.pos().distanceToSqr(Stage.point("mansion.body").pos()) < 12.0 * 12.0) continue;
			l.add(c);
		}
		return l;
	}

	private Stage.Point respawnPoint(ServerPlayer p) {
		List<Stage.Point> l = cpPoints();
		int i = Math.min(checkpoint.getOrDefault(p.getUUID(), 0), l.size() - 1);
		return l.get(Math.max(0, i));
	}

	/** カードで勝つまで最後の部屋には入れない（入っていたら復帰地点へ戻す）。 */
	private void keepOutOfFinalRoom(MinecraftServer s, List<ServerPlayer> ps) {
		if (doorOpen || !Stage.hasPoint("mansion.final_spawn")) return;
		Vec3 f = Stage.point("mansion.final_spawn").pos();
		for (ServerPlayer p : ps) {
			Vec3 q = p.position();
			double dx = q.x - f.x, dz = q.z - f.z;
			if (dx * dx + dz * dz < 4.0 * 4.0 && Math.abs(q.y - f.y) < 3) {
				Stage.Point rp = respawnPoint(p);
				Stage.tp(p, rp.pos(), rp.yaw());
			}
		}
	}

	private void updateCheckpoints(List<ServerPlayer> ps) {
		List<Stage.Point> l = cpPoints();
		for (ServerPlayer p : ps) {
			int cur = checkpoint.getOrDefault(p.getUUID(), 0);
			for (int i = cur + 1; i < l.size(); i++) {
				if (p.position().distanceToSqr(l.get(i).pos()) < 5.0 * 5.0) cur = i;
			}
			checkpoint.put(p.getUUID(), cur);
		}
	}

	private void heartbeat(List<ServerPlayer> ps, long now) {
		if (now % 5 != 0) return;
		for (ServerPlayer p : ps) {
			double d = -1;
			boolean chase = false;
			if (ghost != null && !ghost.isRemoved() && phase == Phase.EXPLORE) {
				d = Math.sqrt(ghost.distanceToSqr(p));
				if (d > 40) d = -1;
				chase = ghostTarget != null && ghostTarget.equals(p.getUUID());
			}
			Director.effect(p, "horror.ghost", Math.round(d * 10) + ";" + (chase ? 1 : 0));
		}
	}

	private void ambient(ServerLevel lv, List<ServerPlayer> ps, long now) {
		if (now < nextCreak || ps.isEmpty()) return;
		nextCreak = now + 160 + rng.nextInt(260);
		ServerPlayer p = ps.get(rng.nextInt(ps.size()));
		double a = rng.nextDouble() * Math.PI * 2, r = 5 + rng.nextDouble() * 4;
		Vec3 at = p.position().add(Math.cos(a) * r, 1, Math.sin(a) * r);
		String[] ids = {"block.wooden_door.open", "block.wooden_trapdoor.open", "entity.phantom.ambient", "block.chest.open", "block.wood.step"};
		float[] pitch = {0.5f, 0.55f, 0.6f, 0.5f, 0.4f};
		int k = rng.nextInt(ids.length);
		Spawns.sound(lv, at, ids[k], SoundSource.AMBIENT, 0.9f, pitch[k]);
	}

	// ---------------------------------------------------------------- 懐中電灯（光源ブロック）

	private void updateLights(ServerLevel lv, List<ServerPlayer> ps, boolean off) {
		Map<BlockPos, Integer> want = new HashMap<>();
		if (!off) {
			for (ServerPlayer p : ps) {
				if (!p.isAlive()) continue;
				Vec3 eye = p.getEyePosition();
				Vec3 look = p.getLookAngle();
				Vec3 to = eye.add(look.scale(12));
				BlockHitResult hit = lv.clip(new ClipContext(eye, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
				double len = hit.getType() == HitResult.Type.MISS ? 12 : hit.getLocation().distanceTo(eye);
				Vec3 far = eye.add(look.scale(Math.max(0.8, len - 0.7)));
				Vec3 mid = eye.add(look.scale(Math.max(0.6, Math.min(len - 0.5, 3.5))));
				want.merge(BlockPos.containing(far), 15, Math::max);
				want.merge(BlockPos.containing(mid), 11, Math::max);
			}
		}
		boolean dirty = false;
		// 要らなくなった光源を消す
		Iterator<Map.Entry<BlockPos, Integer>> it = lights.entrySet().iterator();
		while (it.hasNext()) {
			var e = it.next();
			if (want.containsKey(e.getKey())) continue;
			if (lv.getBlockState(e.getKey()).is(Blocks.LIGHT)) lv.setBlock(e.getKey(), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
			it.remove();
			dirty = true;
		}
		for (var e : want.entrySet()) {
			BlockPos pos = e.getKey();
			Integer old = lights.get(pos);
			if (old != null && old.equals(e.getValue())) continue;
			BlockState cur = lv.getBlockState(pos);
			if (old == null && !cur.isAir()) continue;
			lv.setBlock(pos, Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, e.getValue()), Block.UPDATE_CLIENTS);
			lights.put(pos.immutable(), e.getValue());
			dirty = true;
		}
		if (dirty) saveLights();
	}

	private MinecraftServer lightServer = null;

	private void saveLights() {
		if (lightServer == null) return;
		StringBuilder sb = new StringBuilder();
		for (BlockPos p : lights.keySet()) {
			if (sb.length() > 0) sb.append(';');
			sb.append(p.getX()).append(',').append(p.getY()).append(',').append(p.getZ());
		}
		Director.setText(lightServer, LIGHTS_KEY, sb.toString());
	}

	/** 前に保存した光源ブロック（再起動で忘れたもの）を消す。 */
	private static void clearSavedLights(MinecraftServer s, ServerLevel lv) {
		String t = Director.text(s, LIGHTS_KEY);
		if (t.isEmpty()) return;
		if (lv != null) {
			for (String part : t.split(";")) {
				String[] a = part.split(",");
				if (a.length != 3) continue;
				try {
					BlockPos p = new BlockPos(Integer.parseInt(a[0]), Integer.parseInt(a[1]), Integer.parseInt(a[2]));
					if (lv.getBlockState(p).is(Blocks.LIGHT)) lv.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
				} catch (NumberFormatException ignored) {
				}
			}
		}
		Director.setText(s, LIGHTS_KEY, "");
	}

	private void clearLights(ServerLevel lv, boolean all) {
		if (lv != null) {
			for (BlockPos p : lights.keySet()) {
				if (lv.getBlockState(p).is(Blocks.LIGHT)) lv.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
		}
		lights.clear();
	}

	// ---------------------------------------------------------------- 数字の扉と分身

	private void spawnGates(ServerLevel lv) {
		List<Stage.Point> gp = Stage.points("mansion.gates");
		if (gp.isEmpty()) return;
		Vec3 st = Stage.point("mansion.gates_start").pos();
		Vec3 en = Stage.point("mansion.gates_end").pos();
		double dx = en.x - st.x, dz = en.z - st.z;
		double len = Math.sqrt(dx * dx + dz * dz);
		if (len < 1.0) {
			double yaw = Math.toRadians(gp.get(0).yaw());
			dx = -Math.sin(yaw);
			dz = Math.cos(yaw);
			len = Math.max(1.0, gp.get(gp.size() - 1).pos().subtract(gp.get(0).pos()).length() + 8);
		}
		dirX = dx / Math.sqrt(dx * dx + dz * dz);
		dirZ = dz / Math.sqrt(dx * dx + dz * dz);
		sideX = -dirZ;
		sideZ = dirX;
		startX = st.x;
		startZ = st.z;
		corridorLen = len;
		boolean alongX = Math.abs(dirX) > Math.abs(dirZ);
		int n = Math.min(gp.size(), Gates.PAIRS.length);
		for (int i = 0; i < n; i++) {
			Vec3 c = gp.get(i).pos();
			gateCenters.add(c);
			for (int side = 0; side < 2; side++) {
				boolean right = side == 1;
				Gates.Door d = Gates.door(i, right);
				double o = right ? DOOR_OFFSET : -DOOR_OFFSET;
				Vec3 dc = new Vec3(c.x + sideX * o, c.y, c.z + sideZ * o);
				String glass = d.good() ? "minecraft:light_blue_stained_glass" : "minecraft:red_stained_glass";
				Entity plate = Spawns.plate(lv, dc, glass, alongX, DOOR_WIDTH, DOOR_HEIGHT);
				String txt = d.label();
				float scale = Math.min(6.0f, 2.2f * 40f / (6f * txt.length()));
				Entity text = Spawns.text(lv, dc.add(0, DOOR_HEIGHT / 2.0, 0), txt, 0xFFFFFF, scale);
				if (plate != null) gateEnts.add(plate);
				if (text != null) gateEnts.add(text);
			}
		}
	}

	private double along(Vec3 p) {
		return (p.x - startX) * dirX + (p.z - startZ) * dirZ;
	}

	private double lateralTo(Vec3 p, Vec3 c) {
		return (p.x - c.x) * sideX + (p.z - c.z) * sideZ;
	}

	private void gatesTick(MinecraftServer s, ServerLevel lv, List<ServerPlayer> ps, long now) {
		if (gateCenters.isEmpty() || phase != Phase.EXPLORE) return;
		ServerPlayer rep = Director.rep(s);
		for (ServerPlayer p : ps) {
			Run r = runs.computeIfAbsent(p.getUUID(), k -> new Run());
			Vec3 pos = p.position();
			double a = along(pos);
			double latLine = (pos.x - startX) * sideX + (pos.z - startZ) * sideZ;
			// 廊下に入ったら分身が 1 体付く
			if (!r.started && a >= 0 && a <= corridorLen + 3 && Math.abs(latLine) < 6) {
				r.started = true;
				r.prevA = a;
				if (rep != null && p.getUUID().equals(rep.getUUID())) {
					Director.telop(s, "数字のゲート！", "青は増える・赤は減る。左右どちらかをくぐって分身を増やせ", 0x66DDFF, 80);
					Director.objective(s, "ゲートをくぐって分身を増やせ");
					Spawns.sound(lv, p.position(), "entity.player.levelup", SoundSource.PLAYERS, 0.8f, 1.2f);
				}
			}
			if (Double.isNaN(r.prevA)) r.prevA = a;
			if (r.started) {
				for (int i = 0; i < gateCenters.size(); i++) {
					if ((r.mask & (1 << i)) != 0) continue;
					Vec3 c = gateCenters.get(i);
					double ga = along(c);
					double lat = lateralTo(pos, c);
					if (Gates.crossed(r.prevA, a, ga) && Math.abs(lat) <= DOOR_OFFSET + DOOR_WIDTH / 2 + 0.4) {
						passGate(s, lv, p, r, i, Gates.isRight(lat), rep);
					}
				}
			}
			r.prevA = a;
			if (r.started && now % 20 == 0 && r.used.size() > 0) {
				p.sendSystemMessage(Component.literal("分身 ×" + r.count), true);
			}
		}
	}

	private void passGate(MinecraftServer s, ServerLevel lv, ServerPlayer p, Run r, int i, boolean right, ServerPlayer rep) {
		Gates.Door d = Gates.door(i, right);
		int before = r.count;
		r.count = d.apply(r.count);
		r.mask |= 1 << i;
		r.used.add(d);
		Vec3 c = gateCenters.get(i);
		double o = right ? DOOR_OFFSET : -DOOR_OFFSET;
		Vec3 dc = new Vec3(c.x + sideX * o, c.y + DOOR_HEIGHT / 2.0, c.z + sideZ * o);
		// 数字が弾ける
		boolean up = r.count >= before && d.good();
		lv.sendParticles(ParticleTypes.FIREWORK, dc.x, dc.y, dc.z, 36, 0.7, 0.7, 0.3, 0.12);
		lv.sendParticles(up ? ParticleTypes.END_ROD : ParticleTypes.ELECTRIC_SPARK, dc.x, dc.y, dc.z, 20, 0.6, 0.6, 0.3, 0.1);
		if (up) {
			Spawns.sound(lv, dc, "entity.experience_orb.pickup", SoundSource.PLAYERS, 1.0f, 1.3f);
			Spawns.sound(lv, dc, "block.note_block.pling", SoundSource.PLAYERS, 0.9f, 1.4f + (i % 3) * 0.12f);
		} else {
			Spawns.sound(lv, dc, "entity.villager.no", SoundSource.PLAYERS, 1.0f, 1.3f);
			Spawns.sound(lv, dc, "entity.generic.explode", SoundSource.PLAYERS, 0.35f, 1.7f);
		}
		Entity pop = Spawns.text(lv, dc.add(0, 0.2, 0), d.label(), up ? 0x66DDFF : 0xFF5050, 4.0f);
		if (pop != null) popups.add(new Popup(pop, 16));
		p.sendSystemMessage(Component.literal(d.label() + "  →  分身 ×" + r.count), true);

		boolean last = i == gateCenters.size() - 1;
		if (last && rep != null && p.getUUID().equals(rep.getUUID())) {
			finalizeRun(s, p);
			sendRunner(lv, p, r);
		}
	}

	private void updatePopups() {
		Iterator<Popup> it = popups.iterator();
		while (it.hasNext()) {
			Popup p = it.next();
			if (p.e.isRemoved() || --p.life <= 0) {
				p.e.discard();
				it.remove();
				continue;
			}
			p.e.snapTo(p.e.getX(), p.e.getY() + 0.09, p.e.getZ());
		}
	}

	/** 代表者の記録を flag / text に書く。 */
	private void finalizeRun(MinecraftServer s, ServerPlayer rep) {
		Run r = rep == null ? null : runs.get(rep.getUUID());
		int count;
		String log;
		if (r == null || r.used.isEmpty()) {
			Gates.Result d = Gates.defaults();
			count = d.count();
			log = d.log();
		} else {
			count = r.count;
			log = Gates.log(r.used, count);
			r.finalized = true;
		}
		Director.setFlag(s, "horror.clones", count);
		Director.setFlag(s, "horror.clones_seen", Math.max(0, count - 1));
		Director.setText(s, "horror.gate_log", log);
	}

	/** 最後の扉をくぐった代表者の分身から 1 体が、こっそり先に走って消える。 */
	private void sendRunner(ServerLevel lv, ServerPlayer rep, Run r) {
		if (runner != null || r.runnerSent || r.count < 1) return;
		r.runnerSent = true;
		List<ActorEntity> l = clones.get(rep.getUUID());
		if (l != null) l.removeIf(Entity::isRemoved);
		if (l != null && !l.isEmpty() && r.count <= Gates.MAX_SHOWN) {
			runner = l.remove(l.size() - 1);
			runner.setTag("horror.runner");
		} else {
			// 41 体以上のときは実体の外にいる 1 体が走る
			Vec3 at = l != null && !l.isEmpty() ? l.get(l.size() - 1).position() : rep.position();
			runner = Actors.spawn(lv, at, rep.getYRot(), "player:" + rep.getUUID(), null, "horror.runner");
			if (runner != null) {
				runner.setOwner(rep.getUUID());
				runner.setActorScale(0.35);
			}
		}
		if (runner == null) return;
		runnerT0 = Director.chapterTicks();
		setSpeed(runner, 0.5);
	}

	private void runnerTick(long now) {
		if (runner == null) return;
		if (runner.isRemoved()) {
			runner = null;
			return;
		}
		Vec3 f = Stage.hasPoint("mansion.tiny_hole") ? Stage.point("mansion.tiny_hole").pos() : Stage.point("mansion.final_spawn").pos();
		runner.getNavigation().moveTo(f.x, f.y, f.z, 1.4);
		if (now - runnerT0 > 400 || runner.position().distanceToSqr(f) < 1.5) {
			runner.discard();
			runner = null;
		}
	}

	private void removeClones(UUID id, boolean poof) {
		List<ActorEntity> l = clones.get(id);
		if (l == null) return;
		for (ActorEntity a : l) {
			if (poof && !a.isRemoved() && a.level() instanceof ServerLevel sl) {
				sl.sendParticles(ParticleTypes.POOF, a.getX(), a.getY() + 0.3, a.getZ(), 3, 0.1, 0.1, 0.1, 0.02);
			}
			a.discard();
		}
		l.clear();
	}

	private void clonesTick(MinecraftServer s, ServerLevel lv, List<ServerPlayer> ps, long now) {
		runnerTick(now);
		Set<UUID> online = new HashSet<>();
		for (ServerPlayer p : ps) online.add(p.getUUID());
		for (UUID id : new ArrayList<>(clones.keySet())) {
			if (!online.contains(id)) removeClones(id, false);
		}
		for (ServerPlayer p : ps) {
			Run r = runs.get(p.getUUID());
			if (r == null || !r.started) continue;
			UUID id = p.getUUID();
			Vec3 pos = p.position();
			// 向き（動いている方向）
			if (r.lastPos != null) {
				double mx = pos.x - r.lastPos.x, mz = pos.z - r.lastPos.z;
				double ml = Math.sqrt(mx * mx + mz * mz);
				if (ml > 0.06) {
					r.hx = r.hx * 0.7 + mx / ml * 0.3;
					r.hz = r.hz * 0.7 + mz / ml * 0.3;
					double hl = Math.sqrt(r.hx * r.hx + r.hz * r.hz);
					if (hl > 1.0e-6) {
						r.hx /= hl;
						r.hz /= hl;
					}
				}
			} else {
				Vec3 lk = p.getLookAngle();
				double ll = Math.sqrt(lk.x * lk.x + lk.z * lk.z);
				if (ll > 1.0e-6) {
					r.hx = lk.x / ll;
					r.hz = lk.z / ll;
				}
			}
			r.lastPos = pos;

			List<ActorEntity> list = clones.computeIfAbsent(id, k -> new ArrayList<>());
			list.removeIf(Entity::isRemoved);
			int want = Gates.shown(r.count - (r.runnerSent ? 1 : 0));
			while (list.size() > want) {
				ActorEntity a = list.remove(list.size() - 1);
				lv.sendParticles(ParticleTypes.POOF, a.getX(), a.getY() + 0.3, a.getZ(), 3, 0.1, 0.1, 0.1, 0.02);
				a.discard();
			}
			while (list.size() < want) {
				int i = list.size();
				Vec3 t = slotPos(pos, r, i);
				ActorEntity a = Actors.spawn(lv, t, p.getYRot(), "player:" + id, null, "horror.clone");
				if (a == null) break;
				a.setOwner(id);
				a.setActorScale(0.35);
				setSpeed(a, 0.3);
				lv.sendParticles(ParticleTypes.POOF, t.x, t.y + 0.3, t.z, 4, 0.1, 0.1, 0.1, 0.03);
				list.add(a);
			}
			// 多いときは頭上の数字
			updateLabel(lv, p, r.count);
		}
	}

	private static Vec3 slotPos(Vec3 owner, Run r, int i) {
		double[] sl = Sight.slot(i);
		double px = -r.hz, pz = r.hx;
		return new Vec3(owner.x - r.hx * sl[0] + px * sl[1], owner.y, owner.z - r.hz * sl[0] + pz * sl[1]);
	}

	private void updateLabel(ServerLevel lv, ServerPlayer p, int count) {
		UUID id = p.getUUID();
		Entity l = labels.get(id);
		if (l != null && (l.isRemoved() || labelCount.getOrDefault(id, -1) != count)) {
			l.discard();
			l = null;
		}
		Vec3 at = p.position().add(0, 2.5, 0);
		if (l == null) {
			l = Spawns.text(lv, at, String.valueOf(count), 0x66DDFF, 3.0f);
			if (l == null) return;
			labels.put(id, l);
			labelCount.put(id, count);
		}
		l.snapTo(at.x, at.y, at.z);
	}

	// ---------------------------------------------------------------- 最後の部屋

	private void checkFinaleTrigger(MinecraftServer s, ServerLevel lv, List<ServerPlayer> ps, long now) {
		if (!doorOpen || phase != Phase.EXPLORE || !Stage.hasPoint("mansion.final_spawn")) return;
		for (ServerPlayer p : ps) {
			if (FinalRoom.contains(p.position())) {
				startFinale(s, lv, now);
				return;
			}
		}
	}

	private void startFinale(MinecraftServer s, ServerLevel lv, long now) {
		phase = Phase.FINALE;
		finaleT0 = now;
		ServerPlayer rep = Director.rep(s);
		if (runs.get(rep == null ? new UUID(0, 0) : rep.getUUID()) == null || !runs.get(rep.getUUID()).finalized) {
			finalizeRun(s, rep);
		}
		despawnGhost();
		Director.objective(s, "");
		Stage.tpAll(s, "mansion.final_spawn");
		// 代表者以外の分身・頭上の数字・走る 1 体は片付ける
		for (UUID id : new ArrayList<>(clones.keySet())) {
			if (rep == null || !id.equals(rep.getUUID())) removeClones(id, false);
		}
		for (Entity l : labels.values()) l.discard();
		labels.clear();
		if (runner != null) {
			runner.discard();
			runner = null;
		}
		for (Entity e : gateEnts) e.discard();
		gateEnts.clear();
		for (Popup p : popups) p.e.discard();
		popups.clear();
	}

	private void finale(MinecraftServer s, ServerLevel lv, List<ServerPlayer> ps, long now) {
		long t = now - finaleT0;
		if (!finaleBody && t >= 5) {
			finaleBody = true;
			ActorEntity body = Actors.spawn(s, Stage.point("mansion.body"), "heroine", Director.heroineName(s), "horror.body");
			if (body != null) body.setActorPose(ActorEntity.POSE_LYING);
			layoutClones(s, lv);
			Spawns.sound(lv, Stage.point("mansion.final_spawn").pos(), "block.note_block.bell", SoundSource.AMBIENT, 1.0f, 0.5f);
			Director.telop(s, "…" + Director.heroineName(s) + "が、倒れている", "", 0xFFFFFF, 80);
		}
		if (!finaleDetective && t >= 110) {
			finaleDetective = true; // 探偵は MYSTERY の冒頭「死んでる…!?」の後で出す
		}
		if (t >= 130) {
			Director.setFlag(s, KEEP, 1);
			Director.advance(s);
		}
	}

	/** 代表者の分身を mansion.clones の隅に整列（clones_seen 体・実体は最大 40）。 */
	private void layoutClones(MinecraftServer s, ServerLevel lv) {
		ServerPlayer rep = Director.rep(s);
		if (rep == null) return;
		int seen = Director.flag(s, "horror.clones");
		int want = Gates.shown(seen);
		UUID id = rep.getUUID();
		List<ActorEntity> list = clones.computeIfAbsent(id, k -> new ArrayList<>());
		list.removeIf(Entity::isRemoved);
		while (list.size() > want) list.remove(list.size() - 1).discard();
		// 犯人の分身は行列に戻っている。最後の部屋でも持ち主の後ろに付いてくる（CloneFollow）
		Vec3 base = rep.position();
		while (list.size() < want) {
			double[] sl = Sight.slot(list.size());
			ActorEntity a = Actors.spawn(lv, base.add(0.5 + sl[1], 0, -sl[0]), rep.getYRot(), "player:" + id, null, "horror.clone");
			if (a == null) break;
			a.setOwner(id);
			a.setActorScale(0.35);
			list.add(a);
		}
		if (!list.isEmpty() && seen > Gates.MAX_SHOWN) {
			ActorEntity lead = list.get(0);
			lead.setCustomName(Component.literal("×" + seen));
			lead.setCustomNameVisible(true);
		}
	}
}
