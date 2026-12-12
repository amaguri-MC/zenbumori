package amaguri.zenbumori.race;

import java.util.UUID;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.InterpolationHandler;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/** コース上の物：アイテムボックス・バナナ・トゲボール。動き・当たり判定は RaceLogic（サーバー）。 */
public class RaceObjEntity extends Entity {
	public static final int BOX = 0, BANANA = 1, SPIKE = 2;
	private static final EntityDataAccessor<Integer> DATA_KIND = SynchedEntityData.defineId(RaceObjEntity.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Boolean> DATA_HIDDEN = SynchedEntityData.defineId(RaceObjEntity.class, EntityDataSerializers.BOOLEAN);

	private final InterpolationHandler interpolation = new InterpolationHandler(this, 2);
	/** サーバー：ボックスが戻る tick・トゲボールの持ち主と寿命・追う中心線の番号。 */
	public long respawnAt = 0;
	public UUID owner = null;
	public int life = 0;
	public int pathIdx = 0;
	public KartEntity ownerKart = null;

	public RaceObjEntity(EntityType<? extends RaceObjEntity> type, Level level) {
		super(type, level);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder b) {
		b.define(DATA_KIND, BOX);
		b.define(DATA_HIDDEN, false);
	}

	public int kind() {
		return entityData.get(DATA_KIND);
	}

	public void setKind(int k) {
		entityData.set(DATA_KIND, k);
	}

	public boolean hidden() {
		return entityData.get(DATA_HIDDEN);
	}

	public void setHidden(boolean h) {
		entityData.set(DATA_HIDDEN, h);
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		return false;
	}

	@Override
	public boolean isPickable() {
		return false;
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	protected double getDefaultGravity() {
		return kind() == BOX ? 0 : 0.06;
	}

	@Override
	public InterpolationHandler getInterpolation() {
		return interpolation;
	}

	@Override
	public void tick() {
		super.tick();
		if (level().isClientSide()) {
			interpolation.interpolate();
			return;
		}
		if (kind() == BOX) return;
		Vec3 d = getDeltaMovement();
		double vy = (d.y - getGravity()) * 0.98;
		if (onGround() && vy < 0) vy = -0.05;
		Vec3 want = new Vec3(d.x, vy, d.z);
		setDeltaMovement(want);
		move(MoverType.SELF, want);
		if (kind() == BANANA) setDeltaMovement(getDeltaMovement().multiply(0.7, 1, 0.7));
	}

	@Override
	public float maxUpStep() {
		return 0.6f;
	}

	@Override
	protected void readAdditionalSaveData(ValueInput in) {
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput out) {
	}
}
