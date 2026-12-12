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

/**
 * FPS 章の本体（サーバー）。ジゲンシンカ演出 → ボス戦 → 撃破（スロー）→ 呪い演出 → HORROR。
 * 状態は static（章は 1 つしか同時に動かない）。enter で作り直し、exit で全部片付ける。
 */
public final class FpsGame {
	private FpsGame() {}

	/** 章の進み。 */
	enum Step { JIGEN, FIGHT, DYING, CURSE }

	/** ボスの動き。 */
	enum Move { HOVER, TELE, DASH, RECOVER }

	static final class PS {
		int hp = FpsMath.PLAYER_MAX_HP;
		int ammo = FpsMath.MAG;
		int kills = 0;
		long reloadEnd = 0;
		long nextShot = 0;
		long downUntil = 0;
		long invulnUntil = 0;
		long lastHurt = -1000;
		Vec3 freeze = null;

		boolean down(long now) {
			return downUntil > now;
		}
	}

	static final class Heart {
		Vec3 pos;
		final Vec3 vel;
		int age = 0;

		Heart(Vec3 pos, Vec3 vel) {
			this.pos = pos;
			this.vel = vel;
		}
	}

	static final String CURSE_LINE = "このままで済むと思わないことね…呪ってやる…！！";
	static final int JIGEN_TICKS = 60;
	static final int DYING_TICKS = 110;
	static final int CURSE_TICKS = 46;
	static final int DASH_TELE_TICKS = 30;
	static final int DASH_RECOVER_TICKS = 25;
	static final double DASH_SPEED = 1.2;
	static final double ARENA_HALF = 26.0;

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

	private static final Map<UUID, PS> PLAYERS = new HashMap<>();
	private static final List<Heart> HEARTS = new ArrayList<>();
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
			if (Math.abs(c.pos().x - center.x) <= ARENA_HALF + 4 && Math.abs(c.pos().z - center.z) <= ARENA_HALF + 4) {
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
		for (ServerPlayer p : Director.party(s)) {
			removeWeapon(p);
			p.getAbilities().invulnerable = false;
			p.onUpdateAbilities();
			p.removeEffect(MobEffects.SLOWNESS);
			Director.effect(p, "fps.reset", "");
		}
		Director.objective(s, "");
		clearState();
		server = null;
		level = null;
	}

	private static void clearState() {
		boss = null;
		bossHp = 0;
		bossMax = 0;
		lastPhase = 1;
		move = Move.HOVER;
		attackCount = 0;
		nextAttack = 0;
		wpIndex = 0;
		DASH_HIT.clear();
		PLAYERS.clear();
		HEARTS.clear();
		CLONES.clear();
		CLONE_HP.clear();
		CLONE_BORN.clear();
		WAYPOINTS.clear();
	}

	private static PS ps(ServerPlayer p) {
		return PLAYERS.computeIfAbsent(p.getUUID(), k -> new PS());
	}

	private static void setup(ServerPlayer p) {
		PS ps = ps(p);
		ps.hp = FpsMath.PLAYER_MAX_HP;
		ps.ammo = FpsMath.MAG;
		ps.reloadEnd = 0;
		ps.downUntil = 0;
		ps.freeze = null;
		p.getAbilities().invulnerable = true;
		p.onUpdateAbilities();
		p.getFoodData().setFoodLevel(20);
		ensureWeapon(p);
		if (step == Step.JIGEN) {
			p.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, JIGEN_TICKS + 20, 9, false, false, false));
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
		if (ps.down(now) || now < ps.nextShot || ps.reloadEnd > 0) return;
		if (ps.ammo <= 0) {
			startReload(p, ps, now);
			return;
		}
		ps.nextShot = now + FpsMath.FIRE_INTERVAL;
		ps.ammo--;

