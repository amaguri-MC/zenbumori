package amaguri.zenbumori.race;

import amaguri.zenbumori.ActorEntity;
import amaguri.zenbumori.Actors;
import amaguri.zenbumori.ChapterLogic;
import amaguri.zenbumori.Director;
import amaguri.zenbumori.Stage;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundMoveVehiclePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/**
 * RACE の進行（サーバー）。全員をスタートに並べてカートに乗せる → 3,2,1,GO → 3 周。
 * 誰か 1 人でもチビより先にゴールしたら勝ち（→ FIGHT）。チビが先なら 5 秒後にやり直し（負けるたびチビが遅くなる）。
 */
public final class RaceLogic implements ChapterLogic {
	enum Phase { NONE, INTRO, COUNT, RACE, WIN, LOSE }

	static final class Racer {
		final UUID id; // null = チビ
		KartEntity kart;
		final RaceMath.Progress prog = new RaceMath.Progress();
		int color;
		int item = RaceMath.ITEM_NONE;
		long rollUntil;
		int lastLap = 1;
		int slot;

		Racer(UUID id) {
			this.id = id;
		}
	}

	static final int T_THREE = 70, T_GO = 130;

	private Phase phase = Phase.NONE;
	private long phaseStart;
	private long raceStart;
	private final Map<UUID, Racer> racers = new LinkedHashMap<>();
	private Racer chibi;
	private final List<RaceObjEntity> objs = new ArrayList<>();
	private final Random rng = new Random();
	private int tries;
	private int nextSlot;
	/** 遊び方を読んで Space を押した人。 */
	private final java.util.Set<UUID> ready = new java.util.HashSet<>();
	private long chibiBananaAt;

	private static RaceLogic instance;

	RaceLogic() {
		instance = this;
	}

	static RaceLogic get() {
		return instance;
	}

	private long now() {
		return Director.chapterTicks();
	}

	// ---------- 章 ----------

	@Override
	public void enter(MinecraftServer s) {
		cleanup(s);
		Director.objective(s, "");
		setup(s);
	}

	@Override
	public void exit(MinecraftServer s) {
		cleanup(s);
		phase = Phase.NONE;
		Director.effect(s, "race.end", "");
	}

	@Override
	public void join(ServerPlayer player) {
		// tick の ensureRacers が新しい人にカートを用意する
		if (phase == Phase.NONE) return;
		player.setGameMode(GameType.ADVENTURE);
	}

	private void cleanup(MinecraftServer s) {
		ServerLevel lv = Stage.level(s);
		if (lv != null) {
			List<Entity> kill = new ArrayList<>();
			for (Entity e : lv.getAllEntities()) {
				if (e instanceof KartEntity || e instanceof RaceObjEntity) kill.add(e);
			}
			for (Entity e : kill) {
				e.ejectPassengers();
				e.discard();
			}
		}
		Actors.removeTag(s, "race.");
		cutActor = null;
		racers.clear();
		objs.clear();
		chibi = null;
	}

	private void setup(MinecraftServer s) {
		ServerLevel lv = Stage.level(s);
		if (lv == null) return;
		tries = Director.flag(s, "race.tries");
		RaceTrack tr = RaceTrack.get();
		Director.setGameModeAll(s, GameType.ADVENTURE);
		nextSlot = 0;
		// チビ（先頭）
		chibi = new Racer(null);
		chibi.slot = nextSlot++;
		Stage.Point g0 = tr.grid.get(0);
		KartEntity ck = spawnKart(lv, g0.pos(), g0.yaw(), 8);
		ck.setSmall(true);
		ck.role = 1;
		ServerPlayer rep = Director.rep(s);
		ck.setDriverSkin(rep == null ? "" : "player:" + rep.getUUID());
		ck.setCustomName(Component.literal("チビ"));
		ck.setCustomNameVisible(true);
		chibi.kart = ck;
		chibi.color = 8;
		chibi.prog.init(tr.xs, tr.zs, ck.getX(), ck.getZ());
		ck.ai = this::chibiDrive;
		// プレイヤー
		for (ServerPlayer p : Director.party(s)) addRacer(s, p);
		// アイテムボックス
		for (Vec3 p : tr.items) {
			RaceObjEntity box = new RaceObjEntity(RaceInit.OBJ, lv);
			box.setKind(RaceObjEntity.BOX);
			box.snapTo(p.x, p.y + 0.6, p.z, 0, 0);
			lv.addFreshEntity(box);
			objs.add(box);
		}
		// まず遊び方（初回は全文・Space で閉じる。やり直しは 1 行だけ）
		phase = Phase.INTRO;
		phaseStart = now();
		ready.clear();
		chibiBananaAt = now() + 400;
	}

