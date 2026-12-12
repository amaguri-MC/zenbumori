package amaguri.zenbumori.race;

import java.util.function.Consumer;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.InterpolationHandler;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/**
 * カート（乗り物）。乗り手がプレイヤーなら、そのクライアントが物理を計算して動かす
 * （isLocalInstanceAuthoritative：LocalPlayer が controlling passenger のときクライアントが主。
 * 位置は LocalPlayer が ServerboundMoveVehiclePacket で送り、サーバーは受け取るだけ）。
 * 乗り手がいない（チビのカート）ときはサーバーが ai で動かす。他のクライアントは補間で表示。
 */
public class KartEntity extends Entity {
	private static final EntityDataAccessor<Integer> DATA_COLOR = SynchedEntityData.defineId(KartEntity.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> DATA_VISUAL = SynchedEntityData.defineId(KartEntity.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Boolean> DATA_LOCKED = SynchedEntityData.defineId(KartEntity.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<Boolean> DATA_SMALL = SynchedEntityData.defineId(KartEntity.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<String> DATA_DRIVER = SynchedEntityData.defineId(KartEntity.class, EntityDataSerializers.STRING);

	/** 座席（乗り手の取り付け位置。前向きを +Z とした局所座標、ブロック）。 */
	public static final double SEAT_Y = 0.16, SEAT_Z = -0.30;
	/** ハーフブロックの段差を自動で乗り越える高さ。 */
	public static final float STEP = 0.6f;

	/** クライアント側：自分が運転しているカートを動かす（RaceClientInit が入れる）。 */
	public static Consumer<KartEntity> clientDriver = null;

	public final KartPhysics phys = new KartPhysics();
	private final InterpolationHandler interpolation = new InterpolationHandler(this, 3);
	/** サーバー側：乗り手のいないカート（チビ）を動かす。 */
	public Consumer<KartEntity> ai = null;
	/** RaceLogic の目印（0=プレイヤー用、1=チビ）。 */
	public int role = 0;

	// 見た目（クライアント）
	public float wheelSpin, wheelSpinO, tilt, tiltO, steerVis, steerVisO;
	/** 直前の tick に壁へ当たった（効果音用）。 */
	public boolean bumped;

	public KartEntity(EntityType<? extends KartEntity> type, Level level) {
		super(type, level);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder b) {
		b.define(DATA_COLOR, 0);
		b.define(DATA_VISUAL, 0);
		b.define(DATA_LOCKED, false);
		b.define(DATA_SMALL, false);
		b.define(DATA_DRIVER, "");
	}

	public int color() {
		return entityData.get(DATA_COLOR);
	}

	public void setColor(int c) {
		entityData.set(DATA_COLOR, c);
	}

	public boolean locked() {
		return entityData.get(DATA_LOCKED);
	}

	public void setLocked(boolean v) {
		entityData.set(DATA_LOCKED, v);
	}

	public boolean small() {
		return entityData.get(DATA_SMALL);
	}

	public void setSmall(boolean v) {
		entityData.set(DATA_SMALL, v);
	}

	/** 自前で描く運転手（チビ）のスキン "player:<UUID>"。空ならなし。 */
	public String driverSkin() {
		return entityData.get(DATA_DRIVER);
	}

	public void setDriverSkin(String s) {
		entityData.set(DATA_DRIVER, s == null ? "" : s);
	}

	public int visual() {
		return entityData.get(DATA_VISUAL);
	}

	public void setVisual(int v) {
		if (entityData.get(DATA_VISUAL) != v) entityData.set(DATA_VISUAL, v);
	}

	/** 見た目の状態を 1 つの int に：ドリフト向き, ドリフト段階, ハンドル, ダッシュ中, スピン中。 */
	public static int packVisual(KartPhysics p, double steer) {
		int s = steer > 0.1 ? 2 : steer < -0.1 ? 0 : 1;
		return (p.driftDir + 1) | (p.driftLevel() << 2) | (s << 4) | (p.boostTicks > 0 ? 64 : 0) | (p.spinTicks > 0 ? 128 : 0);
	}

	public static int vDriftDir(int v) {
		return (v & 3) - 1;
	}

	public static int vDriftLevel(int v) {
		return (v >> 2) & 3;
	}

	public static int vSteer(int v) {
		return ((v >> 4) & 3) - 1;
	}

	public static boolean vBoost(int v) {
		return (v & 64) != 0;
	}

	public static boolean vSpin(int v) {
		return (v & 128) != 0;
	}

	// ---------- 性質 ----------

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		return false;
	}

	@Override
	public boolean isPickable() {
		return !isRemoved();
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	public boolean canBeCollidedWith(Entity other) {
		return false;
	}

	@Override
	public float maxUpStep() {
		return STEP;
	}

	@Override
	public boolean causeFallDamage(double fallDistance, float multiplier, DamageSource source) {
		return false;
	}

	@Override
	protected double getDefaultGravity() {
		return 0.08;
	}

	@Override
	protected boolean canAddPassenger(Entity passenger) {
		return getPassengers().isEmpty() && !small();
	}

	@Override
	public LivingEntity getControllingPassenger() {
		return getFirstPassenger() instanceof Player p ? p : null;
	}

	@Override
	protected Vec3 getPassengerAttachmentPoint(Entity passenger, EntityDimensions dims, float scale) {
		return new Vec3(0, SEAT_Y, SEAT_Z).yRot(-getYRot() * Mth.DEG_TO_RAD);
	}

	@Override
	protected void positionRider(Entity passenger, Entity.MoveFunction move) {
		super.positionRider(passenger, move);
		if (passenger instanceof LivingEntity le) {
			le.setYBodyRot(getYRot());
		}
	}

	@Override
	public void onPassengerTurned(Entity passenger) {
		if (passenger instanceof LivingEntity le) le.setYBodyRot(getYRot());
	}

	@Override
	public InteractionResult interact(Player player, InteractionHand hand, Vec3 at) {
		if (player.isPassenger() || !canAddPassenger(player)) return InteractionResult.PASS;
		if (!level().isClientSide()) player.startRiding(this, true, true);
		return InteractionResult.SUCCESS;
	}

	@Override
	public InterpolationHandler getInterpolation() {
		return interpolation;
	}

	@Override
	protected void readAdditionalSaveData(ValueInput in) {
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput out) {
	}

	// ---------- 走行 ----------

	@Override
	public void tick() {
		super.tick();
		bumped = false;
		if (isLocalInstanceAuthoritative()) {
			interpolation.cancel();
			if (level().isClientSide()) {
				if (clientDriver != null && getControllingPassenger() != null) clientDriver.accept(this);
				else drive(false, false, 0, false);
			} else if (ai != null) {
				ai.accept(this);
			} else {
				drive(false, false, 0, false);
			}
		} else {
			interpolation.interpolate();
			phys.yaw = getYRot();
		}
		if (level().isClientSide()) clientVisuals();
	}

	/** 入力で 1 tick 走る（物理の計算＋衝突つき移動）。 */
	public void drive(boolean gas, boolean brake, double steer, boolean drift) {
		if (locked()) {
			gas = brake = drift = false;
			steer = 0;
			phys.speed = 0;
		}
		phys.yaw = getYRot();
		phys.step(gas, brake, steer, drift, surfaceFactor());
		move();
	}

	/** 物理の結果 (vx, vz) で動かす。重力・段差・壁の跳ね返り。 */
	public void move() {
		double vy = getDeltaMovement().y;
		vy = (vy - getGravity()) * 0.98;
		if (onGround() && vy < -0.08) vy = -0.08;
		Vec3 want = new Vec3(phys.vx, vy, phys.vz);
		setYRot(phys.yaw);
		setDeltaMovement(want);
		move(MoverType.SELF, want);
		Vec3 got = getDeltaMovement();
		if (horizontalCollision && Math.hypot(want.x, want.z) > 0.12) {
			boolean hx = Math.abs(want.x) > 1e-4 && Math.abs(got.x) < 1e-6;
			boolean hz = Math.abs(want.z) > 1e-4 && Math.abs(got.z) < 1e-6;
			phys.bump(hx || !hz, hz);
			bumped = true;
		}
		if (onGround() && getDeltaMovement().y < 0) setDeltaMovement(getDeltaMovement().x, 0, getDeltaMovement().z);
	}

	/** 芝・土・砂の上は遅い。 */
	public double surfaceFactor() {
		BlockState st = level().getBlockState(getBlockPosBelowThatAffectsMyMovement());
		if (st.is(BlockTags.DIRT) || st.is(BlockTags.SAND)) return 0.55;
		return 1.0;
	}

	/** 前向きの単位ベクトル。 */
	public Vec3 forward() {
		double r = Math.toRadians(getYRot());
		return new Vec3(-Math.sin(r), 0, Math.cos(r));
	}

	// ---------- 見た目（クライアント） ----------

	/** 自分の運転中なら物理から、そうでなければ同期された値から見た目の状態を返す。 */
	public int currentVisual() {
		return isLocalInstanceAuthoritative() ? packVisual(phys, lastSteer) : visual();
	}

	public double lastSteer = 0;

	private void clientVisuals() {
		int v = currentVisual();
		wheelSpinO = wheelSpin;
		tiltO = tilt;
		steerVisO = steerVis;
		double moved = Math.hypot(getX() - xo, getZ() - zo);
		double dot = (getX() - xo) * forward().x + (getZ() - zo) * forward().z;
		wheelSpin += (float) (Math.signum(dot) * moved / 0.28);
		int dd = vDriftDir(v);
		float tTilt = vSpin(v) ? 0 : -dd * 7f;
		tilt += (tTilt - tilt) * 0.3f;
		float tSteer = dd != 0 ? dd * 0.45f : vSteer(v) * 0.4f;
		steerVis += (tSteer - steerVis) * 0.35f;
		// パーティクル
		Level lv = level();
		double scale = small() ? 0.6 : 1.0;
		Vec3 f = forward();
		Vec3 right = new Vec3(-f.z, 0, f.x);
		if (dd != 0 && moved > 0.2) {
			for (int side = -1; side <= 1; side += 2) {
				Vec3 p = position().add(f.scale(-0.72 * scale)).add(right.scale(side * 0.68 * scale));
				if (random.nextInt(2) == 0) lv.addParticle(ParticleTypes.WHITE_SMOKE, p.x, p.y + 0.1, p.z, -f.x * 0.05, 0.03, -f.z * 0.05);
				int lvl = vDriftLevel(v);
				if (lvl > 0) {
					int col = lvl == 1 ? 0x3FA9FF : lvl == 2 ? 0xFF8A1E : 0xC24BFF;
					for (int i = 0; i < 2; i++) {
						lv.addParticle(new DustParticleOptions(col, 0.9f), p.x + (random.nextDouble() - 0.5) * 0.3, p.y + 0.12,
							p.z + (random.nextDouble() - 0.5) * 0.3, 0, 0, 0);
					}
					if (random.nextInt(3) == 0) lv.addParticle(ParticleTypes.ELECTRIC_SPARK, p.x, p.y + 0.15, p.z,
						(random.nextDouble() - 0.5) * 0.3, 0.15, (random.nextDouble() - 0.5) * 0.3);
				}
			}
		}
		if (vBoost(v)) {
			for (int side = -1; side <= 1; side += 2) {
				Vec3 p = position().add(f.scale(-1.15 * scale)).add(right.scale(side * 0.19 * scale));
				lv.addParticle(ParticleTypes.FLAME, p.x, p.y + 0.48 * scale, p.z, -f.x * 0.08, 0.01, -f.z * 0.08);
			}
		}
		if (vSpin(v) && random.nextInt(2) == 0) {
			lv.addParticle(ParticleTypes.CRIT, getX(), getY() + 1.6, getZ(), (random.nextDouble() - 0.5) * 0.4, 0.1, (random.nextDouble() - 0.5) * 0.4);
		}
	}
}
