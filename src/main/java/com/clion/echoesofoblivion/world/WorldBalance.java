package com.clion.echoesofoblivion.world;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 两场缺席（Two Absences，v3.2.0）——**世界正在被两种「没有」争夺**。
 *
 * <h2>为什么这是一个大版本该有的东西</h2>
 *
 * <p>2.x 系列一直在让**已经存在的东西出错**。而 v2.6.0 把两种力量同时交到了
 * 玩家手上：
 *
 * <ul>
 *   <li><b>感染</b>（镜像区块）从你走过的地方长出来——你无法选择它长在哪，
 *       只能选择自己走到哪。</li>
 *   <li><b>静默</b>（仪器核心）只从你亲手按下的地方长出来——那是纯粹的选择。</li>
 * </ul>
 *
 * <p>在此之前，这两套系统各活各的。这一版让它们**共用一张地图**：
 * 每一个区块要么被感染，要么被静默，要么两边都不要。世界的最终状态，
 * 就是玩家一路做出的那些选择的**总和**。
 *
 * <h2>它不是什么</h2>
 *
 * <p>它不是「正义 vs 邪恶」。感染和静默都是缺席：一个带走声音，一个带走你。
 * 玩家不是在打一场仗，他是在**决定要让哪种空缺更大**。
 *
 * <p>所以这里刻意不设任何奖励：主导权改变不会给任何东西，
 * 它只会在聊天栏留一句记述。玩家不会因为「站对了边」而变强，
 * 因为**这里本来就没有对的一边**。
 *
 * <h2>为什么用「区块数」而不是百分比</h2>
 *
 * <p>百分比会让玩家去算一个精确的数字，那会把它变成一个可优化的指标。
 * 但清点时只报两个整数（见 {@code Reckoning} 的 tally 行）——
 * 两个数字并排放在那里，比一个比率更难辩解。
 */
public final class WorldBalance {

    /**
     * 判定为「有实质领土」的最小区块数。
     *
     * <p>低于这个数时两种力量都只是刚起步，归类为 {@link Dominance#NONE}。
     * 这个阈值存在的理由很实际：静默区一激活就是约 28 个区块，
     * 而感染是慢慢爬的。如果不设下限，第一台仪器会立刻让世界「静默主导」，
     * 而那时玩家其实什么都还没选。
     */
    public static final int MIN_TERRITORY = 24;

    /**
     * 主导权的分界比例。
     *
     * <p>一侧占到 60% 以上才算「主导」。40%~60% 之间是 {@link Dominance#CONTESTED}——
     * 那个区间里两边都在长，谁也不让谁，而**那本身是一种状态**，
     * 不该被硬归到某一边。
     */
    public static final float DOMINANCE_RATIO = 0.60f;

    /** 主导权切换提示的最短间隔（tick）。10 分钟——它必须罕见。 */
    private static final int NARRATION_COOLDOWN = 12000;

    /** 主导权的四种状态。 */
    public enum Dominance {
        /** 两边都还没成气候。 */
        NONE,
        /** 感染占了上风。 */
        INFECTION,
        /** 静默占了上风。 */
        SILENCE,
        /** 两边都在长，势均力敌。 */
        CONTESTED
    }

    /** 某一刻的世界版图。 */
    public record Snapshot(int infected, int silenced, Dominance dominance) {
        /** 两边相加的「被缺席覆盖」总量。 */
        public int total() {
            return infected + silenced;
        }
    }

    /** 每玩家上一次主导权状态与计时，用于只在**切换**时提示。 */
    private record Memory(Dominance last, int ticksSince) {
    }

    private static final Map<UUID, Memory> MEMORY = new ConcurrentHashMap<>();

    private WorldBalance() {
    }

    /** 读取当前世界版图。 */
    public static Snapshot snapshot(ServerLevel level) {
        int infected = RealityData.get(level).size();
        int silenced = SilenceData.get(level).size();
        return new Snapshot(infected, silenced, classify(infected, silenced));
    }

    /**
     * 纯函数式的分类，便于单独测试。
     *
     * <p>把它与取数据分开，是因为这是整个机制里**唯一需要正确**的一段逻辑：
     * 读错世界状态只是显示错，分类错会让结局选错。
     */
    public static Dominance classify(int infected, int silenced) {
        // 两边都还没成气候：什么都不算
        if (infected < MIN_TERRITORY && silenced < MIN_TERRITORY) {
            return Dominance.NONE;
        }
        int total = infected + silenced;
        if (total <= 0) {
            return Dominance.NONE;
        }
        float silencedShare = silenced / (float) total;
        if (silencedShare >= DOMINANCE_RATIO) {
            return Dominance.SILENCE;
        }
        if (silencedShare <= 1.0f - DOMINANCE_RATIO) {
            return Dominance.INFECTION;
        }
        return Dominance.CONTESTED;
    }

    /**
     * 每秒调用一次：推进计时，并在**主导权真的改变时**留一句记述。
     *
     * <p>「真的改变」这条很重要。如果每次状态抖动都报一次，它会退化成噪音；
     * 只有从一个明确状态切到另一个明确状态、且冷却已过，才说一句话。
     */
    public static void tickNarration(ServerLevel level, ServerPlayer player) {
        Snapshot snapshot = snapshot(level);
        Memory previous = MEMORY.get(player.getUUID());

        if (previous == null) {
            MEMORY.put(player.getUUID(), new Memory(snapshot.dominance(), 0));
            return;
        }

        int ticks = previous.ticksSince() + 20;
        MEMORY.put(player.getUUID(), new Memory(previous.last(), ticks));

        if (snapshot.dominance() == previous.last()) {
            return;
        }
        // 状态变了，但冷却未到：只更新状态，不说。
        // 否则玩家在边界上来回走动会刷出一串提示。
        if (ticks < NARRATION_COOLDOWN) {
            MEMORY.put(player.getUUID(), new Memory(snapshot.dominance(), ticks));
            return;
        }

        MEMORY.put(player.getUUID(), new Memory(snapshot.dominance(), 0));
        String key = narrationKey(snapshot.dominance());
        if (key != null) {
            player.displayClientMessage(
                Component.translatable(key).withStyle(ChatFormatting.DARK_GRAY), false);
        }
    }

    /** 主导权 → 语言键；{@link Dominance#NONE} 没有台词（「都不算」没什么可说的）。 */
    private static String narrationKey(Dominance dominance) {
        return switch (dominance) {
            case SILENCE -> "message.echoesofoblivion.balance.silence_leads";
            case INFECTION -> "message.echoesofoblivion.balance.infection_leads";
            case CONTESTED -> "message.echoesofoblivion.balance.contested";
            case NONE -> null;
        };
    }

    /** 退出时清理。 */
    public static void forget(UUID playerId) {
        MEMORY.remove(playerId);
    }

    /** 供测试：把分类规则单独暴露出来，避免测试去构造世界。 */
    public static boolean ruleIsSane() {
        return MIN_TERRITORY > 0
            && DOMINANCE_RATIO > 0.5f && DOMINANCE_RATIO < 1.0f
            && NARRATION_COOLDOWN > 0;
    }
}