	private KartEntity spawnKart(ServerLevel lv, Vec3 pos, float yaw, int color) {
		KartEntity k = new KartEntity(RaceInit.KART, lv);
		k.snapTo(pos.x, pos.y + 0.1, pos.z, yaw, 0);
		k.setColor(color);
		k.setLocked(phase != Phase.RACE);
		lv.addFreshEntity(k);
		return k;
	}

	private Racer addRacer(MinecraftServer s, ServerPlayer p) {
		ServerLevel lv = Stage.level(s);
		RaceTrack tr = RaceTrack.get();
		Racer r = new Racer(p.getUUID());
		r.slot = nextSlot++;
		Stage.Point g = tr.grid.get(Math.min(r.slot, tr.grid.size() - 1));
		Vec3 pos = g.pos();
		if (r.slot >= tr.grid.size()) pos = pos.add(tr.dir(0).scale(-3.0 * (r.slot - tr.grid.size() + 1)));
		r.color = (r.slot - 1) % 8;
		r.kart = spawnKart(lv, pos, g.yaw(), r.color);
		r.prog.init(tr.xs, tr.zs, pos.x, pos.z);
		racers.put(p.getUUID(), r);
		Stage.tp(p, pos, g.yaw());
		p.setGameMode(GameType.ADVENTURE);
		return r;
	}

	// ---------- 毎 tick ----------

	@Override
	public void tick(MinecraftServer s) {
		ServerLevel lv = Stage.level(s);
		if (lv == null) return;
		if (phase == Phase.NONE || chibi == null) {
			cleanup(s);
			setup(s);
			return;
		}
		long t = now() - phaseStart;
		RaceTrack tr = RaceTrack.get();
		ensureRacers(s, lv, tr);

		switch (phase) {
			case INTRO -> {
				boolean all = true;
				for (ServerPlayer p : Director.party(s)) if (!ready.contains(p.getUUID())) all = false;
				// 全員が Space を押したら（やり直しは 3 秒で。放置対策に 90 秒で進む）
				if ((tries == 0 && all && t >= 20) || (tries > 0 && t >= 60) || t >= 1800) {
					phase = Phase.COUNT;
					phaseStart = now();
					Director.telop(s, "RACE", "逃げるチビをカートで追いかけろ！（3周）", 0xFFD23C, 60);
				}
			}
			case COUNT -> {
				if (t == T_THREE) Director.effect(s, "race.count", "3");
				if (t == T_THREE + 20) Director.effect(s, "race.count", "2");
				if (t == T_THREE + 40) Director.effect(s, "race.count", "1");
				if (t == T_GO) {
					Director.effect(s, "race.count", "GO");
					phase = Phase.RACE;
					raceStart = now();
					forKarts(k -> k.setLocked(false));
				}
			}
			case RACE -> raceTick(s, lv, tr);
			case WIN -> {
				if (cutscene(s, lv, (int) t)) return;
			}
			case LOSE -> {
				// LOSE のあと 2.5 秒の間 → テロップ → もう一度
				if (t == 50) Director.telop(s, "チビに逃げられた…", "もう一度！（チビが少し疲れてきた）", 0x9AB4FF, 80);
				if (t >= 150) {
					cleanup(s);
					setup(s);
					return;
				}
			}
			default -> {
			}
		}
		objTick(s, lv, tr);
		if (now() % 4 == 0) sendHud(s, tr);
	}

	private interface KartFn {
		void run(KartEntity k);
	}

	private void forKarts(KartFn f) {
		for (Racer r : racers.values()) if (r.kart != null && r.kart.isAlive()) f.run(r.kart);
		if (chibi != null && chibi.kart != null && chibi.kart.isAlive()) f.run(chibi.kart);
	}

