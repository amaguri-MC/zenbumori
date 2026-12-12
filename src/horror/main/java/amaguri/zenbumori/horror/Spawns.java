package amaguri.zenbumori.horror;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.Vec3;

/** 表示用の実体（TextDisplay / BlockDisplay / ItemDisplay / Interaction）を出す小道具。全部 TAG が付く（exit で一掃）。 */
final class Spawns {
	/** この章が出した実体の目印（Actor 以外）。 */
	static final String TAG = "zb_horror";

	private Spawns() {}

	static <T extends Entity> T spawn(ServerLevel level, EntityType<T> type, CompoundTag nbt, Vec3 pos, float yaw) {
		T e = type.create(level, EntitySpawnReason.COMMAND);
		if (e == null) return null;
		if (nbt != null) e.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), nbt));
		e.snapTo(pos.x, pos.y, pos.z, yaw, 0f);
		e.setNoGravity(true);
		e.setSilent(true);
		e.setInvulnerable(true);
		e.addTag(TAG);
		level.addFreshEntity(e);
		return e;
	}

	static ListTag floats(float... v) {
		ListTag l = new ListTag();
		for (float f : v) l.add(FloatTag.valueOf(f));
		return l;
	}

	static CompoundTag transform(float tx, float ty, float tz, float sx, float sy, float sz) {
		CompoundTag t = new CompoundTag();
		t.put("translation", floats(tx, ty, tz));
		t.put("scale", floats(sx, sy, sz));
		t.put("left_rotation", floats(0f, 0f, 0f, 1f));
		t.put("right_rotation", floats(0f, 0f, 0f, 1f));
		return t;
	}

	private static CompoundTag fullBright() {
		CompoundTag b = new CompoundTag();
		b.putInt("block", 15);
		b.putInt("sky", 15);
		return b;
	}

	/** 常にこちらを向く文字（背景なし・明るさ固定）。 */
	static Entity text(ServerLevel level, Vec3 pos, String text, int rgb, float scale) {
		CompoundTag txt = new CompoundTag();
		txt.putString("text", text);
		txt.putString("color", String.format("#%06x", rgb & 0xFFFFFF));
		txt.putBoolean("bold", true);
		CompoundTag nbt = new CompoundTag();
		nbt.put("text", txt);
		nbt.putString("billboard", "center");
		nbt.putInt("background", 0);
		nbt.putBoolean("shadow", true);
		nbt.putInt("line_width", 600);
		nbt.put("brightness", fullBright());
		nbt.putFloat("view_range", 2.0f);
		nbt.put("transformation", transform(0f, 0f, 0f, scale, scale, scale));
		return spawn(level, EntityTypes.TEXT_DISPLAY, nbt, pos, 0f);
	}

	/** 色付きガラス風の板（pos は足元中央）。alongX が true なら板は x 方向に薄い（廊下が x 方向）。 */
	static Entity plate(ServerLevel level, Vec3 pos, String block, boolean alongX, float width, float height) {
		float sx = alongX ? 0.08f : width, sz = alongX ? width : 0.08f;
		CompoundTag st = new CompoundTag();
		st.putString("Name", block);
		CompoundTag nbt = new CompoundTag();
		nbt.put("block_state", st);
		nbt.put("brightness", fullBright());
		nbt.putFloat("view_range", 2.0f);
		nbt.put("transformation", transform(-sx / 2f, 0f, -sz / 2f, sx, height, sz));
		return spawn(level, EntityTypes.BLOCK_DISPLAY, nbt, pos, 0f);
	}

	/** 光る小物（お札）。 */
	static Entity glowItem(ServerLevel level, Vec3 pos, String itemId, int glowRgb, float scale) {
		CompoundTag item = new CompoundTag();
		item.putString("id", itemId);
		item.putInt("count", 1);
		CompoundTag nbt = new CompoundTag();
		nbt.put("item", item);
		nbt.putString("item_display", "ground");
		nbt.putString("billboard", "vertical");
		nbt.put("brightness", fullBright());
		nbt.putInt("glow_color_override", glowRgb & 0xFFFFFF);
		nbt.putBoolean("Glowing", true);
		nbt.put("transformation", transform(0f, 0f, 0f, scale, scale, scale));
		Entity e = spawn(level, EntityTypes.ITEM_DISPLAY, nbt, pos, 0f);
		return e;
	}

	/** 右クリックの当たり判定。 */
	static Entity interaction(ServerLevel level, Vec3 feet, float width, float height) {
		CompoundTag nbt = new CompoundTag();
		nbt.putFloat("width", width);
		nbt.putFloat("height", height);
		nbt.putBoolean("response", true);
		return spawn(level, EntityTypes.INTERACTION, nbt, feet, 0f);
	}

	/** この章が出した実体を全部消す。 */
	static void sweep(ServerLevel level) {
		if (level == null) return;
		List<Entity> out = new ArrayList<>();
		for (Entity e : level.getAllEntities()) {
			if (e.entityTags().contains(TAG)) out.add(e);
		}
		for (Entity e : out) e.discard();
	}

	/** 音（id は vanilla の文字列。無ければ鳴らさない）。 */
	static void sound(ServerLevel level, Vec3 p, String id, SoundSource src, float vol, float pitch) {
		SoundEvent ev = BuiltInRegistries.SOUND_EVENT.getValue(Identifier.parse(id));
		if (ev != null) level.playSound(null, p.x, p.y, p.z, ev, src, vol, pitch);
	}
}
