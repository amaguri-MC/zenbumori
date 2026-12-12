package amaguri.zenbumori.fps;

import amaguri.zenbumori.ActorEntity;
import amaguri.zenbumori.Actors;
import amaguri.zenbumori.Director;
import amaguri.zenbumori.Stage;
import amaguri.zenbumori.Zenbumori;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/**
 * FPS 章の本体（サーバー）。インクを塗る TPS シューター。
 * ジゲンシンカ演出（約 9.5 秒）→ ボス戦（塗り合い）→ 撃破（スロー）→ 扉が閉まる演出と {NAME} の声 → HORROR。
 * 状態は static（章は 1 つしか同時に動かない）。enter で作り直し、exit で全部片付ける。
 */
public final class FpsGame {
	private FpsGame() {}

	/** 章の進み。 */
	enum Step { JIGEN, HOWTO, READY, FIGHT, DYING, CURSE }

	/** ボスの動き。 */
	enum Move { HOVER, TELE, DASH, RECOVER, SHOCK }

	static final class PS {
		int hp = FpsMath.PLAYER_MAX_HP;
		double tank = FpsMath.TANK_MAX;
		double special = 0;
		int kills = 0;
		long nextShot = 0;
		long lastFire = -1000;
		long downUntil = 0;
		long invulnUntil = 0;
		long lastHurt = -1000;
		boolean squid = false;
		boolean charged = false;
		Vec3 freeze = null;

		boolean down(long now) {
			return downUntil > now;
		}
	}

	/** 飛んでいるインク（プレイヤーの弾か、ボスの塊）。 */
	static final class Ink {
		Vec3 pos;
		Vec3 vel;
		final boolean boss;
		final UUID owner;
		final double gravity;
		final int life;
		final double radius;
		int age = 0;

		Ink(Vec3 pos, Vec3 vel, boolean boss, UUID owner, double gravity, int life, double radius) {
			this.pos = pos;
			this.vel = vel;
			this.boss = boss;
			this.owner = owner;
			this.gravity = gravity;
			this.life = life;
			this.radius = radius;
		}
	}

	/** 雨のしずく（落ちる場所と時刻）。 */
	record Drop(Vec3 pos, long at) {}

	static final String CURSE_LINE = "このままで済むと思わないことね…";
	static final int JIGEN_TICKS = 190;
	static final int DYING_TICKS = 150;
	static final int CURSE_TICKS = 290;
	static final int DASH_TELE_TICKS = 30;
	static final int DASH_RECOVER_TICKS = 25;
	static final double DASH_SPEED = 1.2;
	static final double ARENA_HALF = 36.0;
	static final double SHOT_SPEED = 2.0;
	static final int SHOT_LIFE = 15;
	static final double SHOT_RADIUS = 1.7;

	private static boolean active = false;
	private static MinecraftServer server;
	private static ServerLevel level;
	private static Step step = Step.JIGEN;
	private static long stepStart = 0;

	private static double groundY = 64;
	private static double hoverY = 68;
	private static Vec3 center = Vec3.ZERO;
	private static final List<Vec3> WAYPOINTS = new ArrayList<>();
	private static int wpIndex = 0;

	private static ActorEntity boss = null;
	private static double bossHpF = 0;
	private static int bossHp = 0;
	private static int bossMax = 0;
	private static int lastPhase = 1;
	private static Move move = Move.HOVER;
	private static long moveStart = 0;
	private static long nextAttack = 0;
	private static int attackCount = 0;
	private static Vec3 dashStart = Vec3.ZERO;
	private static Vec3 dashDir = Vec3.ZERO;
	private static double dashLen = 0;
	private static double recoverFromY = 0;
	private static final Set<UUID> DASH_HIT = new HashSet<>();
	private static final Set<UUID> SHOCK_HIT = new HashSet<>();
	private static Vec3 shockCenter = Vec3.ZERO;

	private static final Map<UUID, PS> PLAYERS = new HashMap<>();
	private static final List<Ink> INKS = new ArrayList<>();
	private static final List<Drop> DROPS = new ArrayList<>();
	private static final List<ActorEntity> CLONES = new ArrayList<>();
	private static final Map<UUID, Integer> CLONE_HP = new HashMap<>();
	private static final Map<UUID, Long> CLONE_BORN = new HashMap<>();

	// ---------- 公開（章から呼ぶ） ----------

	static boolean isActive() {
		return active;
	}

	static Step step() {
		return step;
	}

	static int bossHp() {
		return bossHp;
	}

	static int bossMax() {
		return bossMax;
	}

	private static long now() {
		return Director.serverTicks();
	}

	private static String name() {
		return server == null ? "たまご" : Director.heroineName(server);
	}

	static void enter(MinecraftServer s) {
		clearState();
		server = s;
		level = Stage.level(s);
		// 前回の残り（再起動など）：実体を消し、塗りを元に戻す
		try {
			Actors.removeTag(s, "fps.");
		} catch (RuntimeException e) {
			Zenbumori.LOGGER.warn("fps: removeTag failed", e);
		}
		FpsPaint.restoreSaved(s, level);
		if (level == null) {
			Zenbumori.LOGGER.warn("fps: stage level missing");
			return;
		}
		active = true;
		step = Step.JIGEN;
		stepStart = now();

		Stage.Point sp = Stage.point("arena.spawn");
		Stage.Point bp = Stage.point("arena.boss");
		groundY = sp.pos().y;
		center = bp.pos();
		hoverY = FpsMath.hoverY(bp.pos().y, groundY);
		WAYPOINTS.clear();
		for (Stage.Point c : Stage.points("arena.cover")) {
			// 遠すぎる点（地点データの間違い）は無視
			if (Math.abs(c.pos().x - center.x) <= ARENA_HALF && Math.abs(c.pos().z - center.z) <= ARENA_HALF) {
				WAYPOINTS.add(new Vec3(c.pos().x, hoverY, c.pos().z));
			}
		}
		if (WAYPOINTS.size() < 2) {
			WAYPOINTS.clear();
			for (int i = 0; i < 6; i++) {
				double a = Math.PI * 2 * i / 6;
				WAYPOINTS.add(new Vec3(center.x + Math.cos(a) * 12, hoverY, center.z + Math.sin(a) * 12));
			}
		}
		FpsPaint.init(level, (int) Math.floor(groundY) - 1, center.x, center.z, 50);

		Director.setGameModeAll(s, GameType.ADVENTURE);
		Stage.tpAll(s, "arena.spawn");
		for (ServerPlayer p : Director.party(s)) setup(p);
		Director.effect(s, "fps.jigen", "");
		Director.objective(s, "");
	}

	static void join(ServerPlayer p) {
		if (!active) return;
		p.setGameMode(GameType.ADVENTURE);
		Stage.tp(p, "arena.spawn");
		setup(p);
	}