		Vec3 eye = p.getEyePosition();
		Vec3 dir = p.getLookAngle().normalize();
		double range = 70.0;
		Vec3 far = eye.add(dir.scale(range));
		BlockHitResult br = level.clip(new ClipContext(eye, far, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		double blockDist = br.getType() == HitResult.Type.MISS ? range : br.getLocation().distanceTo(eye);

		double bestT = blockDist;
		ActorEntity bestClone = null;
		boolean bestBoss = false;
		boolean head = false;
		ActorEntity b = bossEntity();
		if (b != null && bossHp > 0) {
			double x0 = b.getX() - FpsMath.BOSS_HALF_WIDTH;
			double y0 = b.getY();
			double z0 = b.getZ() - FpsMath.BOSS_HALF_WIDTH;
			double t = FpsMath.rayBox(eye.x, eye.y, eye.z, dir.x, dir.y, dir.z,
				x0, y0, z0, x0 + FpsMath.BOSS_HALF_WIDTH * 2, y0 + FpsMath.BOSS_HEIGHT, z0 + FpsMath.BOSS_HALF_WIDTH * 2, bestT);
			if (t >= 0 && t < bestT) {
				bestT = t;
				bestBoss = true;
				head = FpsMath.isHead(eye.y + dir.y * t, y0, y0 + FpsMath.BOSS_HEIGHT);
			}
		}
		for (ActorEntity c : CLONES) {
			if (c.isRemoved()) continue;
			AABB bb = c.getBoundingBox().inflate(0.25);
			double t = FpsMath.rayBox(eye.x, eye.y, eye.z, dir.x, dir.y, dir.z, bb.minX, bb.minY, bb.minZ, bb.maxX, bb.maxY, bb.maxZ, bestT);
			if (t >= 0 && t < bestT) {
				bestT = t;
				bestClone = c;
				bestBoss = false;
				head = FpsMath.isHead(eye.y + dir.y * t, bb.minY, bb.maxY);
			}
		}

		Vec3 end = eye.add(dir.scale(bestT));
		// 弾の線（銃口から着弾点まで）
		Vec3 right = new Vec3(-dir.z, 0, dir.x);
		if (right.lengthSqr() > 1e-6) right = right.normalize();
		Vec3 muzzle = eye.add(dir.scale(0.9)).add(right.scale(0.28)).add(0, -0.24, 0);
		beam(muzzle, end);
		level.sendParticles(ParticleTypes.END_ROD, muzzle.x, muzzle.y, muzzle.z, 2, 0.04, 0.04, 0.04, 0.01);
		level.playSound(null, eye.x, eye.y, eye.z, SoundEvents.NOTE_BLOCK_PLING, SoundSource.PLAYERS, 0.55f, 1.9f);
		level.playSound(null, eye.x, eye.y, eye.z, SoundEvents.FIREWORK_ROCKET_SHOOT, SoundSource.PLAYERS, 0.35f, 1.7f);
		Director.effect(p, "fps.shot", "");

		int dmg = FpsMath.shotDamage(head);
		if (bestBoss) {
			bossHp = Math.max(0, bossHp - dmg);
			level.sendParticles(ParticleTypes.HEART, end.x, end.y, end.z, 2, 0.3, 0.3, 0.3, 0.0);
			level.sendParticles(ParticleTypes.CRIT, end.x, end.y, end.z, head ? 8 : 3, 0.25, 0.25, 0.25, 0.1);
			Director.effect(p, "fps.hit", head ? "2" : "1");
		} else if (bestClone != null) {
			int hp = CLONE_HP.getOrDefault(bestClone.getUUID(), FpsMath.CLONE_HP) - dmg;
			level.sendParticles(ParticleTypes.CRIT, end.x, end.y, end.z, 4, 0.2, 0.2, 0.2, 0.1);
			if (hp <= 0) {
				killClone(bestClone);
				ps.kills++;
				Director.effect(p, "fps.hit", "3");
			} else {
				CLONE_HP.put(bestClone.getUUID(), hp);
				Director.effect(p, "fps.hit", head ? "2" : "1");
			}
		} else if (br.getType() != HitResult.Type.MISS) {
			level.sendParticles(ParticleTypes.ELECTRIC_SPARK, end.x, end.y, end.z, 3, 0.1, 0.1, 0.1, 0.05);
		}
		if (ps.ammo <= 0) startReload(p, ps, now);
		sendHud(p, ps, now);
	}

	private static void beam(Vec3 from, Vec3 to) {
		Vec3 d = to.subtract(from);
		double len = Math.min(d.length(), 40.0);
		if (len < 1.0) return;
		Vec3 u = d.normalize();
		DustParticleOptions dust = new DustParticleOptions(0xFF7AC8, 0.9f);
		for (double t = 1.0; t < len; t += 2.0) {
			Vec3 q = from.add(u.scale(t));
			level.sendParticles(dust, q.x, q.y, q.z, 1, 0, 0, 0, 0);
		}
	}

	private static void startReload(ServerPlayer p, PS ps, long now) {
		if (ps.reloadEnd > 0) return;
		ps.reloadEnd = now + FpsMath.RELOAD_TICKS;
		level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.CROSSBOW_LOADING_START, SoundSource.PLAYERS, 0.8f, 1.2f);
	}

