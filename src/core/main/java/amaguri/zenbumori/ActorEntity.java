package amaguri.zenbumori;

import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/**
 * 人型の登場人物（ヒロイン・探偵・出荷係・分身など）。見た目は skin（同期）で決まり、描画は actor 担当の ActorRenderer。
 * 既定では無敵・押されない・消えない・近くのプレイヤーを見るだけ。動きは担当が Actors.onTick で付ける（getNavigation 等）。
 * 章の exit で Actors.removeTag で必ず消す。
 */
public class ActorEntity extends PathfinderMob {
	private static final EntityDataAccessor<String> DATA_SKIN = SynchedEntityData.defineId(ActorEntity.class, EntityDataSerializers.STRING);
	private static final EntityDataAccessor<Integer> DATA_POSE = SynchedEntityData.defineId(ActorEntity.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<String> DATA_SPEECH = SynchedEntityData.defineId(ActorEntity.class, EntityDataSerializers.STRING);

	/** 立ち。 */
	public static final int POSE_STAND = 0;
	/** 床に倒れている（横倒し）。 */
	public static final int POSE_LYING = 1;
	/** 座り。 */
	public static final int POSE_SIT = 2;
	/** 両手を前に（ゾンビ・幽霊風）。 */
	public static final int POSE_ARMS_UP = 3;

	private String tag = "";
	private UUID owner = null;
	private int speechTicks = 0;

	public ActorEntity(EntityType<? extends PathfinderMob> type, Level level) {
		super(type, level);
		setInvulnerable(true);
		setPersistenceRequired();
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Mob.createMobAttributes()
			.add(Attributes.MAX_HEALTH, 20.0)
			.add(Attributes.MOVEMENT_SPEED, 0.3)
			.add(Attributes.FOLLOW_RANGE, 48.0);
	}

	@Override
	protected void registerGoals() {
		goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 8.0F));
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(DATA_SKIN, "heroine");
		builder.define(DATA_POSE, POSE_STAND);
		builder.define(DATA_SPEECH, "");
	}

	// ---------- 見た目 ----------

	/** 見た目の名前。"heroine" 等（textures/entity/actor/<名前>.png）か、"player:<UUID>"（そのプレイヤーのスキン）。 */
	public String skin() {
		return entityData.get(DATA_SKIN);
	}

	public void setSkin(String skin) {
		entityData.set(DATA_SKIN, skin);
	}

	public int actorPose() {
		return entityData.get(DATA_POSE);
	}

	public void setActorPose(int pose) {
		entityData.set(DATA_POSE, pose);
	}

	/** 頭上の吹き出し（空で消える）。ticks 後に自動で消す（0 なら消さない）。 */
	public void say(String text, int ticks) {
		entityData.set(DATA_SPEECH, text == null ? "" : text);
		speechTicks = ticks;
	}

	public String speech() {
		return entityData.get(DATA_SPEECH);
	}

	/** 大きさ（1=プレイヤーと同じ。Attributes.SCALE を書き換える）。 */
	public void setActorScale(double scale) {
		var a = getAttribute(Attributes.SCALE);
		if (a != null) a.setBaseValue(scale);
	}

	// ---------- 担当用 ----------

	/** 担当が付ける目印（例 "mystery.detective"）。Actors.onClick / onTick / removeTag はこれの前方一致で選ぶ。保存される。 */
	public String tag() {
		return tag;
	}

	public void setTag(String tag) {
		this.tag = tag == null ? "" : tag;
	}

	/** 持ち主（分身ならその本人）。無ければ null。保存される。 */
	public UUID owner() {
		return owner;
	}

	public void setOwner(UUID owner) {
		this.owner = owner;
	}

	@Override
	public void tick() {
		super.tick();
		if (level() instanceof ServerLevel sl) {
			if (speechTicks > 0 && --speechTicks == 0) entityData.set(DATA_SPEECH, "");
			Actors.fireTick(this, sl);
		}
	}

	@Override
	protected InteractionResult mobInteract(Player player, InteractionHand hand) {
		if (hand == InteractionHand.MAIN_HAND && player instanceof ServerPlayer sp) {
			if (Actors.fireClick(sp, this)) return InteractionResult.SUCCESS;
		}
		return super.mobInteract(player, hand);
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		if (Actors.fireHurt(this, source, amount)) return false;
		return super.hurtServer(level, source, amount);
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	public boolean removeWhenFarAway(double distSq) {
		return false;
	}

	@Override
	public boolean requiresCustomPersistence() {
		return true;
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput out) {
		super.addAdditionalSaveData(out);
		out.putString("zb_skin", skin());
		out.putInt("zb_pose", actorPose());
		out.putString("zb_tag", tag);
		if (owner != null) out.putString("zb_owner", owner.toString());
	}

	@Override
	protected void readAdditionalSaveData(ValueInput in) {
		super.readAdditionalSaveData(in);
		setSkin(in.getStringOr("zb_skin", "heroine"));
		setActorPose(in.getIntOr("zb_pose", POSE_STAND));
		tag = in.getStringOr("zb_tag", "");
		String o = in.getStringOr("zb_owner", "");
		try {
			owner = o.isEmpty() ? null : UUID.fromString(o);
		} catch (IllegalArgumentException e) {
			owner = null;
		}
	}

	/** 持ち主のプレイヤー（オンラインなら）。 */
	public Optional<ServerPlayer> ownerPlayer() {
		if (owner == null || !(level() instanceof ServerLevel sl)) return Optional.empty();
		return Optional.ofNullable(sl.getServer().getPlayerList().getPlayer(owner));
	}
}