	static void exit(MinecraftServer s) {
		active = false;
		try {
			Actors.removeTag(s, "fps.");
		} catch (RuntimeException e) {
			Zenbumori.LOGGER.warn("fps: removeTag failed", e);
		}
		try {
			FpsPaint.restore(Stage.level(s));
		} catch (RuntimeException e) {
			Zenbumori.LOGGER.warn("fps: paint restore failed", e);
		}
		for (ServerPlayer p : Director.party(s)) {
			removeWeapon(p);
			p.getAbilities().invulnerable = false;
			p.onUpdateAbilities();
			p.removeEffect(MobEffects.SLOWNESS);
			p.removeEffect(MobEffects.INVISIBILITY);
			p.removeEffect(MobEffects.SPEED);
			var sneak = p.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.SNEAKING_SPEED);
			if (sneak != null) sneak.setBaseValue(0.3);
			Director.effect(p, "fps.reset", "");
		}
		Director.objective(s, "");
		clearState();
		server = null;
		level = null;
	}

	private static void clearState() {
		boss = null;
		bossHpF = 0;
		bossHp = 0;
		bossMax = 0;
		lastPhase = 1;
		move = Move.HOVER;
		attackCount = 0;
		nextAttack = 0;
		wpIndex = 0;
		DASH_HIT.clear();
		SHOCK_HIT.clear();
		PLAYERS.clear();
		INKS.clear();
		DROPS.clear();
		CLONES.clear();
		CLONE_HP.clear();
		CLONE_BORN.clear();
		WAYPOINTS.clear();
		FpsPaint.reset();
	}

	private static PS ps(ServerPlayer p) {
		return PLAYERS.computeIfAbsent(p.getUUID(), k -> new PS());
	}

	private static void setup(ServerPlayer p) {
		PS ps = ps(p);
		ps.hp = FpsMath.PLAYER_MAX_HP;
		ps.tank = FpsMath.TANK_MAX;
		ps.downUntil = 0;
		ps.freeze = null;
		p.getAbilities().invulnerable = true;
		p.onUpdateAbilities();
		p.getFoodData().setFoodLevel(20);
		ensureWeapon(p);
		if (step == Step.JIGEN) {
			p.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 20 * 600, 9, false, false, false));
		}
	}

	// ---------- 武器 ----------

	private static boolean isBlaster(ItemStack st) {
		return !st.isEmpty() && st.getItem() == FpsItems.BLASTER;
	}

	private static void ensureWeapon(ServerPlayer p) {
		Inventory inv = p.getInventory();
		int slot = -1;
		for (int i = 0; i < 9; i++) {
			if (isBlaster(inv.getItem(i))) {
				slot = i;
				break;
			}
		}
		if (slot < 0) {
			ItemStack old = inv.getItem(0);
			inv.setItem(0, new ItemStack(FpsItems.BLASTER));
			if (!old.isEmpty()) inv.add(old);
			slot = 0;
		}
		if (inv.getSelectedSlot() != slot) {
			inv.setSelectedSlot(slot);
			if (p.connection != null) p.connection.send(new ClientboundSetHeldSlotPacket(slot));
		}
	}

	private static void removeWeapon(ServerPlayer p) {
		Inventory inv = p.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) {
			if (isBlaster(inv.getItem(i))) inv.setItem(i, ItemStack.EMPTY);
		}
	}

	// ---------- 撃つ ----------

	static void shoot(ServerPlayer p) {
		if (!active || step != Step.FIGHT || level == null || p.level() != level) return;
		PS ps = ps(p);
		long now = now();
		if (ps.down(now) || ps.squid || now < ps.nextShot) return;
		if (ps.tank < FpsMath.INK_COST) {
			if (now % 10 == 0) level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.DISPENSER_FAIL, SoundSource.PLAYERS, 0.5f, 1.4f);
			return;
		}
		ps.nextShot = now + FpsMath.FIRE_INTERVAL;
		ps.tank -= FpsMath.INK_COST;
		ps.lastFire = now;

		Vec3 eye = p.getEyePosition();
		Vec3 look = p.getLookAngle().normalize();
		Random rnd = new Random(now * 31 + p.getUUID().hashCode());
		Vec3 dir = look.add((rnd.nextDouble() - 0.5) * 0.05, (rnd.nextDouble() - 0.5) * 0.05, (rnd.nextDouble() - 0.5) * 0.05).normalize();
		// 肩越しカメラの中心線（視線と平行で、右に SHOULDER ずれた線）が照準。弾はその線の上から出す
		Vec3 right = new Vec3(-look.z, 0, look.x);
		if (right.lengthSqr() > 1e-6) right = right.normalize();
		Vec3 origin = eye.add(right.scale(FpsMath.SHOULDER)).add(dir.scale(0.8));
		INKS.add(new Ink(origin, dir.scale(SHOT_SPEED), false, p.getUUID(), 0.0, SHOT_LIFE, SHOT_RADIUS));
		level.sendParticles(ParticleTypes.END_ROD, origin.x, origin.y, origin.z, 1, 0.03, 0.03, 0.03, 0.01);
		level.playSound(null, eye.x, eye.y, eye.z, SoundEvents.NOTE_BLOCK_PLING, SoundSource.PLAYERS, 0.35f, 1.7f);
		level.playSound(null, eye.x, eye.y, eye.z, SoundEvents.AXOLOTL_SPLASH, SoundSource.PLAYERS, 0.5f, 1.6f);
		Director.effect(p, "fps.shot", "");
	}

	private static ServerPlayer playerBy(UUID id) {
		return server == null ? null : server.getPlayerList().getPlayer(id);
	}

	private static void gain(ServerPlayer p, int cells) {
		if (p == null || cells <= 0) return;
		PS ps = ps(p);
		ps.special = Math.min(FpsMath.SPECIAL_MAX, ps.special + cells * FpsMath.SPECIAL_PER_CELL);
		if (ps.special >= FpsMath.SPECIAL_MAX && !ps.charged) {
			ps.charged = true;
			Director.effect(p, "fps.charged", "");
			level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 1.0f, 1.8f);
			level.sendParticles(ParticleTypes.END_ROD, p.getX(), p.getY() + 1, p.getZ(), 20, 0.5, 0.8, 0.5, 0.05);
		}
	}

	static void damageBoss(double amount) {
		bossHpF = Math.max(0, bossHpF - amount);
		bossHp = (int) Math.ceil(bossHpF);
	}

	private static void tickInks(List<ServerPlayer> targets) {
		DustParticleOptions pinkDust = new DustParticleOptions(0xFF5CA8, 1.3f);
		DustParticleOptions purpleDust = new DustParticleOptions(0x8A3CD8, 1.5f);
		Iterator<Ink> it = INKS.iterator();
		while (it.hasNext()) {
			Ink k = it.next();
			Vec3 a = k.pos;
			Vec3 b = a.add(k.vel);
			double segLen = k.vel.length();
			Vec3 dirN = k.vel.normalize();
			BlockHitResult br = level.clip(new ClipContext(a, b, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
			boolean blockHit = br.getType() != HitResult.Type.MISS;
			double best = blockHit ? br.getLocation().distanceTo(a) : segLen + 0.01;
			int what = 0; // 1=ボス 2=分身 3=プレイヤー
			ActorEntity hitClone = null;
			ServerPlayer hitPlayer = null;
			boolean head = false;
			if (!k.boss) {
				ActorEntity bs = bossEntity();
				if (bs != null && bossHp > 0 && step == Step.FIGHT) {
					double x0 = bs.getX() - FpsMath.BOSS_HALF_WIDTH;
					double y0 = bs.getY();
					double z0 = bs.getZ() - FpsMath.BOSS_HALF_WIDTH;
					double t = FpsMath.rayBox(a.x, a.y, a.z, dirN.x, dirN.y, dirN.z, x0, y0, z0,
						x0 + FpsMath.BOSS_HALF_WIDTH * 2, y0 + FpsMath.BOSS_HEIGHT, z0 + FpsMath.BOSS_HALF_WIDTH * 2, best);
					if (t >= 0 && t < best) {
						best = t;
						what = 1;
						head = FpsMath.isHead(a.y + dirN.y * t, y0, y0 + FpsMath.BOSS_HEIGHT);
					}
				}
				for (ActorEntity c : CLONES) {
					if (c.isRemoved()) continue;
					AABB bb = c.getBoundingBox().inflate(0.3);
					double t = FpsMath.rayBox(a.x, a.y, a.z, dirN.x, dirN.y, dirN.z, bb.minX, bb.minY, bb.minZ, bb.maxX, bb.maxY, bb.maxZ, best);
					if (t >= 0 && t < best) {
						best = t;
						what = 2;
						hitClone = c;
					}
				}
			} else {
				for (ServerPlayer p : targets) {
					AABB bb = p.getBoundingBox().inflate(0.35);
					double t = FpsMath.rayBox(a.x, a.y, a.z, dirN.x, dirN.y, dirN.z, bb.minX, bb.minY, bb.minZ, bb.maxX, bb.maxY, bb.maxZ, best);
					if (t >= 0 && t < best) {
						best = t;
						what = 3;
						hitPlayer = p;
					}
				}
			}
			Vec3 hitPos = a.add(dirN.scale(Math.min(best, segLen)));
			boolean remove = false;
			if (what == 1) {
				ServerPlayer sh = playerBy(k.owner);
				double dmg = FpsMath.damageMul(FpsPaint.pinkRatio()) * (head ? 1.5 : 1.0);
				damageBoss(dmg);
				level.sendParticles(pinkDust, hitPos.x, hitPos.y, hitPos.z, 6, 0.3, 0.3, 0.3, 0.0);
				level.sendParticles(ParticleTypes.HEART, hitPos.x, hitPos.y, hitPos.z, 1, 0.2, 0.2, 0.2, 0.0);
				if (sh != null) Director.effect(sh, "fps.hit", head ? "2" : "1");
				remove = true;
			} else if (what == 2 && hitClone != null) {
				ServerPlayer sh = playerBy(k.owner);
				int hp = CLONE_HP.getOrDefault(hitClone.getUUID(), FpsMath.CLONE_HP) - 1;
				level.sendParticles(pinkDust, hitPos.x, hitPos.y, hitPos.z, 6, 0.25, 0.25, 0.25, 0.0);
				if (hp <= 0) {
					Vec3 cp = hitClone.position();
					killClone(hitClone);
					gain(sh, FpsPaint.splat(level, new Vec3(cp.x, groundY - 0.3, cp.z), 3.8, FpsPaint.PINK));
					if (sh != null) {
						ps(sh).kills++;
						Director.effect(sh, "fps.hit", "3");
					}
				} else {
					CLONE_HP.put(hitClone.getUUID(), hp);
					if (sh != null) Director.effect(sh, "fps.hit", "1");
				}
				remove = true;
			} else if (what == 3 && hitPlayer != null) {
				explodeBlob(k, hitPos, targets);
				remove = true;
			} else if (blockHit) {
				Vec3 into = br.getLocation().add(dirN.scale(0.25));
				if (k.boss) {
					explodeBlob(k, into, targets);
				} else {
					int cells = FpsPaint.splat(level, into, k.radius, FpsPaint.PINK);
					gain(playerBy(k.owner), cells);
					level.sendParticles(pinkDust, br.getLocation().x, br.getLocation().y, br.getLocation().z, 5, 0.4, 0.2, 0.4, 0.0);
				}
				remove = true;
			}
			k.age++;
			if (!remove && k.age > k.life) {
				if (k.boss) explodeBlob(k, b, targets);
				remove = true;
			}
			if (remove) {
				it.remove();
				continue;
			}
			k.pos = b;
			k.vel = new Vec3(k.vel.x, k.vel.y - k.gravity, k.vel.z);
			if (k.boss) {
				level.sendParticles(purpleDust, b.x, b.y, b.z, 3, 0.2, 0.2, 0.2, 0.0);
			} else {
				level.sendParticles(pinkDust, b.x, b.y, b.z, 1, 0.04, 0.04, 0.04, 0.0);
			}
		}
	}

	/** ボスの塊がはじける：紫に塗って、近くのプレイヤーにダメージ。 */
	private static void explodeBlob(Ink k, Vec3 at, List<ServerPlayer> targets) {
		FpsPaint.splat(level, at, k.radius, FpsPaint.PURPLE);
		level.sendParticles(new DustParticleOptions(0x8A3CD8, 2.0f), at.x, at.y, at.z, 14, 0.8, 0.4, 0.8, 0.0);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.SLIME_BLOCK_BREAK, SoundSource.HOSTILE, 1.2f, 0.7f);
		for (ServerPlayer p : targets) {
			if (p.position().distanceTo(at) < k.radius + 0.6) {
				int dmg = ps(p).squid ? FpsMath.INK_DAMAGE / 2 : FpsMath.INK_DAMAGE;
				hurt(p, dmg, at);
			}
		}
	}

	private static void killClone(ActorEntity c) {
		level.sendParticles(ParticleTypes.POOF, c.getX(), c.getY() + 1, c.getZ(), 10, 0.3, 0.5, 0.3, 0.05);
		level.sendParticles(ParticleTypes.HEART, c.getX(), c.getY() + 1.5, c.getZ(), 4, 0.4, 0.4, 0.4, 0.0);
		CLONE_HP.remove(c.getUUID());
		CLONE_BORN.remove(c.getUUID());
		c.discard();
	}

	// ---------- スペシャル（ラブボム） ----------

	static void special(ServerPlayer p) {
		if (!active || step != Step.FIGHT || level == null || p.level() != level) return;
		PS ps = ps(p);
		long now = now();
		if (ps.down(now) || ps.special < FpsMath.SPECIAL_MAX) return;
		ps.special = 0;
		ps.charged = false;
		Director.telop(server, "ラブボム、はっしゃ！", p.getName().getString(), 0xFF5CA8, 30);
		Vec3 at = new Vec3(p.getX(), p.getY() - 0.3, p.getZ());
		FpsPaint.splat(level, at, FpsMath.BOMB_RADIUS, FpsPaint.PINK);
		DustParticleOptions dust = new DustParticleOptions(0xFF5CA8, 2.2f);
		for (double r = 1; r <= FpsMath.BOMB_RADIUS + 1; r += 1.5) {
			for (int i = 0; i < 24; i++) {
				double ang = Math.PI * 2 * i / 24;
				level.sendParticles(dust, p.getX() + Math.cos(ang) * r, p.getY() + 0.4, p.getZ() + Math.sin(ang) * r, 1, 0, 0, 0, 0);
			}
		}
		level.sendParticles(ParticleTypes.HEART, p.getX(), p.getY() + 1.5, p.getZ(), 30, 3.0, 1.0, 3.0, 0.0);
		level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 1.2f, 1.5f);
		level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 1.0f, 1.2f);
		ActorEntity bs = bossEntity();
		if (bs != null && bossHp > 0) {
			double near = bs.position().distanceTo(p.position()) < 30 ? 1.0 : 0.6;
			damageBoss(bossMax * FpsMath.BOMB_BOSS_RATE * near);
		}
		for (ActorEntity c : new ArrayList<>(CLONES)) {
			if (!c.isRemoved() && c.position().distanceTo(p.position()) < FpsMath.BOMB_RADIUS + 2) {
				killClone(c);
				ps.kills++;
			}
		}
		CLONES.removeIf(c -> c.isRemoved());
		INKS.removeIf(k -> k.boss && k.pos.distanceTo(p.position()) < FpsMath.BOMB_RADIUS + 3);
		Director.effect(p, "fps.bomb", "");
		Director.effect(p, "fps.hit", "3");
	}

	// ---------- 毎 tick ----------

	static void tick(MinecraftServer s) {
		if (!active) {
			// 再起動などで enter を通らずに章の途中から始まった場合
			enter(s);
			return;
		}
		level = Stage.level(s);
		if (level == null) return;
		long now = now();
		List<ServerPlayer> players = new ArrayList<>();
		for (ServerPlayer p : Director.party(s)) {
			if (p.level() == level) players.add(p);
		}
		for (ServerPlayer p : players) playerTick(p, now);
		if (now % 40 == 0) FpsPaint.flush(s);
		if (now % 20 == 0) sweepStale(s);

		switch (step) {
			case JIGEN -> tickJigen(s, now);
			case HOWTO -> tickHowto(s, now);
			case READY -> tickReady(s, now);
			case FIGHT -> tickFight(s, players, now);
			case DYING -> tickDying(s, now);
			case CURSE -> tickCurse(s, now);
		}
	}

	private static void playerTick(ServerPlayer p, long now) {
		PS ps = ps(p);
		if (!p.getAbilities().invulnerable) {
			p.getAbilities().invulnerable = true;
			p.onUpdateAbilities();
		}
		if (p.getFoodData().getFoodLevel() < 20) p.getFoodData().setFoodLevel(20);
		if (p.getHealth() < p.getMaxHealth()) p.setHealth(p.getMaxHealth());
		ensureWeapon(p);

		if (step == Step.JIGEN || step == Step.HOWTO || step == Step.READY || step == Step.CURSE) {
			if (ps.freeze == null) ps.freeze = p.position();
			Vec3 pos = p.position();
			double dx = pos.x - ps.freeze.x;
			double dz = pos.z - ps.freeze.z;
			if (dx * dx + dz * dz > 0.09 || Math.abs(pos.y - ps.freeze.y) > 1.5) {
				p.teleportTo(level, ps.freeze.x, ps.freeze.y, ps.freeze.z, Set.<Relative>of(), p.getYRot(), p.getXRot(), true);
			}
		}

		if (p.getY() < groundY - 15) Stage.tp(p, "arena.spawn");
		if (ps.downUntil > 0 && now >= ps.downUntil) revive(p, ps, now);

		// しゃがみ中も遅くならない（バニラのしゃがみは 0.3 倍。ここでは 1.0 倍）
		var sneakAttr = p.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.SNEAKING_SPEED);
		if (sneakAttr != null && sneakAttr.getBaseValue() != 1.0) sneakAttr.setBaseValue(1.0);
		// せんこうモード：しゃがみ + 自分の色の上
		byte under = FpsPaint.under(p.getX(), p.getY(), p.getZ());
		boolean squid = step == Step.FIGHT && !ps.down(now) && p.isShiftKeyDown() && under == FpsPaint.PINK;
		if (squid) {
			p.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, 6, 0, false, false, false));
			p.addEffect(new MobEffectInstance(MobEffects.SPEED, 6, 2, false, false, false));
			squidShape(p);
			ps.tank = Math.min(FpsMath.TANK_MAX, ps.tank + FpsMath.INK_REGEN_SQUID);
		} else {
			if (ps.squid) {
				p.removeEffect(MobEffects.INVISIBILITY);
				p.removeEffect(MobEffects.SPEED);
			}
			if (now - ps.lastFire > 12) ps.tank = Math.min(FpsMath.TANK_MAX, ps.tank + FpsMath.INK_REGEN);
		}
		ps.squid = squid;

		// 相手の色の上：遅くなって少しずつダメージ
		if (step == Step.FIGHT && under == FpsPaint.PURPLE && !ps.down(now)) {
			p.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 8, 1, false, false, false));
			if (now % 10 == 0) chip(p, ps, 2, now);
		}

		if (!ps.down(now) && ps.hp < FpsMath.PLAYER_MAX_HP && now - ps.lastHurt > 80 && now % 10 == 0) {
			ps.hp = Math.min(FpsMath.PLAYER_MAX_HP, ps.hp + 1);
		}
		if (now % 2 == 0) sendHud(p, ps, now);
	}

	/** もぐっている姿：小さな三角形（先がとがったイカ形）の影が床をすべる。 */
	private static void squidShape(ServerPlayer p) {
		double yaw = Math.toRadians(p.getYRot());
		double fx = -Math.sin(yaw);
		double fz = Math.cos(yaw);
		double sx = -fz;
		double sz = fx;
		DustParticleOptions d = new DustParticleOptions(0xFF5CA8, 1.1f);
		DustParticleOptions eye = new DustParticleOptions(0xFFFFFF, 0.7f);
		double y = p.getY() + 0.12;
		double[][] pts = {
			{0.6, 0}, {0.35, 0.1}, {0.35, -0.1}, {0.1, 0.2}, {0.1, -0.2}, {0.1, 0}, {-0.15, 0.3}, {-0.15, -0.3}, {-0.15, 0},
			{-0.4, 0.15}, {-0.4, -0.15}, {-0.55, 0.05}, {-0.55, -0.05}};
		for (double[] q : pts) {
			level.sendParticles(d, p.getX() + fx * q[0] + sx * q[1], y, p.getZ() + fz * q[0] + sz * q[1], 1, 0, 0, 0, 0);
		}
		level.sendParticles(eye, p.getX() + fx * 0.3 + sx * 0.1, y + 0.05, p.getZ() + fz * 0.3 + sz * 0.1, 1, 0, 0, 0, 0);
		level.sendParticles(eye, p.getX() + fx * 0.3 - sx * 0.1, y + 0.05, p.getZ() + fz * 0.3 - sz * 0.1, 1, 0, 0, 0, 0);
	}

	private static void sendHud(ServerPlayer p, PS ps, long now) {
		int down = ps.down(now) ? (int) (ps.downUntil - now) : 0;
		String s = ps.hp + "," + (int) Math.round(ps.tank) + "," + down + "," + bossHp + "," + bossMax + ","
			+ FpsMath.phase(bossHp, bossMax) + "," + ps.kills + "," + (int) Math.floor(ps.special) + ","
			+ (int) Math.round(FpsPaint.pinkRatio() * 1000) + "," + (int) Math.round(FpsPaint.purpleRatio() * 1000) + ","
			+ step.ordinal() + "," + (ps.squid ? 1 : 0);
		Director.effect(p, "fps.hud", s);
	}

	// ---------- 被弾・ダウン ----------

	private static void hurt(ServerPlayer p, int amount, Vec3 from) {
		PS ps = ps(p);
		long now = now();
		if (ps.down(now) || now < ps.invulnUntil || step != Step.FIGHT) return;
		ps.hp = Math.max(0, ps.hp - amount);
		ps.lastHurt = now;
		ps.invulnUntil = now + FpsMath.HIT_GRACE;
		Vec3 d = from.subtract(p.position());
		Director.effect(p, "fps.hurt", String.format(java.util.Locale.ROOT, "%.2f,%.2f", d.x, d.z));
		level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PLAYER_HURT, SoundSource.PLAYERS, 1.0f, 1.0f);
		if (ps.hp <= 0) knockDown(p, ps, now);
		sendHud(p, ps, now);
	}

	/** 紫の床のじわじわダメージ（無敵時間なし・矢印も出さない）。 */
	private static void chip(ServerPlayer p, PS ps, int amount, long now) {
		if (ps.down(now)) return;
		ps.hp = Math.max(0, ps.hp - amount);
		ps.lastHurt = now;
		if (ps.hp <= 0) knockDown(p, ps, now);
	}

	private static void knockDown(ServerPlayer p, PS ps, long now) {
		ps.downUntil = now + FpsMath.DOWN_TICKS;
		ps.squid = false;
		p.removeEffect(MobEffects.INVISIBILITY);
		p.removeEffect(MobEffects.SPEED);
		p.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, FpsMath.DOWN_TICKS + 5, 9, false, false, false));
		level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.6f, 0.6f);
	}

	private static void revive(ServerPlayer p, PS ps, long now) {
		ps.hp = FpsMath.PLAYER_MAX_HP;
		ps.tank = FpsMath.TANK_MAX;
		ps.downUntil = 0;
		ps.invulnUntil = now + FpsMath.REVIVE_GRACE;
		p.removeEffect(MobEffects.SLOWNESS);
		Stage.tp(p, "arena.spawn");
		level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.7f, 1.4f);
		level.sendParticles(ParticleTypes.HEART, p.getX(), p.getY() + 1, p.getZ(), 6, 0.4, 0.5, 0.4, 0.0);
	}

	private static List<ServerPlayer> alive(List<ServerPlayer> players, long now) {
		List<ServerPlayer> out = new ArrayList<>();
		for (ServerPlayer p : players) {
			if (!ps(p).down(now)) out.add(p);
		}
		return out;
	}

	private static ServerPlayer nearest(List<ServerPlayer> list, Vec3 from) {
		ServerPlayer best = null;
		double bd = Double.MAX_VALUE;
		for (ServerPlayer p : list) {
			double d = p.position().distanceToSqr(from);
			if (d < bd) {
				bd = d;
				best = p;
			}
		}
		return best;
	}

	// ---------- JIGEN（約 9.5 秒） ----------

	private static void tickJigen(MinecraftServer s, long now) {
		long age = now - stepStart;
		if (age == 90) spawnBoss(s, groundY + 34);
		ActorEntity b = bossEntity();
		if (b != null && age >= 100 && age <= 170) {
			// 空からゆっくり降りてきて着地
			double p = (age - 100) / 70.0;
			double e = 1 - Math.pow(1 - p, 2);
			double y = (groundY + 34) + (groundY + 0.2 - (groundY + 34)) * e;
			b.setPos(b.getX(), y, b.getZ());
			b.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
			face(b, 0, 1);
			if (age % 4 == 0) level.sendParticles(ParticleTypes.CLOUD, b.getX(), y, b.getZ(), 6, 1.5, 0.3, 1.5, 0.02);
		}
		if (b != null && age == 170) {
			level.sendParticles(ParticleTypes.POOF, b.getX(), groundY + 0.5, b.getZ(), 80, 4.0, 0.3, 4.0, 0.15);
			level.sendParticles(ParticleTypes.EXPLOSION, b.getX(), groundY + 0.5, b.getZ(), 6, 3.0, 0.2, 3.0, 0.0);
			level.playSound(null, b.getX(), groundY, b.getZ(), SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 3.0f, 0.5f);
			b.say("ふふ…遊んであげる。", 60);
		}
		if (age >= JIGEN_TICKS) {
			// ジゲンシンカの驚きのあと、操作が始まる直前に「遊び方」を出す
			step = Step.HOWTO;
			stepStart = now;
			howtoAcked.clear();
			howtoShort = Director.flag(s, "fps.howto") > 0;
			Director.setFlag(s, "fps.howto", 1);
			Director.effect(s, "fps.howto", howtoShort ? "short" : "full");
		}
	}

	private static final java.util.Set<UUID> howtoAcked = new java.util.HashSet<>();
	private static boolean howtoShort = false;
	private static long readyStart = 0;

	static void howtoRead(ServerPlayer p) {
		if (!active || step != Step.HOWTO) return;
		howtoAcked.add(p.getUUID());
	}

	/** 全員がキーで閉じるまで待つ（自動では閉じない）。 */
	private static void tickHowto(MinecraftServer s, long now) {
		boolean all = true;
		for (ServerPlayer p : Director.party(s)) {
			if (p.level() == level && !howtoAcked.contains(p.getUUID())) all = false;
		}
		if (!all) return;
		step = Step.READY;
		stepStart = now;
		Director.effect(s, "fps.howto", "close");
		Director.telop(s, "Ready…", "", 0xFFE04A, 38);
		level.playSound(null, center.x, groundY, center.z, SoundEvents.NOTE_BLOCK_PLING, SoundSource.MASTER, 1.5f, 1.0f);
	}

	private static void tickReady(MinecraftServer s, long now) {
		if (now - stepStart >= 40) {
			level.playSound(null, center.x, groundY, center.z, SoundEvents.NOTE_BLOCK_PLING, SoundSource.MASTER, 1.5f, 1.8f);
			step = Step.FIGHT;
			stepStart = now;
			nextAttack = now + 80;
			move = Move.RECOVER;
			moveStart = now;
			recoverFromY = groundY + 0.25;
			for (ServerPlayer p : Director.party(s)) {
				p.removeEffect(MobEffects.SLOWNESS);
				ps(p).freeze = null;
			}
			Director.telop(s, "GO!", "床をピンクに塗ろう（しゃがむと自分の色に潜れる）", 0xFF5CA8, 70);
		}
	}

	private static void spawnBoss(MinecraftServer s, double y) {
		ActorEntity b = Actors.spawn(level, new Vec3(center.x, y, center.z), 0f, "heroine_giant", name(), "fps.boss");
		if (b == null) {
			Zenbumori.LOGGER.warn("fps: boss spawn failed");
			return;
		}
		b.setActorScale(4.0);
		b.setNoGravity(true);
		boss = b;
		int n = Math.max(1, s.getPlayerList().getPlayers().size());
		bossMax = FpsMath.bossMaxHp(n);
		bossHpF = bossMax;
		bossHp = bossMax;
		lastPhase = 1;
	}

	/**
	 * セーブ→再開で、あとから読み込まれた古い fps.boss・分身を消す。
	 * 今のボス（boss）と今の分身（CLONES）以外の fps. の実体は全部ゴミ。
	 */
	private static void sweepStale(MinecraftServer s) {
		for (ActorEntity a : Actors.find(s, "fps.")) {
			if (a == boss || CLONES.contains(a)) continue;
			a.discard();
		}
	}

	private static ActorEntity bossEntity() {
		if (boss != null && !boss.isRemoved()) return boss;
		if (server == null) return null;
		List<ActorEntity> l = Actors.find(server, "fps.boss");
		boss = l.isEmpty() ? null : l.get(0);
		return boss;
	}

	// ---------- FIGHT ----------

	private static void tickFight(MinecraftServer s, List<ServerPlayer> players, long now) {
		ActorEntity b = bossEntity();
		if (b == null) {
			if (bossMax == 0 || bossHp <= 0) return;
			spawnBoss(s, hoverY); // 消えてしまった場合は出し直す（HP は保つ）
			bossHpF = bossHp = Math.max(1, bossHp);
			return;
		}
		int phase = FpsMath.phase(bossHp, bossMax);
		if (phase != lastPhase) {
			lastPhase = phase;
			if (phase == 2) {
				Director.telop(s, "だんかい 2", name() + "が雨とぶんしんを使いはじめた！", 0xFF8A3C, 50);
				b.say("もっと…もっと私を見てぇ！", 60);
			} else {
				Director.telop(s, "だんかい 3", name() + "の しょうげきは に気をつけて！（ジャンプでかわす）", 0xFF2E4E, 60);
				b.say("愛が…止まらないの…！！", 60);
			}
			level.playSound(null, b.getX(), b.getY() + 3, b.getZ(), SoundEvents.ENDER_DRAGON_GROWL, SoundSource.HOSTILE, 2.0f, 1.3f);
			// 段階が変わったら少し間をあける（ツッコミしろ）
			nextAttack = Math.max(nextAttack, now + 90);
			INKS.removeIf(k -> k.boss);
		}
		List<ServerPlayer> targets = alive(players, now);
		ServerPlayer target = nearest(targets, b.position());

		switch (move) {
			case HOVER -> {
				moveBoss(b, phase, now);
				if (target != null && now >= nextAttack) startAttack(b, target, phase, now);
			}
			case TELE -> tickTele(b, now);
			case DASH -> tickDash(b, targets, now);
			case RECOVER -> tickRecover(b, phase, now);
			case SHOCK -> tickShock(b, targets, phase, now);
		}
		if (target != null && (move == Move.HOVER || move == Move.RECOVER)) face(b, target.getX() - b.getX(), target.getZ() - b.getZ());

		tickInks(targets);
		tickDrops(targets, now);
		tickClones(targets, now);

		if (bossHp <= 0) startDying(s, b, now);
	}

	private static void face(ActorEntity b, double dx, double dz) {
		float yaw = FpsMath.yawTo(dx, dz);
		b.setYRot(yaw);
		b.setYHeadRot(yaw);
		b.setYBodyRot(yaw);
	}

	private static void moveBoss(ActorEntity b, int phase, long now) {
		Vec3 wp = WAYPOINTS.get(wpIndex % WAYPOINTS.size());
		Vec3 pos = b.position();
		double bob = Math.sin(now * 0.08) * 0.5;
		Vec3 to = new Vec3(wp.x - pos.x, hoverY + bob - pos.y, wp.z - pos.z);
		double dist = to.length();
		double sp = FpsMath.bossSpeed(phase);
		Vec3 np;
		if (dist <= sp) {
			np = new Vec3(wp.x, hoverY + bob, wp.z);
			wpIndex = (wpIndex + 1 + (int) ((now / 7) % Math.max(1, WAYPOINTS.size() - 1))) % WAYPOINTS.size();
		} else {
			np = pos.add(to.scale(sp / dist));
		}
		b.setPos(np.x, np.y, np.z);
		b.setDeltaMovement(Vec3.ZERO);
	}

	private static void startAttack(ActorEntity b, ServerPlayer target, int phase, long now) {
		int[] pat = FpsMath.attackPattern(phase);
		int kind = pat[attackCount % pat.length];
		attackCount++;
		if (kind == 3 && aliveClones() >= FpsMath.CLONES_PER_ATTACK) kind = 0;
		long interval = FpsMath.attackInterval(phase);
		switch (kind) {
			case 1 -> startDash(b, target, now);
			case 2 -> {
				startRain(b, target, now);
				nextAttack = now + interval;
			}
			case 3 -> {
				spawnClones(b, now);
				nextAttack = now + interval;
			}
			case 4 -> startShock(b, now);
			default -> {
				fireBlobs(b, target, phase);
				nextAttack = now + interval;
			}
		}
	}

	// ----- インクの塊（山なりに飛ばす） -----

	private static void fireBlobs(ActorEntity b, ServerPlayer target, int phase) {
		int n = FpsMath.heartCount(phase);
		Vec3 mouth = b.position().add(0, 6.0, 0);
		double g = 0.05;
		int T = 30;
		Random rnd = new Random(now() * 17 + 3);
		for (int i = 0; i < n; i++) {
			double ox = n == 1 ? 0 : (i - (n - 1) / 2.0) * 3.5 + (rnd.nextDouble() - 0.5);
			double oz = n == 1 ? 0 : (rnd.nextDouble() - 0.5) * 3.0;
			Vec3 tp = new Vec3(target.getX() + ox, target.getY() + 0.3, target.getZ() + oz);
			Vec3 d = tp.subtract(mouth);
			double vy = (d.y + g * T * (T + 1) / 2.0) / T;
			Vec3 vel = new Vec3(d.x / T, vy, d.z / T);
			INKS.add(new Ink(mouth, vel, true, null, g, T + 20, 2.8));
		}
		b.say("ハートのインク、くらいなさい！", 30);
		level.playSound(null, mouth.x, mouth.y, mouth.z, SoundEvents.GHAST_SHOOT, SoundSource.HOSTILE, 2.0f, 1.4f);
	}

	// ----- インクの雨 -----

	private static void startRain(ActorEntity b, ServerPlayer target, long now) {
		Random rnd = new Random(now * 13 + 7);
		for (int i = 0; i < 7; i++) {
			double ang = rnd.nextDouble() * Math.PI * 2;
			double r = rnd.nextDouble() * 7.0;
			Vec3 pos = new Vec3(target.getX() + Math.cos(ang) * r, groundY + 0.2, target.getZ() + Math.sin(ang) * r);
			DROPS.add(new Drop(pos, now + 36 + i * 5));
		}
		b.say("雨よ、ふれ！", 40);
		level.playSound(null, b.getX(), b.getY() + 4, b.getZ(), SoundEvents.EVOKER_PREPARE_ATTACK, SoundSource.HOSTILE, 2.0f, 1.0f);
	}

	private static void tickDrops(List<ServerPlayer> targets, long now) {
		DustParticleOptions purple = new DustParticleOptions(0x8A3CD8, 1.3f);
		Iterator<Drop> it = DROPS.iterator();
		while (it.hasNext()) {
			Drop d = it.next();
			if (now >= d.at()) {
				it.remove();
				FpsPaint.splat(level, new Vec3(d.pos().x, groundY - 0.3, d.pos().z), 2.4, FpsPaint.PURPLE);
				level.sendParticles(new DustParticleOptions(0x8A3CD8, 2.0f), d.pos().x, groundY + 1, d.pos().z, 18, 0.6, 1.2, 0.6, 0.0);
				level.playSound(null, d.pos().x, groundY, d.pos().z, SoundEvents.SLIME_BLOCK_BREAK, SoundSource.HOSTILE, 1.0f, 0.8f);
				for (ServerPlayer p : targets) {
					double dx = p.getX() - d.pos().x;
					double dz = p.getZ() - d.pos().z;
					if (dx * dx + dz * dz < 2.6 * 2.6 && p.getY() < groundY + 2.5) hurt(p, ps(p).squid ? 3 : 6, d.pos());
				}
			} else if (now % 3 == 0) {
				// 落ちる場所の予告の輪
				for (int i = 0; i < 10; i++) {
					double a = Math.PI * 2 * i / 10;
					level.sendParticles(purple, d.pos().x + Math.cos(a) * 2.3, groundY + 0.15, d.pos().z + Math.sin(a) * 2.3, 1, 0, 0, 0, 0);
				}
				level.sendParticles(purple, d.pos().x, groundY + 6 - (d.at() - now) * 0.12, d.pos().z, 1, 0.1, 0.1, 0.1, 0);
			}
		}
	}

	// ----- しょうげきは -----

	private static void startShock(ActorEntity b, long now) {
		move = Move.SHOCK;
		moveStart = now;
		shockCenter = new Vec3(b.getX(), groundY, b.getZ());
		SHOCK_HIT.clear();
		b.say("ジャンプして避けて！", 40);
		level.playSound(null, b.getX(), b.getY() + 3, b.getZ(), SoundEvents.WARDEN_AGITATED, SoundSource.HOSTILE, 2.0f, 0.8f);
	}

	private static void tickShock(ActorEntity b, List<ServerPlayer> targets, int phase, long now) {
		long age = now - moveStart - 28; // 28 tick の予兆のあとに広がる
		DustParticleOptions purple = new DustParticleOptions(0x8A3CD8, 1.8f);
		if (age < 0) {
			double y = b.getY() + (groundY + 2.0 - b.getY()) * 0.12;
			b.setPos(b.getX(), y, b.getZ());
			b.setDeltaMovement(Vec3.ZERO);
			if (now % 2 == 0) {
				double r = 2 + (age + 28) * 0.1;
				for (int i = 0; i < 12; i++) {
					double a = Math.PI * 2 * i / 12;
					level.sendParticles(purple, shockCenter.x + Math.cos(a) * r, groundY + 0.3, shockCenter.z + Math.sin(a) * r, 1, 0, 0, 0, 0);
				}
			}
			return;
		}
		if (age == 0) level.playSound(null, shockCenter.x, groundY, shockCenter.z, SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 3.0f, 0.6f);
		double r = 3 + 0.9 * age;
		for (int i = 0; i < 36; i++) {
			double a = Math.PI * 2 * i / 36;
			level.sendParticles(purple, shockCenter.x + Math.cos(a) * r, groundY + 0.4, shockCenter.z + Math.sin(a) * r, 1, 0, 0.1, 0, 0);
		}
		if (age % 2 == 0) {
			for (int i = 0; i < 8; i++) {
				double a = Math.PI * 2 * i / 8 + age * 0.3;
				FpsPaint.splat(level, new Vec3(shockCenter.x + Math.cos(a) * r, groundY - 0.3, shockCenter.z + Math.sin(a) * r), 1.6, FpsPaint.PURPLE);
			}
		}
		for (ServerPlayer p : targets) {
			if (SHOCK_HIT.contains(p.getUUID())) continue;
			double d = Math.hypot(p.getX() - shockCenter.x, p.getZ() - shockCenter.z);
			if (Math.abs(d - r) < 1.4 && p.getY() < groundY + 0.9) {
				SHOCK_HIT.add(p.getUUID());
				hurt(p, FpsMath.SHOCK_DAMAGE, shockCenter);
			}
		}
		if (age >= 45) {
			move = Move.RECOVER;
			moveStart = now;
			recoverFromY = b.getY();
		}
	}

	// ----- 突進 -----

	private static void startDash(ActorEntity b, ServerPlayer target, long now) {
		Vec3 d = new Vec3(target.getX() - b.getX(), 0, target.getZ() - b.getZ());
		if (d.lengthSqr() < 1e-4) d = new Vec3(1, 0, 0);
		dashDir = d.normalize();
		dashStart = new Vec3(b.getX(), 0, b.getZ());
		dashLen = Math.min(60.0, FpsMath.maxTravel(dashStart.x, dashStart.z, dashDir.x, dashDir.z, center.x, center.z, ARENA_HALF));
		dashLen = Math.max(dashLen, 14.0);
		DASH_HIT.clear();
		move = Move.TELE;
		moveStart = now;
		face(b, dashDir.x, dashDir.z);
		b.say("いくわよ…っ！", 40);
		level.playSound(null, b.getX(), b.getY() + 3, b.getZ(), SoundEvents.WARDEN_AGITATED, SoundSource.HOSTILE, 2.0f, 1.2f);
	}

	private static void tickTele(ActorEntity b, long now) {
		long age = now - moveStart;
		double p = Math.min(1.0, age / (double) DASH_TELE_TICKS);
		double ease = p * p;
		double y = hoverY + (groundY + 0.25 - hoverY) * ease;
		b.setPos(b.getX(), y, b.getZ());
		b.setDeltaMovement(Vec3.ZERO);
		face(b, dashDir.x, dashDir.z);
		if (age % 2 == 0) {
			DustParticleOptions red = new DustParticleOptions(0xB040FF, 1.4f);
			for (double t = 2.0; t < dashLen + 4; t += 2.0) {
				Vec3 q = dashStart.add(dashDir.scale(t));
				level.sendParticles(red, q.x, groundY + 0.2, q.z, 1, 0.25, 0.0, 0.25, 0.0);
			}
		}
		if (age >= DASH_TELE_TICKS) {
			move = Move.DASH;
			moveStart = now;
			level.playSound(null, b.getX(), b.getY() + 3, b.getZ(), SoundEvents.ENDER_DRAGON_GROWL, SoundSource.HOSTILE, 2.5f, 1.0f);
		}
	}

	private static void tickDash(ActorEntity b, List<ServerPlayer> targets, long now) {
		long age = now - moveStart;
		double traveled = DASH_SPEED * (age + 1);
		double t = Math.min(traveled, dashLen);
		Vec3 pos = dashStart.add(dashDir.scale(t));
		b.setPos(pos.x, groundY + 0.25, pos.z);
		b.setDeltaMovement(Vec3.ZERO);
		level.sendParticles(new DustParticleOptions(0x8A3CD8, 2.0f), pos.x, groundY + 0.5, pos.z, 8, 1.5, 0.3, 1.5, 0.0);
		if (age % 2 == 0) FpsPaint.splat(level, new Vec3(pos.x, groundY - 0.3, pos.z), 2.8, FpsPaint.PURPLE);
		for (ServerPlayer p : targets) {
			if (DASH_HIT.contains(p.getUUID())) continue;
			double dx = p.getX() - pos.x;
			double dz = p.getZ() - pos.z;
			if (dx * dx + dz * dz < 2.6 * 2.6 && p.getY() < b.getY() + FpsMath.BOSS_HEIGHT && p.getY() > b.getY() - 2) {
				DASH_HIT.add(p.getUUID());
				hurt(p, FpsMath.DASH_DAMAGE, pos);
				Vec3 side = new Vec3(-dashDir.z, 0, dashDir.x);
				if (dx * side.x + dz * side.z < 0) side = side.scale(-1);
				p.setDeltaMovement(side.x * 0.9, 0.45, side.z * 0.9);
				p.hurtMarked = true;
			}
		}
		if (traveled >= dashLen) {
			move = Move.RECOVER;
			moveStart = now;
			recoverFromY = groundY + 0.25;
		}
	}

	private static void tickRecover(ActorEntity b, int phase, long now) {
		long age = now - moveStart;
		double p = Math.min(1.0, age / (double) DASH_RECOVER_TICKS);
		double e = 1 - (1 - p) * (1 - p);
		b.setPos(b.getX(), recoverFromY + (hoverY - recoverFromY) * e, b.getZ());
		b.setDeltaMovement(Vec3.ZERO);
		if (age >= DASH_RECOVER_TICKS) {
			move = Move.HOVER;
			if (nextAttack < now) nextAttack = now + FpsMath.attackInterval(phase);
		}
	}

	// ----- 分身（床を塗り返す） -----

	private static int aliveClones() {
		CLONES.removeIf(c -> c.isRemoved());
		return CLONES.size();
	}

	private static void spawnClones(ActorEntity b, long now) {
		int n = FpsMath.CLONES_PER_ATTACK;
		for (int i = 0; i < n; i++) {
			double a = Math.PI * 2 * i / n + now * 0.01;
			Vec3 pos = new Vec3(b.getX() + Math.cos(a) * 3.5, groundY, b.getZ() + Math.sin(a) * 3.5);
			ActorEntity c = Actors.spawn(level, pos, 0f, "heroine", null, "fps.clone");
			if (c == null) continue;
			c.setActorScale(0.9);
			CLONES.add(c);
			CLONE_HP.put(c.getUUID(), FpsMath.CLONE_HP);
			CLONE_BORN.put(c.getUUID(), now);
			level.sendParticles(ParticleTypes.HEART, pos.x, pos.y + 1, pos.z, 6, 0.4, 0.6, 0.4, 0.0);
		}
		b.say("ちっちゃい私が、床を塗り返すわよ！", 50);
		level.playSound(null, b.getX(), b.getY() + 3, b.getZ(), SoundEvents.EVOKER_PREPARE_SUMMON, SoundSource.HOSTILE, 2.0f, 1.4f);
	}

	private static void tickClones(List<ServerPlayer> targets, long now) {
		Iterator<ActorEntity> it = CLONES.iterator();
		while (it.hasNext()) {
			ActorEntity c = it.next();
			if (c.isRemoved()) {
				it.remove();
				continue;
			}
			long born = CLONE_BORN.getOrDefault(c.getUUID(), now);
			if (now - born > 400) {
				killClone(c);
				it.remove();
				continue;
			}
			if ((now + c.getId()) % 12 == 0) {
				FpsPaint.splat(level, new Vec3(c.getX(), groundY - 0.3, c.getZ()), 1.9, FpsPaint.PURPLE);
			}
			ServerPlayer t = nearest(targets, c.position());
			if (t == null) continue;
			if ((now + c.getId()) % 5 == 0) c.getNavigation().moveTo(t, 0.9);
			double dx = t.getX() - c.getX();
			double dz = t.getZ() - c.getZ();
			if (dx * dx + dz * dz < 1.5 * 1.5 && Math.abs(t.getY() - c.getY()) < 2.0) {
				hurt(t, FpsMath.CLONE_DAMAGE, c.position());
				killClone(c);
				it.remove();
			}
		}
	}

	// ---------- DYING / CURSE ----------

	private static void startDying(MinecraftServer s, ActorEntity b, long now) {
		step = Step.DYING;
		stepStart = now;
		INKS.clear();
		DROPS.clear();
		for (ActorEntity c : new ArrayList<>(CLONES)) {
			if (!c.isRemoved()) killClone(c);
		}
		CLONES.clear();
		move = Move.HOVER;
		Director.objective(s, "");
		Director.telop(s, "Finish!", "", 0xFFE04A, 40);
		level.playSound(null, b.getX(), b.getY() + 3, b.getZ(), SoundEvents.NOTE_BLOCK_PLING, SoundSource.MASTER, 2.0f, 0.8f);
		level.playSound(null, b.getX(), b.getY() + 3, b.getZ(), SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 1.5f, 0.7f);
		for (ServerPlayer p : Director.party(s)) {
			PS ps = ps(p);
			ps.downUntil = 0;
			ps.squid = false;
			p.removeEffect(MobEffects.SLOWNESS);
			p.removeEffect(MobEffects.INVISIBILITY);
			p.removeEffect(MobEffects.SPEED);
			sendHud(p, ps, now);
		}
	}

	private static void tickDying(MinecraftServer s, long now) {
		long age = now - stepStart;
		ActorEntity b = bossEntity();
		if (age == 45 && b != null) {
			// 「Finish!」のあとの間をおいて、捨て台詞
			b.say(CURSE_LINE, 100);
			Director.telop(s, CURSE_LINE, name(), 0xFF2040, 90);
			level.playSound(null, b.getX(), b.getY() + 3, b.getZ(), SoundEvents.ENDER_DRAGON_GROWL, SoundSource.HOSTILE, 3.0f, 0.5f);
		}
		if (b != null) {
			// ゆっくり落ちる
			double target = groundY + 0.3;
			double sink = Math.min(0.06, Math.max(0.01, (b.getY() - target) * 0.035));
			b.setPos(b.getX(), Math.max(target, b.getY() - sink), b.getZ());
			b.setDeltaMovement(Vec3.ZERO);
			b.setYRot(b.getYRot() + 4f);
			b.setYBodyRot(b.getYRot());
			b.setYHeadRot(b.getYRot());
			if (age % 3 == 0) {
				level.sendParticles(ParticleTypes.HEART, b.getX(), b.getY() + 3.5, b.getZ(), 3, 1.2, 3.0, 1.2, 0.0);
				level.sendParticles(ParticleTypes.SOUL, b.getX(), b.getY() + 3.5, b.getZ(), 2, 1.2, 3.0, 1.2, 0.02);
			}
			if (age == 60) {
				level.sendParticles(ParticleTypes.EXPLOSION, b.getX(), b.getY() + 3.5, b.getZ(), 6, 1.5, 2.5, 1.5, 0.0);
				level.playSound(null, b.getX(), b.getY() + 3, b.getZ(), SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 1.5f, 0.6f);
			}
		}
		if (age >= DYING_TICKS) {
			step = Step.CURSE;
			stepStart = now;
			Director.effect(s, "fps.curse", name());
		}
	}

	private static void tickCurse(MinecraftServer s, long now) {
		if (now - stepStart >= CURSE_TICKS) {
			Director.advance(s);
		}
	}
}