	private static void killClone(ActorEntity c) {
		level.sendParticles(ParticleTypes.POOF, c.getX(), c.getY() + 1, c.getZ(), 10, 0.3, 0.5, 0.3, 0.05);
		level.sendParticles(ParticleTypes.HEART, c.getX(), c.getY() + 1.5, c.getZ(), 4, 0.4, 0.4, 0.4, 0.0);
		CLONE_HP.remove(c.getUUID());
		CLONE_BORN.remove(c.getUUID());
		c.discard();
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

		switch (step) {
			case JIGEN -> tickJigen(s, now);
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

		if (step == Step.JIGEN || step == Step.CURSE) {
			if (ps.freeze == null) ps.freeze = p.position();
			Vec3 pos = p.position();
			double dx = pos.x - ps.freeze.x;
			double dz = pos.z - ps.freeze.z;
			if (dx * dx + dz * dz > 0.09 || Math.abs(pos.y - ps.freeze.y) > 1.5) {
				p.teleportTo(level, ps.freeze.x, ps.freeze.y, ps.freeze.z, Set.<Relative>of(), p.getYRot(), p.getXRot(), true);
			}
		}

		if (p.getY() < groundY - 15) {
			Stage.tp(p, "arena.spawn");
		}

		if (ps.downUntil > 0 && now >= ps.downUntil) {
			revive(p, ps, now);
		}
		if (ps.reloadEnd > 0 && now >= ps.reloadEnd) {
			ps.reloadEnd = 0;
			ps.ammo = FpsMath.MAG;
			level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.CROSSBOW_LOADING_END, SoundSource.PLAYERS, 0.8f, 1.3f);
		}
		if (!ps.down(now) && ps.hp < FpsMath.PLAYER_MAX_HP && now - ps.lastHurt > 80 && now % 10 == 0) {
			ps.hp = Math.min(FpsMath.PLAYER_MAX_HP, ps.hp + 1);
		}
		if (now % 2 == 0) sendHud(p, ps, now);
	}

