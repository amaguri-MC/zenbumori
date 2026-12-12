package amaguri.zenbumori.farm;

import amaguri.zenbumori.Stage;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * 牧場の初出ヒント。同じヒントは 1 人につき 1 回だけ（章に入るたびに忘れる）。
 * チャットにも残すので、読み逃しても見返せる（自動で消えない）。普通の牧場ゲームの説明の口調で。
 */
public final class FarmHints {
	private static final Set<String> SEEN = new HashSet<>();

	private FarmHints() {}

	/** 章の頭で呼ぶ。 */
	static void reset() {
		SEEN.clear();
	}

	/** まだ見ていなければ出す。出したら true。 */
	public static boolean once(ServerPlayer p, String key, String text) {
		return once(p.getUUID(), p, key, text);
	}

	private static boolean once(UUID id, ServerPlayer p, String key, String text) {
		if (!SEEN.add(id + ":" + key)) return false;
		p.sendSystemMessage(Component.literal("【ヒント】" + text));
		p.sendOverlayMessage(Component.literal(text));
		return true;
	}

	/** 見たことがあるか（テスト用）。 */
	static boolean seen(ServerPlayer p, String key) {
		return SEEN.contains(p.getUUID() + ":" + key);
	}

	/** 場所の近くに初めて来た時のヒント（出荷箱・巣箱・選果台）。 */
	static void tickNear(ServerPlayer p) {
		Vec3 pos = p.position();
		if (near(pos, "farm.shipping_box", 4.5))
			once(p, "shipbox", "ここが出荷箱。持っている作物・ミルク・たまごを右クリックでまとめて売れる。売った分が所持金になるよ");
		if (near(pos, "farm.suika_table", 4.5))
			once(p, "suika", "選果台：右クリックで、作物を合体させるミニゲームが遊べる。黄金カブを作るとボーナス！");
		boolean nest = false;
		List<Stage.Point> nests = Stage.points("farm.nests");
		for (Stage.Point n : nests) if (pos.distanceToSqr(n.pos()) <= 4.5 * 4.5) nest = true;
		if (nest) once(p, "nest", "巣箱：毎朝、鶏がたまごを産む。近づいて拾って、出荷箱に入れよう");
	}

	private static boolean near(Vec3 pos, String point, double r) {
		return Stage.hasPoint(point) && pos.distanceToSqr(Stage.point(point).pos()) <= r * r;
	}
}
