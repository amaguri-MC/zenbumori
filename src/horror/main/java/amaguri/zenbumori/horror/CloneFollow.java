package amaguri.zenbumori.horror;

import amaguri.zenbumori.ActorEntity;
import amaguri.zenbumori.Actors;
import amaguri.zenbumori.Director;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** 分身（tag horror.clone）が持ち主の後ろに隊列で付いてくる。章をまたいで（推理中も）動く。 */
final class CloneFollow {
	private static final Map<UUID, List<UUID>> ORDER = new HashMap<>();
	private static final Map<UUID, Long> SEEN = new HashMap<>();
	/** 持ち主ごと：{最後の x, z, 向き x, z, 更新した tick}。 */
	private static final Map<UUID, double[]> HEAD = new HashMap<>();

	private CloneFollow() {}

	static void init() {
		Actors.onTick("horror.clone", CloneFollow::tick);
	}

	static void reset() {
		ORDER.clear();
		SEEN.clear();
		HEAD.clear();
	}

	private static void tick(ActorEntity a, ServerLevel lv) {
		UUID o = a.owner();
		if (o == null) return;
		ServerPlayer p = lv.getServer().getPlayerList().getPlayer(o);
		if (p == null || p.level() != lv) return;
		long now = Director.serverTicks();
		UUID me = a.getUUID();
		SEEN.put(me, now);
		List<UUID> order = ORDER.computeIfAbsent(o, k -> new ArrayList<>());
		if (!order.contains(me)) order.add(me);
		if (now % 20 == 0) order.removeIf(id -> SEEN.getOrDefault(id, 0L) < now - 20);
		int idx = Math.max(0, order.indexOf(me));

		double[] h = HEAD.get(o);
		Vec3 pos = p.position();
		if (h == null) {
			Vec3 lk = p.getLookAngle();
			double ll = Math.max(1.0e-6, Math.sqrt(lk.x * lk.x + lk.z * lk.z));
			h = new double[] {pos.x, pos.z, lk.x / ll, lk.z / ll, now};
			HEAD.put(o, h);
		} else if (h[4] != now) {
			double mx = pos.x - h[0], mz = pos.z - h[1];
			double ml = Math.sqrt(mx * mx + mz * mz);
			if (ml > 0.06) {
				double nx = h[2] * 0.7 + mx / ml * 0.3, nz = h[3] * 0.7 + mz / ml * 0.3;
				double nl = Math.sqrt(nx * nx + nz * nz);
				if (nl > 1.0e-6) {
					h[2] = nx / nl;
					h[3] = nz / nl;
				}
			}
			h[0] = pos.x;
			h[1] = pos.z;
			h[4] = now;
		}
		if ((now + idx) % 3 != 0) return;
		double[] sl = Sight.slot(idx);
		double tx = pos.x - h[2] * sl[0] + (-h[3]) * sl[1];
		double tz = pos.z - h[3] * sl[0] + h[2] * sl[1];
		double d2 = a.position().distanceToSqr(tx, pos.y, tz);
		if (d2 > 12.0 * 12.0) {
			a.snapTo(tx, pos.y, tz, p.getYRot(), 0f);
			a.getNavigation().stop();
		} else if (d2 > 0.5 * 0.5) {
			a.getNavigation().moveTo(tx, pos.y, tz, 1.6);
		}
	}
}