	private static void sendHud(ServerPlayer p, PS ps, long now) {
		int reload = ps.reloadEnd > 0 ? (int) (100 - Math.max(0, ps.reloadEnd - now) * 100 / FpsMath.RELOAD_TICKS) : -1;
		int down = ps.down(now) ? (int) (ps.downUntil - now) : 0;
		String s = ps.hp + "," + ps.ammo + "," + reload + "," + bossHp + "," + bossMax + "," + FpsMath.phase(bossHp, bossMax)
			+ "," + ps.kills + "," + down + "," + step.ordinal();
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
		if (ps.hp <= 0) {
			ps.downUntil = now + FpsMath.DOWN_TICKS;
			ps.reloadEnd = 0;
			p.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, FpsMath.DOWN_TICKS + 5, 9, false, false, false));
			level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.6f, 0.6f);
		}
		sendHud(p, ps, now);
	}

	private static void revive(ServerPlayer p, PS ps, long now) {
		ps.hp = FpsMath.PLAYER_MAX_HP;
		ps.ammo = FpsMath.MAG;
		ps.reloadEnd = 0;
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

	// ---------- JIGEN ----------

	private static void tickJigen(MinecraftServer s, long now) {
		long age = now - stepStart;
		if (age == 40) spawnBoss(s);
		if (age >= JIGEN_TICKS) {
			step = Step.FIGHT;
			stepStart = now;
			nextAttack = now + 60;
			move = Move.HOVER;
			for (ServerPlayer p : Director.party(s)) {
				p.removeEffect(MobEffects.SLOWNESS);
				ps(p).freeze = null;
			}
			Director.objective(s, name() + "を倒せ！（右クリックで撃つ）");
			Director.telop(s, "ぶっとばせ！", name() + "のハートを撃ち抜け", 0xFF5CA8, 50);
			ActorEntity b = bossEntity();
			if (b != null) b.say("さあ…もっと近くで見て…！", 60);
		}
	}

	private static void spawnBoss(MinecraftServer s) {
		ActorEntity b = Actors.spawn(level, new Vec3(center.x, hoverY, center.z), 0f, "heroine_giant", name(), "fps.boss");
		if (b == null) {
			Zenbumori.LOGGER.warn("fps: boss spawn failed");
			return;
		}
		b.setActorScale(4.0);
		b.setNoGravity(true);
		boss = b;
		int n = Math.max(1, s.getPlayerList().getPlayers().size());
		bossMax = FpsMath.bossMaxHp(n);
		bossHp = bossMax;
		lastPhase = 1;
		level.sendParticles(ParticleTypes.POOF, center.x, hoverY + 3, center.z, 40, 2.0, 3.0, 2.0, 0.1);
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
			spawnBoss(s); // 消えてしまった場合は HP を保ったまま出し直す
			return;
		}
		int phase = FpsMath.phase(bossHp, bossMax);
		if (phase != lastPhase) {
			lastPhase = phase;
			Director.telop(s, "フェーズ " + phase, name() + "の攻撃が激しくなる！", 0xFF3B6B, 40);
			b.say(phase == 2 ? "もっと…もっと私を見てぇ！" : "愛が…止まらないの…！！", 60);
			level.playSound(null, b.getX(), b.getY() + 3, b.getZ(), SoundEvents.ENDER_DRAGON_GROWL, SoundSource.HOSTILE, 2.0f, 1.3f);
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
		}
		if (target != null && move != Move.TELE && move != Move.DASH) face(b, target.getX() - b.getX(), target.getZ() - b.getZ());

		tickHearts(targets);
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
		int kind = attackCount % 4; // ハート → 突進 → ハート → 分身
		attackCount++;
		if (kind == 3 && aliveClones() >= FpsMath.CLONES_PER_ATTACK) kind = 0;
		switch (kind) {
			case 1 -> startDash(b, target, now);
			case 3 -> {
				spawnClones(b, now);
				nextAttack = now + FpsMath.attackInterval(phase);
			}
			default -> {
				fireHearts(b, target, phase);
				nextAttack = now + FpsMath.attackInterval(phase);
			}
		}
	}

	// ----- ハート弾 -----

	private static void fireHearts(ActorEntity b, ServerPlayer target, int phase) {
		int n = FpsMath.heartCount(phase);
		Vec3 mouth = b.position().add(0, 6.0, 0);
		Vec3 aim = target.getEyePosition().subtract(mouth).normalize();
		double sp = FpsMath.heartSpeed(phase);
		for (int i = 0; i < n; i++) {
			double off = (i - (n - 1) / 2.0) * Math.toRadians(16);
			double c = Math.cos(off);
			double sn = Math.sin(off);
			Vec3 dir = new Vec3(aim.x * c - aim.z * sn, aim.y, aim.x * sn + aim.z * c).normalize();
			HEARTS.add(new Heart(mouth.add(dir.scale(1.2)), dir.scale(sp)));
		}
		b.say("ハートビーム！", 30);
		level.playSound(null, mouth.x, mouth.y, mouth.z, SoundEvents.GHAST_SHOOT, SoundSource.HOSTILE, 2.0f, 1.6f);
	}

	private static void tickHearts(List<ServerPlayer> targets) {
		DustParticleOptions pink = new DustParticleOptions(0xFF5CA8, 1.6f);
		long now = now();
		Iterator<Heart> it = HEARTS.iterator();
		while (it.hasNext()) {
			Heart h = it.next();
			h.pos = h.pos.add(h.vel);
			h.age++;
			boolean remove = h.age > 160;
			if (!remove && !level.getBlockState(BlockPos.containing(h.pos.x, h.pos.y, h.pos.z)).isAir()) {
				level.sendParticles(ParticleTypes.HEART, h.pos.x, h.pos.y, h.pos.z, 3, 0.3, 0.3, 0.3, 0.0);
				remove = true;
			}
			if (!remove) {
				for (ServerPlayer p : targets) {
					if (p.getBoundingBox().inflate(0.4).contains(h.pos)) {
						hurt(p, FpsMath.HEART_DAMAGE, h.pos.subtract(h.vel.scale(3)));
						level.sendParticles(ParticleTypes.HEART, h.pos.x, h.pos.y, h.pos.z, 5, 0.3, 0.3, 0.3, 0.0);
						remove = true;
						break;
					}
				}
			}
			if (remove) {
				it.remove();
				continue;
			}
			level.sendParticles(pink, h.pos.x, h.pos.y, h.pos.z, 3, 0.18, 0.18, 0.18, 0.0);
			if (now % 2 == 0) level.sendParticles(ParticleTypes.HEART, h.pos.x, h.pos.y, h.pos.z, 1, 0.1, 0.1, 0.1, 0.0);
		}
	}

	// ----- 突進 -----

	private static void startDash(ActorEntity b, ServerPlayer target, long now) {
		Vec3 d = new Vec3(target.getX() - b.getX(), 0, target.getZ() - b.getZ());
		if (d.lengthSqr() < 1e-4) d = new Vec3(1, 0, 0);
		dashDir = d.normalize();
		dashStart = new Vec3(b.getX(), 0, b.getZ());
		dashLen = Math.min(46.0, FpsMath.maxTravel(dashStart.x, dashStart.z, dashDir.x, dashDir.z, center.x, center.z, ARENA_HALF));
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
			DustParticleOptions red = new DustParticleOptions(0xFF2040, 1.4f);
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
		level.sendParticles(ParticleTypes.POOF, pos.x, groundY + 0.5, pos.z, 6, 1.5, 0.3, 1.5, 0.05);
		for (ServerPlayer p : targets) {
			if (DASH_HIT.contains(p.getUUID())) continue;
			double dx = p.getX() - pos.x;
			double dz = p.getZ() - pos.z;
			if (dx * dx + dz * dz < 2.6 * 2.6 && p.getY() < b.getY() + FpsMath.BOSS_HEIGHT && p.getY() > b.getY() - 2) {
				DASH_HIT.add(p.getUUID());
				hurt(p, FpsMath.DASH_DAMAGE, pos);
				// 横へ弾き飛ばす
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
			nextAttack = now + FpsMath.attackInterval(phase);
		}
	}

	// ----- 分身 -----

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
		b.say("ちっちゃい私が…ぎゅーっ！", 50);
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
			if (now - born > 300) {
				killClone(c);
				it.remove();
				continue;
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
		HEARTS.clear();
		for (ActorEntity c : new ArrayList<>(CLONES)) {
			if (!c.isRemoved()) killClone(c);
		}
		CLONES.clear();
		move = Move.HOVER;
		b.say(CURSE_LINE, 150);
		Director.objective(s, "");
		Director.telop(s, "呪ってやる…！！", CURSE_LINE, 0xFF2040, 100);
		level.playSound(null, b.getX(), b.getY() + 3, b.getZ(), SoundEvents.ENDER_DRAGON_GROWL, SoundSource.HOSTILE, 3.0f, 0.5f);
		for (ServerPlayer p : Director.party(s)) {
			PS ps = ps(p);
			ps.downUntil = 0;
			ps.reloadEnd = 0;
			p.removeEffect(MobEffects.SLOWNESS);
			sendHud(p, ps, now);
		}
	}

	private static void tickDying(MinecraftServer s, long now) {
		long age = now - stepStart;
		ActorEntity b = bossEntity();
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
			Director.effect(s, "fps.curse", "");
		}
	}

	private static void tickCurse(MinecraftServer s, long now) {
		if (now - stepStart >= CURSE_TICKS) {
			Director.advance(s);
		}
	}
}