	/** 全員がカートに乗っているように（降りても乗せ直す・途中参加にカートを出す）。 */
	private void ensureRacers(MinecraftServer s, ServerLevel lv, RaceTrack tr) {
		for (ServerPlayer p : Director.party(s)) {
			Racer r = racers.get(p.getUUID());
			if (r == null) {
				addRacer(s, p);
				continue;
			}
			if (r.kart == null || !r.kart.isAlive()) {
				Vec3 at = tr.point(Math.max(0, r.prog.idx));
				r.kart = spawnKart(lv, at, tr.yawAt(r.prog.idx), r.color);
			}
			if (p.getVehicle() != r.kart) {
				if (p.level() != lv || p.distanceToSqr(r.kart) > 9) {
					Stage.tp(p, r.kart.position(), r.kart.getYRot());
				} else {
					if (p.isPassenger()) p.stopRiding();
					p.startRiding(r.kart, true, true);
				}
			}
		}
		if (chibi.kart == null || !chibi.kart.isAlive()) {
			Vec3 at = tr.point(chibi.prog.idx);
			chibi.kart = spawnKart(lv, at, tr.yawAt(chibi.prog.idx), 8);
			chibi.kart.setSmall(true);
			chibi.kart.role = 1;
			chibi.kart.ai = this::chibiDrive;
			chibi.kart.setCustomName(Component.literal("チビ"));
			chibi.kart.setCustomNameVisible(true);
			ServerPlayer rep = Director.rep(s);
			chibi.kart.setDriverSkin(rep == null ? "" : "player:" + rep.getUUID());
		}
	}

	private void raceTick(MinecraftServer s, ServerLevel lv, RaceTrack tr) {
		int n = tr.size();
		double minY = tr.minY();
		List<Racer> all = new ArrayList<>(racers.values());
		all.add(chibi);
		for (Racer r : all) {
			KartEntity k = r.kart;
			if (k == null || !k.isAlive()) continue;
			r.prog.update(tr.xs, tr.zs, k.getX(), k.getZ());
			// コースアウト・落下：中心線へ戻す
			if (r.prog.lostTicks > 60 || k.getY() < minY - 12) respawn(s, r, tr);
			if (r.prog.finishedTick < 0 && r.prog.finished(n)) {
				r.prog.finishedTick = (int) (now() - raceStart);
				if (r == chibi) {
					if (phase == Phase.RACE) lose(s);
				} else if (phase == Phase.RACE) {
					win(s, r);
				}
			}
			if (r.id != null) {
				int lap = r.prog.lapShown(n);
				if (lap > r.lastLap) {
					r.lastLap = lap;
					ServerPlayer p = s.getPlayerList().getPlayer(r.id);
					if (p != null) Director.effect(p, "race.lap", lap == RaceMath.LAPS ? "FINAL" : String.valueOf(lap));
				}
			}
		}
	}

	private void respawn(MinecraftServer s, Racer r, RaceTrack tr) {
		int i = Math.max(0, r.prog.idx);
		Vec3 at = tr.point(i).add(0, 0.3, 0);
		float yaw = tr.yawAt(i);
		KartEntity k = r.kart;
		k.snapTo(at.x, at.y, at.z, yaw, 0);
		k.setDeltaMovement(Vec3.ZERO);
		k.phys.speed = 0;
		k.phys.vx = k.phys.vz = 0;
		k.phys.yaw = yaw;
		r.prog.lostTicks = 0;
		if (r.id != null) {
			ServerPlayer p = s.getPlayerList().getPlayer(r.id);
			if (p != null) {
				p.connection.send(ClientboundMoveVehiclePacket.fromEntity(k));
				Director.effect(p, "race.respawn", at.x + "," + at.y + "," + at.z + "," + yaw);
			}
		}
	}

	private void win(MinecraftServer s, Racer r) {
		phase = Phase.WIN;
		phaseStart = now();
		forKarts(k -> k.setLocked(true));
		ServerPlayer p = s.getPlayerList().getPlayer(r.id);
		String who = p == null ? "" : p.getName().getString();
		Director.effect(s, "race.finish", "win;" + who);
		Director.setFlag(s, "race.won", 1);
	}

	private void lose(MinecraftServer s) {
		phase = Phase.LOSE;
		phaseStart = now();
		forKarts(k -> k.setLocked(true));
		Director.addFlag(s, "race.tries", 1);
		Director.effect(s, "race.finish", "lose");
	}

	// ---------- 勝った後の演出：チビがカートを降りて震え、キョダイマックス（巨大化）→ 格ゲーへ ----------

	// FINISH のあと 3 秒の間 → 降りる → 震える → 叫ぶ → 2.5 秒の間 → 巨大化 3 秒 → 3 秒の止め → 格ゲーへ（約 14 秒）
	static final int CUT_HOP = 60, CUT_SHOUT = 110, CUT_GROW = 160, CUT_GROW_END = 220, CUT_END = 280;
	private ActorEntity cutActor;
	private Vec3 cutBase;

	/** 戻り値 true で章を進めた。 */
	private boolean cutscene(MinecraftServer s, ServerLevel lv, int t) {
		KartEntity ck = chibi.kart;
		if (t == CUT_HOP && ck != null && ck.isAlive()) {
			ck.setDriverSkin("");
			Vec3 side = new Vec3(-ck.forward().z, 0, ck.forward().x);
			cutBase = ck.position().add(side.scale(1.4));
			ServerPlayer rep = Director.rep(s);
			cutActor = Actors.spawn(lv, ck.position().add(0, 0.4, 0), ck.getYRot() + 90, rep == null ? "heroine" : "player:" + rep.getUUID(), "チビ", "race.chibi");
			if (cutActor != null) {
				cutActor.setActorScale(0.4);
				cutActor.setDeltaMovement(side.scale(0.18).add(0, 0.42, 0));
			}
			sound(lv, ck.position(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, 1f, 1.6f);
			Director.effect(s, "race.cut", cutBase.x + "," + cutBase.y + "," + cutBase.z);
		}
		ActorEntity a = cutActor;
		if (a != null && a.isAlive() && cutBase != null) {
			if (t > CUT_HOP + 12) {
				// 震える（その場で小刻みに）
				double amp = t < CUT_GROW ? 0.05 : 0.02;
				a.snapTo(cutBase.x + (rng.nextDouble() - 0.5) * amp * 2, cutBase.y, cutBase.z + (rng.nextDouble() - 0.5) * amp * 2,
					a.getYRot(), 0);
				a.setDeltaMovement(Vec3.ZERO);
				if (t % 6 == 0) lv.sendParticles(ParticleTypes.SMOKE, cutBase.x, cutBase.y + 0.3, cutBase.z, 3, 0.2, 0.1, 0.2, 0.01);
			}
			if (t == CUT_HOP + 20) a.say("う……うう……", 40);
			if (t == CUT_SHOUT) {
				a.setActorPose(ActorEntity.POSE_ARMS_UP);
				a.say("くそー！こうなったら……キョダイマックス！", 80);
				Director.telop(s, "チビ", "くそー！こうなったら……キョダイマックス！", 0xFF4060, 70);
				sound(lv, cutBase, SoundEvents.PUFFER_FISH_BLOW_UP, 2f, 0.6f);
			}
			if (t == CUT_GROW) {
				Director.effect(s, "race.grow", String.valueOf((CUT_GROW_END - CUT_GROW) * 50));
				sound(lv, cutBase, SoundEvents.WARDEN_SONIC_BOOM, 2f, 0.8f);
				sound(lv, cutBase, SoundEvents.TOTEM_USE, 1.5f, 0.7f);
			}
			if (t >= CUT_GROW && t <= CUT_GROW_END) {
				float k = (t - CUT_GROW) / (float) (CUT_GROW_END - CUT_GROW);
				a.setActorScale(0.4 + 4.6 * k * k);
				if (t % 10 == 0) {
					sound(lv, cutBase, SoundEvents.GENERIC_EXPLODE, 1.5f, 0.45f + k * 0.2f);
					Director.effect(s, "race.shake", "12");
				}
				lv.sendParticles(ParticleTypes.END_ROD, cutBase.x, cutBase.y + 1 + k * 4, cutBase.z, 4, 0.6 + k * 2, 0.6 + k * 3, 0.6 + k * 2, 0.08);
				if (t % 5 == 0) lv.sendParticles(ParticleTypes.EXPLOSION, cutBase.x, cutBase.y, cutBase.z, 2, 1.5 + k * 2, 0.2, 1.5 + k * 2, 0);
			}
			if (t == CUT_GROW_END) sound(lv, cutBase, SoundEvents.RAVAGER_ROAR, 2f, 0.6f);
		}
		if (t >= CUT_END) {
			Director.advance(s);
			return true;
		}
		return false;
	}

	// ---------- チビの運転（サーバー） ----------

	private void chibiDrive(KartEntity k) {
		KartPhysics ph = k.phys;
		RaceTrack tr = RaceTrack.get();
		if (k.locked() || ph.spinTicks > 0) {
			k.drive(false, k.locked(), 0, false);
			k.setVisual(KartEntity.packVisual(ph, 0));
			return;
		}
		int idx = chibi.prog.idx;
		Vec3 tgt = tr.point(idx + 4);
		float want = (float) Math.toDegrees(Math.atan2(-(tgt.x - k.getX()), tgt.z - k.getZ()));
		float diff = Mth.wrapDegrees(want - k.getYRot());
		double turn = RaceMath.chibiTurnRate(tries);
		double gap = 0;
		int best = Integer.MIN_VALUE;
		// 抜けた人（Racer とカートがコースに残っている）は先頭の計算に入れない
		MinecraftServer srv = k.level().getServer();
		for (Racer r : racers.values()) {
			if (srv != null && r.id != null && srv.getPlayerList().getPlayer(r.id) == null) continue;
			best = Math.max(best, r.prog.prog);
		}
		if (best != Integer.MIN_VALUE) gap = (chibi.prog.prog - best) * 2.0;
		double vmax = KartPhysics.MAX * RaceMath.chibiSpeedFactor(tries) * RaceMath.rubberBand(gap);
		double vc = Math.min(vmax, RaceMath.cornerSpeed(tr.radiusAt(idx + 3), turn));
		vc = Math.max(0.35, vc);
		ph.yaw = k.getYRot() + (float) Mth.clamp(diff, -turn, turn);
		if (ph.speed < vc) ph.speed = Math.min(vc, ph.speed + KartPhysics.ACCEL);
		else ph.speed = Math.max(vc, ph.speed - 0.06);
		double r = Math.toRadians(ph.yaw);
		ph.vx = -Math.sin(r) * ph.speed;
		ph.vz = Math.cos(r) * ph.speed;
		k.move();
		int dd = Math.abs(diff) > 6 && ph.speed > 0.5 ? (diff > 0 ? 1 : -1) : 0;
		int st = diff > 3 ? 2 : diff < -3 ? 0 : 1;
		k.setVisual((dd + 1) | ((dd != 0 ? 2 : 0) << 2) | (st << 4));
	}

	// ---------- アイテム ----------

	/** 遊び方を閉じた（RaceCtlPayload.READY）。 */
	void ready(ServerPlayer p) {
		ready.add(p.getUUID());
	}

	/** クライアントの右クリック（RaceCtlPayload.USE）。 */
	void useItem(ServerPlayer p) {
		if (phase != Phase.RACE) return;
		Racer r = racers.get(p.getUUID());
		if (r == null || r.item == RaceMath.ITEM_NONE || now() < r.rollUntil || r.kart == null) return;
		ServerLevel lv = Stage.level(p.level().getServer());
		KartEntity k = r.kart;
		Vec3 f = k.forward();
		switch (r.item) {
			case RaceMath.ITEM_MUSHROOM -> {
				Director.effect(p, "race.boost", "40");
				sound(lv, k.position(), SoundEvents.FIREWORK_ROCKET_LAUNCH, 1.2f, 0.8f);
			}
			case RaceMath.ITEM_BANANA -> {
				RaceObjEntity b = new RaceObjEntity(RaceInit.OBJ, lv);
				b.setKind(RaceObjEntity.BANANA);
				Vec3 at = k.position().add(f.scale(-2.2)).add(0, 0.3, 0);
				b.snapTo(at.x, at.y, at.z, k.getYRot(), 0);
				b.ownerKart = k;
				b.life = 0;
				lv.addFreshEntity(b);
				objs.add(b);
				sound(lv, at, SoundEvents.SLIME_SQUISH, 1f, 1.3f);
			}
			case RaceMath.ITEM_SPIKE -> {
				RaceObjEntity b = new RaceObjEntity(RaceInit.OBJ, lv);
				b.setKind(RaceObjEntity.SPIKE);
				Vec3 at = k.position().add(f.scale(2.4)).add(0, 0.4, 0);
				b.snapTo(at.x, at.y, at.z, k.getYRot(), 0);
				b.ownerKart = k;
				b.pathIdx = r.prog.idx + 3;
				b.life = 0;
				b.setDeltaMovement(f.scale(1.45));
				lv.addFreshEntity(b);
				objs.add(b);
				sound(lv, at, SoundEvents.BLAZE_SHOOT, 1f, 1.4f);
			}
			default -> {
			}
		}
		r.item = RaceMath.ITEM_NONE;
	}

	private void objTick(MinecraftServer s, ServerLevel lv, RaceTrack tr) {
		long t = now();
		List<KartEntity> karts = new ArrayList<>();
		forKarts(karts::add);
		List<RaceObjEntity> dead = new ArrayList<>();
		for (RaceObjEntity o : objs) {
			if (!o.isAlive()) {
				dead.add(o);
				continue;
			}
			o.life++;
			switch (o.kind()) {
				case RaceObjEntity.BOX -> {
					if (o.hidden()) {
						if (t >= o.respawnAt) o.setHidden(false);
						continue;
					}
					for (KartEntity k : karts) {
						if (k.distanceToSqr(o) < 1.9 * 1.9) {
							o.setHidden(true);
							o.respawnAt = t + 100;
							pickBox(s, lv, k, o);
							break;
						}
					}
				}
				case RaceObjEntity.BANANA -> {
					if (o.life > 20 * 60) {
						o.discard();
						continue;
					}
					for (KartEntity k : karts) {
						if (k == o.ownerKart && o.life < 25) continue;
						if (k.distanceToSqr(o) < 1.3 * 1.3) {
							spin(s, k);
							sound(lv, o.position(), SoundEvents.SLIME_SQUISH, 1.2f, 0.7f);
							o.discard();
							break;
						}
					}
				}
				case RaceObjEntity.SPIKE -> {
					if (o.life > 220) {
						burst(lv, o.position());
						o.discard();
						continue;
					}
					steerSpike(o, karts, tr);
					for (KartEntity k : karts) {
						if (k == o.ownerKart) continue;
						if (k.distanceToSqr(o) < 1.5 * 1.5) {
							spin(s, k);
							burst(lv, o.position());
							o.discard();
							break;
						}
					}
				}
				default -> {
				}
			}
		}
		objs.removeAll(dead);
		objs.removeIf(o -> !o.isAlive());
		// チビはときどきバナナを落とす（負けるほど回数が減る）
		if (phase == Phase.RACE && t >= chibiBananaAt && chibi.kart != null && chibi.kart.isAlive()) {
			chibiBananaAt = t + 300 + 120L * tries;
			boolean someoneBehind = false;
			for (Racer r : racers.values()) {
				int d = chibi.prog.prog - r.prog.prog;
				if (d > 0 && d < 15) someoneBehind = true;
			}
			if (someoneBehind && tries < 4) {
				KartEntity k = chibi.kart;
				RaceObjEntity b = new RaceObjEntity(RaceInit.OBJ, lv);
				b.setKind(RaceObjEntity.BANANA);
				Vec3 at = k.position().add(k.forward().scale(-1.8)).add(0, 0.3, 0);
				b.snapTo(at.x, at.y, at.z, 0, 0);
				b.ownerKart = k;
				lv.addFreshEntity(b);
				objs.add(b);
			}
		}
	}

	private void steerSpike(RaceObjEntity o, List<KartEntity> karts, RaceTrack tr) {
		Vec3 pos = o.position();
		Vec3 tgt = null;
		double bd = 14 * 14;
		for (KartEntity k : karts) {
			if (k == o.ownerKart) continue;
			double d = k.distanceToSqr(o);
			Vec3 rel = k.position().subtract(pos);
			Vec3 v = o.getDeltaMovement();
			if (d < bd && rel.x * v.x + rel.z * v.z > 0) {
				bd = d;
				tgt = k.position();
			}
		}
		if (tgt == null) {
			Vec3 p = tr.point(o.pathIdx);
			if (Math.hypot(p.x - pos.x, p.z - pos.z) < 3.5) o.pathIdx++;
			tgt = tr.point(o.pathIdx);
		}
		Vec3 d = new Vec3(tgt.x - pos.x, 0, tgt.z - pos.z);
		double l = d.length();
		if (l < 1e-4) return;
		Vec3 cur = o.getDeltaMovement();
		Vec3 want = d.scale(1.45 / l);
		o.setDeltaMovement(cur.x + (want.x - cur.x) * 0.35, cur.y, cur.z + (want.z - cur.z) * 0.35);
		if (o.life % 2 == 0 && o.level() instanceof ServerLevel sl) {
			sl.sendParticles(ParticleTypes.CRIT, pos.x, pos.y + 0.3, pos.z, 2, 0.1, 0.1, 0.1, 0.0);
		}
	}

	private void burst(ServerLevel lv, Vec3 p) {
		lv.sendParticles(ParticleTypes.EXPLOSION, p.x, p.y + 0.4, p.z, 1, 0, 0, 0, 0);
		sound(lv, p, SoundEvents.GENERIC_EXPLODE, 0.8f, 1.5f);
	}

	private void pickBox(MinecraftServer s, ServerLevel lv, KartEntity k, RaceObjEntity box) {
		sound(lv, box.position(), SoundEvents.AMETHYST_BLOCK_CHIME, 1.5f, 1.6f);
		lv.sendParticles(ParticleTypes.END_ROD, box.getX(), box.getY() + 0.4, box.getZ(), 10, 0.3, 0.3, 0.3, 0.08);
		for (Racer r : racers.values()) {
			if (r.kart != k || r.item != RaceMath.ITEM_NONE) continue;
			boolean behind = r.prog.prog < chibi.prog.prog;
			r.item = RaceMath.rollItem(behind, rng.nextDouble());
			r.rollUntil = now() + 30;
		}
	}

	private void spin(MinecraftServer s, KartEntity k) {
		sound((ServerLevel) k.level(), k.position(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, 1.2f, 0.8f);
		if (k.role == 1) {
			k.phys.spin(30);
			Director.effect(s, "race.chibi_hit", "");
			return;
		}
		if (k.getControllingPassenger() instanceof ServerPlayer p) Director.effect(p, "race.spin", "30");
	}

	private static void sound(ServerLevel lv, Vec3 p, SoundEvent e, float vol, float pitch) {
		lv.playSound(null, p.x, p.y, p.z, e, SoundSource.PLAYERS, vol, pitch);
	}

	private static void sound(ServerLevel lv, Vec3 p, Holder<SoundEvent> e, float vol, float pitch) {
		lv.playSound(null, p.x, p.y, p.z, e, SoundSource.PLAYERS, vol, pitch);
	}

	// ---------- HUD ----------

	private void sendHud(MinecraftServer s, RaceTrack tr) {
		int n = tr.size();
		List<Racer> all = new ArrayList<>(racers.values());
		all.removeIf(r -> s.getPlayerList().getPlayer(r.id) == null);
		all.add(chibi);
		all.sort(Comparator.<Racer>comparingInt(r -> r.prog.finishedTick < 0 ? Integer.MAX_VALUE : r.prog.finishedTick)
			.thenComparingInt(r -> -r.prog.prog));
		StringBuilder mm = new StringBuilder();
		for (Racer r : all) {
			if (r.kart == null) continue;
			if (mm.length() > 0) mm.append('/');
			mm.append(String.format("%.1f:%.1f:%d", r.kart.getX(), r.kart.getZ(), r.color));
		}
		String st = switch (phase) {
			case INTRO -> "intro";
			case COUNT -> "count";
			case RACE -> "race";
			case WIN -> "win";
			case LOSE -> "lose";
			default -> "none";
		};
		long time = phase == Phase.COUNT || phase == Phase.INTRO ? 0 : (phase == Phase.RACE ? now() - raceStart : Math.max(0, phaseStart - raceStart));
		for (Racer r : racers.values()) {
			ServerPlayer p = s.getPlayerList().getPlayer(r.id);
			if (p == null) continue;
			int rank = all.indexOf(r) + 1;
			long roll = Math.max(0, r.rollUntil - now());
			String a = "st=" + st + ";lap=" + r.prog.lapShown(n) + ";rank=" + rank + ";n=" + all.size() + ";t=" + time
				+ ";item=" + r.item + ";roll=" + roll + ";me=" + r.color + ";tries=" + tries + ";mm=" + mm;
			Director.effect(p, "race.hud", a);
		}
	}
}
